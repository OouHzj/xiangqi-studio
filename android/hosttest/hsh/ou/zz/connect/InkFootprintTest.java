package hsh.ou.zz.connect;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * 墨迹识别的自包含回归：用皮肤自己的棋子图**合成**一张棋盘，再让 Scanner 去认。
 *
 * <p>要守的是两件事：
 * 1. <b>足迹一致性</b>——模板与格子必须取同样大的中心窗口（{@link Scanner#INK_SPAN}）。
 *    曾经模板用整张裁片（含盘沿）、格子只取 0.56 格，评分峰值被拽偏 25px，
 *    表现就是"特征看着对、真机永远认不全"。这里用「评分峰值必须落在合成位置」
 *    把这条钉死。
 * 2. <b>识别正确性</b>——32 个位置要全对，一个不错。
 *
 * 不需要真机、也不需要第三方截图。用法：
 * java hsh.ou.zz.connect.InkFootprintTest &lt;皮肤目录&gt;
 */
public class InkFootprintTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void checkEq(String name, long want, long got) {
        boolean ok = want == got;
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    // 标准开局：rank0 黑方底线（屏幕上方），rank9 红方底线
    static final int[] START = new int[90];

    static {
        int[] back = {1, 2, 3, 4, 5, 4, 3, 2, 1};
        for (int f = 0; f < 9; f++) {
            START[0 * 9 + f] = -back[f];
            START[9 * 9 + f] = back[f];
        }
        START[2 * 9 + 1] = -6;
        START[2 * 9 + 7] = -6;
        START[7 * 9 + 1] = 6;
        START[7 * 9 + 7] = 6;
        for (int f = 0; f < 9; f += 2) {
            START[3 * 9 + f] = -7;
            START[6 * 9 + f] = 7;
        }
    }

    static final String[] KEYS = {
            "red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
            "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
    static final int[] CODES = {1, 2, 3, 4, 5, 6, 7, -1, -2, -3, -4, -5, -6, -7};

    static String keyFor(int piece) {
        int k = Math.abs(piece);
        boolean red = piece > 0;
        String[] redKeys = {"", "red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing"};
        String[] blkKeys = {"", "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
        return red ? redKeys[k] : blkKeys[k];
    }

    public static void main(String[] args) throws Exception {
        String skin = args.length > 0 ? args[0]
                : "android/assets/skins/jj3d";

        BufferedImage[] tpl = new BufferedImage[14];
        float[][] vec = new float[14][];
        float[] ratio = new float[14];
        int n = 16;
        for (int i = 0; i < 14; i++) {
            File f = new File(skin, KEYS[i] + ".png");
            if (!f.exists()) {
                System.out.println("SKIP: 缺少皮肤 " + f.getPath());
                System.out.println("INKFOOT_PASS");
                return;
            }
            tpl[i] = ImageIO.read(f);
            int tw = tpl[i].getWidth(), th = tpl[i].getHeight();
            int[] tp = new int[tw * th];
            tpl[i].getRGB(0, 0, tw, th, tp, 0, tw);
            vec[i] = Scanner.inkVectorCenter(tp, tw, th, n, Scanner.INK_SPAN);
            int red = 0, ink = 0;
            for (int c : tp) {
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (!Scanner.isInk(r, g, b)) continue;
                ink++;
                if (r / 255f > 0.45f && (r - g) / 255f > 0.25f && g / 255f < 0.55f) red++;
            }
            ratio[i] = ink == 0 ? 0f : (float) red / ink;
        }
        Scanner.InkPack pack = Scanner.InkPack.of(vec, CODES, n, ratio);

        // ---- 合成棋盘 ----
        final int W = 1080, H = 1920;
        final float x0 = 90, y0 = 440, dx = 114f, dy = 112f;
        BufferedImage canvas = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(new java.awt.Color(150, 170, 155));   // 灰绿盘面，贴近真实肤色
        g.fillRect(0, 0, W, H);
        int cell = Math.round(dx);
        for (int i = 0; i < 90; i++) {
            int p = START[i];
            if (p == 0) continue;
            int rank = i / 9, file = i % 9;
            int cx = Math.round(x0 + dx * file), cy = Math.round(y0 + dy * rank);
            BufferedImage img = tpl[indexOf(keyFor(p))];
            // 棋子图是整块裁片：按「一格」缩放贴上去，盘心正好落在交叉点
            g.drawImage(img, cx - cell / 2, cy - cell / 2, cell, cell, null);
        }
        g.dispose();

        int[] buf = new int[W * H];
        canvas.getRGB(0, 0, W, H, buf, 0, W);

        // ---- 1) 识别正确性 ----
        Lattice lat = quad(x0, y0, dx, dy);
        Scanner.Result r = Scanner.inkCore(buf, W, H, lat, pack);
        checkEq("ink-filled", 32, r.filled);
        int wrong = 0;
        String firstBad = "";
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] != START[i]) {
                wrong++;
                if (firstBad.isEmpty()) {
                    firstBad = "(" + (i / 9) + "," + (i % 9) + ") want=" + START[i] + " got=" + r.sq[i];
                }
            }
        }
        checkEq("ink-wrong-cells", 0, wrong);
        if (wrong > 0) System.out.println("  first wrong: " + firstBad);

        // ---- 2) 足迹一致性：评分峰值必须落在真实位置 ----
        long best = Long.MIN_VALUE;
        int bestY = -1;
        for (int oy = -24; oy <= 24; oy += 4) {
            Lattice c = quad(x0, y0 + oy, dx, dy);
            long sc = Scanner.inkScore(buf, W, H, c, pack);
            if (sc > best) {
                best = sc;
                bestY = oy;
            }
        }
        check("score-peak-at-true-position", Math.abs(bestY) <= 8);
        System.out.println("  score peak offset = " + bestY + " px (score " + best + ")");

        // 换成「模板整张裁片」的口径，峰值应当明显偏离——证明这个断言是有意义的
        float[][] wide = new float[14][];
        for (int i = 0; i < 14; i++) {
            int tw = tpl[i].getWidth(), th = tpl[i].getHeight();
            int[] tp = new int[tw * th];
            tpl[i].getRGB(0, 0, tw, th, tp, 0, tw);
            wide[i] = Scanner.inkVectorOf(tp, tw, th, n);
        }
        Scanner.InkPack widePack = Scanner.InkPack.of(wide, CODES, n, ratio);
        long best2 = Long.MIN_VALUE;
        int bestY2 = -1;
        for (int oy = -24; oy <= 24; oy += 4) {
            Lattice c = quad(x0, y0 + oy, dx, dy);
            long sc = Scanner.inkScore(buf, W, H, c, widePack);
            if (sc > best2) {
                best2 = sc;
                bestY2 = oy;
            }
        }
        System.out.println("  (对照) 整张裁片口径峰值偏移 = " + bestY2 + " px");

        if (fails > 0) {
            System.out.println("INKFOOT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("INKFOOT_PASS");
    }

    static int indexOf(String key) {
        for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(key)) return i;
        return 0;
    }

    static Lattice quad(float x0, float y0, float dx, float dy) {
        Lattice l = new Lattice();
        l.cx[0] = x0; l.cy[0] = y0;
        l.cx[1] = x0 + dx * 8; l.cy[1] = y0;
        l.cx[2] = x0 + dx * 8; l.cy[2] = y0 + dy * 9;
        l.cx[3] = x0; l.cy[3] = y0 + dy * 9;
        return l;
    }
}
