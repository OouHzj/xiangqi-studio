import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** 诊断：高亮圈/遮挡会把“棋子”拉成“空点”。试不同采样窗口 + 模板中心裁剪比例。
 *  用法：ScanDiag <repo-root> <shot.png> [span] [frac] */
public class ScanDiag {
    static int[] argb(File f) throws Exception {
        BufferedImage im = ImageIO.read(f);
        int w = im.getWidth(), h = im.getHeight();
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w);
        return p;
    }

    static float dot(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -2f;
        float s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    /** 取中心 frac 比例的矩形，再缩成 n*n 颜色向量。 */
    static float[] centerVector(int[] px, int w, int h, float frac, int n) {
        int cw = Math.max(2, (int) (w * frac)), ch = Math.max(2, (int) (h * frac));
        int x0 = (w - cw) / 2, y0 = (h - ch) / 2;
        int[] c = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(px, (y0 + y) * w + x0, c, y * cw, cw);
        }
        return Scanner.colorVector(c, cw, ch, n);
    }

    static int[] truth() {
        Board b = new Board();
        b.make(Notation.uciToPacked("a3a4"));
        b.make(Notation.uciToPacked("d9e8"));
        b.make(Notation.uciToPacked("c3c4"));
        b.make(Notation.uciToPacked("i6i5"));
        int[] t = new int[90];
        System.arraycopy(b.sq, 0, t, 0, 90);
        return t;
    }

    public static void main(String[] args) throws Exception {
        String root = args[0];
        File shot = new File(args[1]);
        BufferedImage im = ImageIO.read(shot);
        int W = im.getWidth(), H = im.getHeight();
        int[] buf = argb(shot);
        int[] truth = truth();

        Lattice lat = new Lattice();
        lat.cx[0] = 78;  lat.cy[0] = 364;
        lat.cx[1] = 994; lat.cy[1] = 364;
        lat.cx[2] = 992; lat.cy[2] = 1453;
        lat.cx[3] = 78;  lat.cy[3] = 1452;

        int n = 20;
        int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
        String[] keys = {"red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
                "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};

        int[][] tplPx = new int[14][];
        int[] tplW = new int[14], tplH = new int[14];
        for (int i = 0; i < 14; i++) {
            File f = new File(root, "android/assets/skins/tiantian/" + keys[i] + ".png");
            tplPx[i] = argb(f);
            BufferedImage ti = ImageIO.read(f);
            tplW[i] = ti.getWidth();
            tplH[i] = ti.getHeight();
        }
        int[][] empPx = new int[8][];
        int[] empW = new int[8], empH = new int[8];
        for (int i = 0; i < 8; i++) {
            File f = new File(root, "android/assets/skins/tiantian/empty" + i + ".png");
            empPx[i] = argb(f);
            BufferedImage ti = ImageIO.read(f);
            empW[i] = ti.getWidth();
            empH[i] = ti.getHeight();
        }

        // 笔画路径（字形）对高亮圈不敏感，先看它单独能认多少。
        float[][] tr = new float[7][];
        float[][] tb = new float[7][];
        for (int i = 0; i < 7; i++) {
            tr[i] = Scanner.templateFrom(tplPx[i], tplW[i], tplH[i]);
            tb[i] = Scanner.templateFrom(tplPx[i + 7], tplW[i + 7], tplH[i + 7]);
        }
        Scanner.Result sr = Scanner.core(buf, W, H, lat, tr, tb, null);
        int sExact = 0, sFp = 0, sFn = 0;
        for (int i = 0; i < 90; i++) {
            if (truth[i] != 0 && sr.sq[i] == truth[i]) sExact++;
            if (truth[i] == 0 && sr.sq[i] != 0) sFp++;
            if (truth[i] != 0 && sr.sq[i] == 0) sFn++;
        }
        System.out.println("stroke filled=" + sr.filled + " unsure=" + sr.unsure
                + " exact=" + sExact + "/32 fp=" + sFp + " fn=" + sFn);

        float[] spans = {0.96f, 0.90f, 0.82f, 0.74f, 0.66f, 0.58f};        for (float span : spans) {
            float frac = span / 0.957f; // 模板裁片约 0.957 格
            float[][] t = new float[14][];
            for (int i = 0; i < 14; i++) t[i] = centerVector(tplPx[i], tplW[i], tplH[i], frac, n);
            float[][] e = new float[8][];
            for (int i = 0; i < 8; i++) e[i] = centerVector(empPx[i], empW[i], empH[i], frac, n);
            int exact = 0, fp = 0, fn = 0;
            StringBuilder bad = new StringBuilder();
            for (int i = 0; i < 90; i++) {
                int rank = Board.rank(i), file = Board.file(i);
                float[] v = Scanner.cellVectorSpan(buf, W, H, lat, rank, file, n, span);
                float eb = -2;
                for (float[] x : e) eb = Math.max(eb, dot(v, x));
                int best = -1;
                float bs = -2;
                for (int k = 0; k < 14; k++) {
                    float s = dot(v, t[k]);
                    if (s > bs) { bs = s; best = k; }
                }
                int got = (bs >= 0.82f && bs > eb + 0.015f) ? codes[best] : 0;
                if (truth[i] != 0 && got == truth[i]) exact++;
                if (truth[i] == 0 && got != 0) fp++;
                if (truth[i] != 0 && got == 0) fn++;
                if (got != truth[i]) {
                    bad.append(" r").append(rank).append("f").append(file)
                            .append(" want").append(truth[i]).append(" got").append(got)
                            .append(" s=").append(String.format("%.2f", bs))
                            .append(" e=").append(String.format("%.2f", eb));
                }
            }
            System.out.println("span=" + span + " frac=" + String.format("%.2f", frac)
                    + " exact=" + exact + "/32 fp=" + fp + " fn=" + fn + " |" + bad);
        }
    }
}
