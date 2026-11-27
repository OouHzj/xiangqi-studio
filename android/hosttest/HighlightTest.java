import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/**
 * 宿主机回归：目标 App 给刚走的子加高亮圈、给起点画十字时，全彩模板会把棋子判成空点。
 * 学习“带圈变体”后应该恢复 32/32，同时不能污染干净盘面。
 *
 * 用法：HighlightTest <repo-root> <live-shot.png> <clean-shot.png>
 */
public class HighlightTest {

    static int pass, fail;

    static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + (detail == null ? "" : "  " + detail));
        if (ok) pass++; else fail++;
    }

    static int[] argb(File f) throws Exception {
        BufferedImage im = ImageIO.read(f);
        int w = im.getWidth(), h = im.getHeight();
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w);
        return p;
    }

    static Scanner.ColorPack packFromAssets(String root) throws Exception {
        int n = 20;
        int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
        String[] keys = {"red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
                "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
        float[][] t = new float[14][];
        for (int i = 0; i < 14; i++) {
            File f = new File(root, "android/assets/skins/tiantian/" + keys[i] + ".png");
            t[i] = Scanner.colorVector(argb(f), ImageIO.read(f).getWidth(), ImageIO.read(f).getHeight(), n);
        }
        float[][] e = new float[8][];
        for (int i = 0; i < 8; i++) {
            File f = new File(root, "android/assets/skins/tiantian/empty" + i + ".png");
            e[i] = Scanner.colorVector(argb(f), ImageIO.read(f).getWidth(), ImageIO.read(f).getHeight(), n);
        }
        return new Scanner.ColorPack(e, t, codes, n, 0.82f);
    }

    static int[] truth(int[] moves) {
        Board b = new Board();
        for (int m : moves) b.make(m);
        int[] t = new int[90];
        System.arraycopy(b.sq, 0, t, 0, 90);
        return t;
    }

    static int[] score(Scanner.Result r, int[] truth) {
        int exact = 0, fp = 0, fn = 0;
        for (int i = 0; i < 90; i++) {
            if (truth[i] != 0 && r.sq[i] == truth[i]) exact++;
            if (truth[i] == 0 && r.sq[i] != 0) fp++;
            if (truth[i] != 0 && r.sq[i] == 0) fn++;
        }
        return new int[]{exact, fp, fn};
    }

    static Lattice lat78() {
        Lattice l = new Lattice();
        l.cx[0] = 78;  l.cy[0] = 364;
        l.cx[1] = 994; l.cy[1] = 364;
        l.cx[2] = 992; l.cy[2] = 1453;
        l.cx[3] = 78;  l.cy[3] = 1452;
        return l;
    }

    public static void main(String[] args) throws Exception {
        String root = args[0];
        int[] live = argb(new File(args[1]));
        int[] clean = argb(new File(args[2]));
        int lw = ImageIO.read(new File(args[1])).getWidth();
        int lh = ImageIO.read(new File(args[1])).getHeight();
        int cw = ImageIO.read(new File(args[2])).getWidth();
        int ch = ImageIO.read(new File(args[2])).getHeight();

        // 实战盘面：开局 + 兵三进一（a3a4）+ 士6进5（d9e8），a4 兵和 e8 士带高亮圈。
        int[] moves = {Notation.uciToPacked("a3a4"), Notation.uciToPacked("d9e8")};
        int[] liveTruth = truth(moves);

        Lattice liveLat = lat78();
        Scanner.ColorPack pack = packFromAssets(root);
        int[] before = score(Scanner.colorCore(live, lw, lh, liveLat, pack), liveTruth);

        // 学两个带圈变体（实际 App 里由“上一帧有子、这一帧判空”自动触发）。
        int[] ringed = {13, 45}; // e8 士, a4 兵
        for (int idx : ringed) {
            float[] v = Scanner.cellVector(live, lw, lh, liveLat,
                    Board.rank(idx), Board.file(idx), pack.n, liveLat.cell(Board.rank(idx), Board.file(idx)));
            pack.addVariant(liveTruth[idx], v);
        }
        int[] after = score(Scanner.colorCore(live, lw, lh, liveLat, pack), liveTruth);

        System.out.println("live before variants exact=" + before[0] + "/32 fp=" + before[1] + " fn=" + before[2]);
        System.out.println("live after  variants exact=" + after[0] + "/32 fp=" + after[1] + " fn=" + after[2]
                + " variants=" + pack.variantCount);
        check("live-before-has-misses", before[0] < 32, "exact=" + before[0]);
        check("live-after-32", after[0] == 32 && after[1] == 0 && after[2] == 0,
                "exact=" + after[0] + " fp=" + after[1] + " fn=" + after[2]);

        // 干净盘面不能因为学了变体而变差
        Lattice cleanLat = new Lattice();
        cleanLat.cx[0] = 75;  cleanLat.cy[0] = 365;
        cleanLat.cx[1] = 995; cleanLat.cy[1] = 365;
        cleanLat.cx[2] = 995; cleanLat.cy[2] = 1454;
        cleanLat.cx[3] = 75;  cleanLat.cy[3] = 1454;
        int[] cleanTruth = truth(new int[0]);
        int[] c = score(Scanner.colorCore(clean, cw, ch, cleanLat, pack), cleanTruth);
        System.out.println("clean after variants exact=" + c[0] + "/32 fp=" + c[1] + " fn=" + c[2]);
        check("clean-still-32", c[0] == 32 && c[1] == 0 && c[2] == 0,
                "exact=" + c[0] + " fp=" + c[1] + " fn=" + c[2]);

        System.out.println(fail == 0 ? "HIGHLIGHT_PASS" : "HIGHLIGHT_FAIL");
        if (fail != 0) System.exit(1);
    }
}
