import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** 在宿主机上跑出厂那份 Scanner：拿真机截图 + 实测矩形，比对参考局面。
 *  用法： ScanTest <工程根> [uci着法...]
 *  参考局面由已单测过的 Board 重放这些着法得到，所以能测带吃子的中局，不只是开局。 */
public class ScanTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("  PASS " + name); }
        else { fail++; System.out.println("  FAIL " + name); }
    }

    static int[] argb(File f) throws Exception {
        BufferedImage im = ImageIO.read(f);
        int w = im.getWidth(), h = im.getHeight();
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w);
        return p;
    }

    static int w(File f) throws Exception { return ImageIO.read(f).getWidth(); }

    static int h(File f) throws Exception { return ImageIO.read(f).getHeight(); }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0] : ".";
        File shotFile = new File(root, "shots/board2.png");
        for (String a : args) {
            if (a.endsWith(".png")) shotFile = new File(a.startsWith(root) ? a : root + "/" + a);
        }
        if (!shotFile.exists()) {
            System.out.println("缺截图 " + shotFile.getAbsolutePath());
            System.exit(2);
        }
        Board g = new Board();
        for (int k = 1; k < args.length; k++) {
            if (args[k].endsWith(".png")) continue;
            int mv = Notation.uciToPacked(args[k]);
            if (mv <= 0 || !g.legal(mv)) {
                System.out.println("非法参考着法 " + args[k]);
                System.exit(2);
            }
            g.make(mv);
        }
        int[] truth = g.sq;
        int totalTruth = 0;
        for (int v : truth) if (v != 0) totalTruth++;

        int sw = w(shotFile), sh = h(shotFile);
        int[] buf = argb(shotFile);

        Lattice lat = new Lattice();
        lat.cx[0] = 101; lat.cy[0] = 229;
        lat.cx[1] = 1025; lat.cy[1] = 229;
        lat.cx[2] = 1025; lat.cy[2] = 1276;
        lat.cx[3] = 101; lat.cy[3] = 1276;
        lat.pieceSize = 0.99f;

        String[] rk = {"che", "ma", "xiang", "shi", "shuai", "pao", "bing"};
        String[] bk = {"che", "ma", "xiang", "shi", "jiang", "pao", "zu"};
        float[][] tr = new float[7][];
        float[][] tb = new float[7][];
        for (int i = 0; i < 7; i++) {
            File rf = new File(root, "assets/skins/default/red_" + rk[i] + ".png");
            File bf = new File(root, "assets/skins/default/black_" + bk[i] + ".png");
            tr[i] = Scanner.templateFrom(argb(rf), w(rf), h(rf));
            tb[i] = Scanner.templateFrom(argb(bf), w(bf), h(bf));
        }

        Scanner.Result r = Scanner.core(buf, sw, sh, lat, tr, tb, null);
        int exact = 0, sideOk = 0, fp = 0, fn = 0;
        StringBuilder bad = new StringBuilder();
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] == truth[i] && truth[i] != 0) exact++;
            if (r.sq[i] != 0 && Integer.signum(r.sq[i]) == Integer.signum(truth[i])) sideOk++;
            if (r.sq[i] != 0 && truth[i] == 0) fp++;
            if (r.sq[i] == 0 && truth[i] != 0) fn++;
            if (r.sq[i] != truth[i]) {
                bad.append(" rank").append(i / 9).append("file").append(i % 9)
                   .append(" 期望 ").append(Board.pieceName(truth[i]))
                   .append(" 得到 ").append(Board.pieceName(r.sq[i])).append(';');
            }
        }
        System.out.println("截图 " + sw + "x" + sh + "  参考 " + totalTruth
                + " 子  识别 " + r.filled + " 子  待确认 " + r.unsure);
        check("子种全对 " + exact + "/" + totalTruth, exact == totalTruth);
        check("颜色全对 " + sideOk + "/" + totalTruth, sideOk == totalTruth);
        check("无虚检", fp == 0);
        check("无漏检", fn == 0);
        if (bad.length() > 0) System.out.println("  差异:" + bad);

        // 学习链路：把本图若干点的签名存进 Learned，序列化往返后再扫一次，
        // 断言匹配确实走了学习库（这只验证接线，不等于跨画风的识别率）。
        hsh.ou.zz.connect.Learned learned = new hsh.ou.zz.connect.Learned();
        int[] teach = {0, 4, 22, 81, 85, 64, 2, 6};
        for (int i : teach) {
            float[] sig = Scanner.signature(buf, sw, sh, lat, i);
            if (sig != null && truth[i] != 0) {
                learned.add(hsh.ou.zz.connect.Learned.codeOf(truth[i]), sig);
            }
        }
        hsh.ou.zz.connect.Learned rt = hsh.ou.zz.connect.Learned.decode(learned.encode());
        check("学习库序列化往返 " + learned.size() + " 条",
                learned.size() >= 6 && rt.size() == learned.size());
        Scanner.Result r2 = Scanner.core(buf, sw, sh, lat, tr, tb, rt);
        int hits = 0, exact2 = 0;
        for (int i = 0; i < 90; i++) {
            if (r2.source[i] == 1) hits++;
            if (r2.sq[i] == truth[i] && truth[i] != 0) exact2++;
        }
        check("自家画风时学习库不插手（" + hits + " 个点）", hits == 0);
        check("带学习库仍然全对 " + exact2 + "/" + totalTruth, exact2 == totalTruth);

        // 模拟外盘：皮肤模板不可用（全给 null），只能靠学下来的签名
        Scanner.Result foreign = Scanner.core(buf, sw, sh, lat, null, null, rt);
        int fExact = 0, fHits = 0;
        for (int i = 0; i < 90; i++) {
            if (foreign.source[i] == 1) fHits++;
            if (foreign.sq[i] == truth[i] && truth[i] != 0) fExact++;
        }
        check("无模板时改走学习库（" + fHits + " 个点）", fHits >= 8);
        check("无模板时学习库认回 " + fExact + "/" + totalTruth + " 教过" + rt.size() + "条",
                fExact >= 8);

        System.out.println();
        System.out.println(fail == 0 ? "SCAN_ALL_PASS " + pass + " 条" : "SCAN_FAILED " + fail);
        if (fail > 0) System.exit(1);
    }
}
