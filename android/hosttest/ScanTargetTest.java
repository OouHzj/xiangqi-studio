import hsh.ou.zz.Board;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * 宿主机回归：拿天天象棋（目标 App）截图 + 悬浮校准得到的四角，跑同一份 Scanner.core。
 * 用法：ScanTargetTest <repo-root> <shot.png>
 */
public class ScanTargetTest {

    static int[] argb(File f) throws Exception {
        BufferedImage im = ImageIO.read(f);
        int w = im.getWidth(), h = im.getHeight();
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w);
        return p;
    }

    static int w(File f) throws Exception { return ImageIO.read(f).getWidth(); }
    static int h(File f) throws Exception { return ImageIO.read(f).getHeight(); }

    static int[] crop(int[] buf, int w, int h, int cx, int cy, int half) {
        int x0 = Math.max(0, cx - half), x1 = Math.min(w, cx + half);
        int y0 = Math.max(0, cy - half), y1 = Math.min(h, cy + half);
        int cw = x1 - x0, ch = y1 - y0;
        int[] out = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(buf, (y0 + y) * w + x0, out, y * cw, cw);
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        String root = args[0];
        File shot = new File(args[1]);
        int sw = w(shot), sh = h(shot);
        int[] buf = argb(shot);

        // 2026-11-02 在 MuMu/天天象棋上悬浮校准得到的四角。
        Lattice lat = new Lattice();
        lat.cx[0] = 75;  lat.cy[0] = 365;
        lat.cx[1] = 995; lat.cy[1] = 365;
        lat.cx[2] = 995; lat.cy[2] = 1454;
        lat.cx[3] = 75;  lat.cy[3] = 1454;
        lat.pieceSize = 0.9f;

        String[] rk = {"che", "ma", "xiang", "shi", "shuai", "pao", "bing"};
        String[] bk = {"che", "ma", "xiang", "shi", "jiang", "pao", "zu"};
        float[][] tr = new float[7][];
        float[][] tb = new float[7][];
        for (int i = 0; i < 7; i++) {
            File rf = new File(root, "android/assets/skins/default/red_" + rk[i] + ".png");
            File bf = new File(root, "android/assets/skins/default/black_" + bk[i] + ".png");
            tr[i] = Scanner.templateFrom(argb(rf), w(rf), h(rf));
            tb[i] = Scanner.templateFrom(argb(bf), w(bf), h(bf));
        }

        int sigCount = 0;
        Board truth = new Board();
        for (int i = 0; i < 90; i++) {
            if (truth.sq[i] != 0 && Scanner.signature(buf, sw, sh, lat, i) != null) sigCount++;
        }
        System.out.println("signature(side!=0) " + sigCount + "/32");

        // ---- 全彩模板（目标皮肤路线）----
        int n = 20;
        int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
        int[] init = new int[90];
        int[] back = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.A, Board.B, Board.N, Board.R};
        for (int f = 0; f < 9; f++) init[f] = -back[f];
        init[2 * 9 + 1] = -Board.C;
        init[2 * 9 + 7] = -Board.C;
        for (int f = 0; f < 9; f += 2) init[3 * 9 + f] = -Board.P;
        for (int f = 0; f < 9; f++) init[9 * 9 + f] = back[f];
        init[7 * 9 + 1] = Board.C;
        init[7 * 9 + 7] = Board.C;
        for (int f = 0; f < 9; f += 2) init[6 * 9 + f] = Board.P;

        float[] pt = new float[2];
        lat.point(4, 4, pt);
        float cell = lat.cell(4, 4);
        int half = Math.max(8, (int) (cell * 0.48f));
        int sidePx = 2 * half;

        int[] emptyIdx = {1 * 9 + 4, 8 * 9 + 4, 4 * 9 + 0, 4 * 9 + 4,
                4 * 9 + 8, 5 * 9 + 0, 5 * 9 + 4, 5 * 9 + 8};
        float[][] empties = new float[emptyIdx.length][];
        for (int k = 0; k < emptyIdx.length; k++) {
            int i = emptyIdx[k];
            empties[k] = Scanner.cellVector(buf, sw, sh, lat, Board.rank(i), Board.file(i), n,
                    lat.cell(Board.rank(i), Board.file(i)));
        }

        float[][] ct = new float[14][];
        for (int ci = 0; ci < 14; ci++) {
            for (int i = 0; i < 90; i++) {
                if (init[i] != codes[ci]) continue;
                ct[ci] = Scanner.cellVector(buf, sw, sh, lat, Board.rank(i), Board.file(i), n,
                        lat.cell(Board.rank(i), Board.file(i)));
                break;
            }
        }
        Scanner.ColorPack pack = new Scanner.ColorPack(empties, ct, codes, n, 0.82f);
        Scanner.Result cr = Scanner.colorCore(buf, sw, sh, lat, pack);
        int cTotal = 0, cExact = 0, cFp = 0, cFn = 0;
        for (int i = 0; i < 90; i++) {
            if (init[i] != 0) cTotal++;
            if (cr.sq[i] == init[i] && init[i] != 0) cExact++;
            if (cr.sq[i] != 0 && init[i] == 0) cFp++;
            if (cr.sq[i] == 0 && init[i] != 0) cFn++;
        }
        System.out.println("color filled=" + cr.filled + " unsure=" + cr.unsure
                + " exact=" + cExact + "/" + cTotal + " fp=" + cFp + " fn=" + cFn);
        System.out.println(cExact == cTotal && cFp == 0 && cFn == 0
                ? "COLOR_TARGET_PASS" : "COLOR_TARGET_FAIL");

        // 再用入库的 tiantian skin 资源跑一次，验证 App 里 ColorPack.fromSkin 的输入。
        String[] keys = {"red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
                "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
        float[][] at = new float[14][];
        for (int i = 0; i < 14; i++) {
            File f = new File(root, "android/assets/skins/tiantian/" + keys[i] + ".png");
            at[i] = Scanner.colorVector(argb(f), w(f), h(f), n);
        }
        float[][] ae = new float[8][];
        for (int i = 0; i < 8; i++) {
            File f = new File(root, "android/assets/skins/tiantian/empty" + i + ".png");
            ae[i] = Scanner.colorVector(argb(f), w(f), h(f), n);
        }
        Scanner.ColorPack ap = new Scanner.ColorPack(ae, at, codes, n, 0.82f);
        Scanner.Result ar = Scanner.colorCore(buf, sw, sh, lat, ap);
        int aExact = 0, aFp = 0, aFn = 0;
        for (int i = 0; i < 90; i++) {
            if (ar.sq[i] == init[i] && init[i] != 0) aExact++;
            if (ar.sq[i] != 0 && init[i] == 0) aFp++;
            if (ar.sq[i] == 0 && init[i] != 0) aFn++;
        }
        System.out.println("asset color filled=" + ar.filled + " unsure=" + ar.unsure
                + " exact=" + aExact + "/32 fp=" + aFp + " fn=" + aFn);
        System.out.println(aExact == 32 && aFp == 0 && aFn == 0
                ? "ASSET_COLOR_PASS" : "ASSET_COLOR_FAIL");

        Scanner.Result r = Scanner.core(buf, sw, sh, lat, tr, tb, null);
        int total = 0, exact = 0, side = 0, fp = 0, fn = 0;
        for (int i = 0; i < 90; i++) {
            if (truth.sq[i] != 0) total++;
            if (r.sq[i] == truth.sq[i] && truth.sq[i] != 0) exact++;
            if (r.sq[i] != 0 && Integer.signum(r.sq[i]) == Integer.signum(truth.sq[i])) side++;
            if (r.sq[i] != 0 && truth.sq[i] == 0) fp++;
            if (r.sq[i] == 0 && truth.sq[i] != 0) fn++;
            if (r.sq[i] != truth.sq[i]) {
                System.out.println("  diff rank" + (i / 9) + "file" + (i % 9)
                        + " want " + Board.pieceName(truth.sq[i])
                        + " got " + Board.pieceName(r.sq[i]));
            }
        }
        System.out.println("shot " + sw + "x" + sh + " filled=" + r.filled
                + " unsure=" + r.unsure + " exact=" + exact + "/" + total
                + " side=" + side + " fp=" + fp + " fn=" + fn);
        // 目标 App 走的是全彩模板路径；笔画路径只作为“默认皮肤模型不通用”的诊断输出。
        boolean ok = cExact == cTotal && cFp == 0 && cFn == 0
                && aExact == 32 && aFp == 0 && aFn == 0;
        System.out.println(ok ? "TARGET_SKIN_PASS" : "TARGET_SKIN_FAIL");
        if (!ok) System.exit(1);
    }
}
