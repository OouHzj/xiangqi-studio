import hsh.ou.zz.Board;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

import javax.imageio.ImageIO;

/**
 * 宿主机回归：把天天象棋的平面截图“掰”成 3D 斜视梯形（近大远小），
 * 再用同一个 Lattice 去识别。验证两件事：
 *   1) 四角是矩形时，单应铺点与旧的双线性完全一致（不破坏已有 32/32）；
 *   2) 梯形棋盘上，单应铺点 + 按格采样仍能 32/32，而双线性铺点会明显掉点。
 *
 * 用法：PerspectiveTest <repo-root> <shot.png>
 */
public class PerspectiveTest {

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

    static int bilinear(int[] buf, int w, int h, float fx, float fy) {
        float x = fx < 0 ? 0 : (fx > w - 1.001f ? w - 1.001f : fx);
        float y = fy < 0 ? 0 : (fy > h - 1.001f ? h - 1.001f : fy);
        int x0 = (int) x, y0 = (int) y;
        int x1 = x0 + 1 < w ? x0 + 1 : x0;
        int y1 = y0 + 1 < h ? y0 + 1 : y0;
        float tx = x - x0, ty = y - y0;
        int c00 = buf[y0 * w + x0], c10 = buf[y0 * w + x1];
        int c01 = buf[y1 * w + x0], c11 = buf[y1 * w + x1];
        int r = mix(mix((c00 >> 16) & 255, (c10 >> 16) & 255, tx),
                mix((c01 >> 16) & 255, (c11 >> 16) & 255, tx), ty);
        int g = mix(mix((c00 >> 8) & 255, (c10 >> 8) & 255, tx),
                mix((c01 >> 8) & 255, (c11 >> 8) & 255, tx), ty);
        int b = mix(mix(c00 & 255, c10 & 255, tx), mix(c01 & 255, c11 & 255, tx), ty);
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    static int mix(int a, int b, float t) {
        return (int) (a + (b - a) * t + 0.5f);
    }

    static float dot(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -2f;
        float s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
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

    static int[] opening() {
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
        return init;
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

    /** 用指定采样窗口重跑一遍分类（与 colorCore 同一套阈值），返回命中数。 */
    static int classify(int[] img, int W, int H, Lattice lat, Scanner.ColorPack pack,
                        int[] truth, float span) {
        int exact = 0;
        for (int i = 0; i < 90; i++) {
            float[] v = Scanner.cellVectorSpan(img, W, H, lat, Board.rank(i), Board.file(i), pack.n, span);
            int got = 0;
            if (v != null) {
                float eb = -2;
                for (float[] e : pack.empties) eb = Math.max(eb, dot(v, e));
                int best = -1;
                float bs = -2;
                for (int t = 0; t < pack.templates.length; t++) {
                    float s = dot(v, pack.templates[t]);
                    if (s > bs) { bs = s; best = t; }
                }
                if (best >= 0 && bs >= pack.threshold && bs > eb + 0.015f) got = pack.codes[best];
            }
            if (truth[i] != 0 && got == truth[i]) exact++;
        }
        return exact;
    }

    public static void main(String[] args) throws Exception {
        String root = args[0];
        File shot = new File(args[1]);
        BufferedImage im = ImageIO.read(shot);
        int W = im.getWidth(), H = im.getHeight();
        int[] src = argb(shot);
        int[] truth = opening();
        Scanner.ColorPack pack = packFromAssets(root);

        Lattice base = new Lattice();
        base.cx[0] = 75;  base.cy[0] = 365;
        base.cx[1] = 995; base.cy[1] = 365;
        base.cx[2] = 995; base.cy[2] = 1454;
        base.cx[3] = 75;  base.cy[3] = 1454;

        // ---- 1. 矩形四角：单应与双线性必须一致 ----
        Random rnd = new Random(20261102L);
        float[] pa = new float[2], pb = new float[2];
        double maxDiff = 0;
        for (int k = 0; k < 200; k++) {
            float u = rnd.nextFloat() * 1.2f - 0.1f;
            float v = rnd.nextFloat() * 1.2f - 0.1f;
            base.pointUV(u, v, pa);
            base.perspective = false;
            base.pointUV(u, v, pb);
            base.perspective = true;
            maxDiff = Math.max(maxDiff, Math.hypot(pa[0] - pb[0], pa[1] - pb[1]));
        }
        check("affine-lattice-identical", maxDiff < 1e-3, "maxDiff=" + String.format("%.6f", maxDiff));

        // ---- 2. 平面截图基线 ----
        int[] b0 = score(Scanner.colorCore(src, W, H, base, pack), truth);
        check("flat-board-32", b0[0] == 32 && b0[1] == 0 && b0[2] == 0,
                "exact=" + b0[0] + "/32 fp=" + b0[1] + " fn=" + b0[2]);

        // ---- 3. 掰成梯形：上边 660px、下边 980px，模拟 3D 近大远小 ----
        Lattice dst = new Lattice();
        dst.cx[0] = 210; dst.cy[0] = 300;
        dst.cx[1] = 870; dst.cy[1] = 300;
        dst.cx[2] = 1030; dst.cy[2] = 1500;
        dst.cx[3] = 50;   dst.cy[3] = 1500;

        int[] warp = new int[W * H];
        float[] uv = new float[2], sp = new float[2];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                dst.inverse(x + 0.5f, y + 0.5f, uv);
                if (uv[0] < -0.3f || uv[0] > 1.3f || uv[1] < -0.3f || uv[1] > 1.3f) {
                    warp[y * W + x] = 0xff101010;
                    continue;
                }
                base.pointUV(uv[0], uv[1], sp);
                warp[y * W + x] = bilinear(src, W, H, sp[0], sp[1]);
            }
        }

        // ---- 4. 梯形棋盘：单应 vs 双线性 ----
        dst.perspective = true;
        Scanner.Result pr = Scanner.colorCore(warp, W, H, dst, pack);
        int[] hp = score(pr, truth);
        dst.perspective = false;
        int[] hb = score(Scanner.colorCore(warp, W, H, dst, pack), truth);
        dst.perspective = true;
        for (int i = 0; i < 90; i++) {
            if (truth[i] != pr.sq[i]) {
                System.out.println("  diff rank" + Board.rank(i) + "file" + Board.file(i)
                        + " want " + Board.pieceName(truth[i]) + " got " + Board.pieceName(pr.sq[i])
                        + " conf=" + String.format("%.3f", pr.conf[i]));
                int idx = i;
                float[] v = Scanner.cellVector(warp, W, H, dst, Board.rank(idx), Board.file(idx), pack.n,
                        dst.cell(Board.rank(idx), Board.file(idx)));
                float bestEmpty = -2;
                for (float[] e : pack.empties) bestEmpty = Math.max(bestEmpty, dot(v, e));
                System.out.println("    bestEmpty=" + String.format("%.3f", bestEmpty));
                for (int t = 0; t < pack.templates.length; t++) {
                    System.out.println("    t" + t + " code=" + pack.codes[t] + " "
                            + String.format("%.3f", dot(v, pack.templates[t])));
                }
            }
        }

        System.out.println("warped perspective exact=" + hp[0] + "/32 fp=" + hp[1] + " fn=" + hp[2]);
        System.out.println("warped bilinear    exact=" + hb[0] + "/32 fp=" + hb[1] + " fn=" + hb[2]);

        // 采样窗口对比：透视下窗口越大越容易把棋盘外的 UI 吃进来。
        float[] spans = {0.96f, 0.90f, 0.84f, 0.78f};
        for (float span : spans) {
            System.out.println("span=" + span
                    + " flat=" + classify(src, W, H, base, pack, truth, span) + "/32"
                    + " warped=" + classify(warp, W, H, dst, pack, truth, span) + "/32");
        }
        check("warped-3d-32", hp[0] == 32 && hp[1] == 0 && hp[2] == 0,
                "exact=" + hp[0] + "/32 fp=" + hp[1] + " fn=" + hp[2]);
        check("projective-beats-bilinear", hp[0] >= hb[0],
                "projective=" + hp[0] + " bilinear=" + hb[0]);

        // ---- 5. 屏幕坐标反算回格点 ----
        double maxRt = 0;
        for (int k = 0; k < 200; k++) {
            float u = rnd.nextFloat(), v = rnd.nextFloat();
            dst.pointUV(u, v, pa);
            dst.inverse(pa[0], pa[1], uv);
            maxRt = Math.max(maxRt, Math.hypot(uv[0] - u, uv[1] - v));
        }
        check("inverse-roundtrip", maxRt < 2e-3, "maxErr=" + String.format("%.6f", maxRt));

        System.out.println(fail == 0 ? "PERSPECTIVE_PASS" : "PERSPECTIVE_FAIL");
        if (fail != 0) System.exit(1);
    }
}
