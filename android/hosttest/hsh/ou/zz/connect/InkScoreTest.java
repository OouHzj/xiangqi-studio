package hsh.ou.zz.connect;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * 用**真正的** Scanner.inkScore 在宿主机上画分数地形。
 *
 * 之前是拿 Python 近似复刻，结论和 App 里的实测对不上（离线峰值 y0=432，App 收敛到 338），
 * 所以直接把 Java 实现拿来跑，避免"复刻误差"。
 *
 * 用法：java hsh.ou.zz.connect.InkScoreTest &lt;截图&gt; &lt;皮肤目录&gt;
 */
public class InkScoreTest {

    static final String[] KEYS = {
            "red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
            "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
    static final int[] CODES = {1, 2, 3, 4, 5, 6, 7, -1, -2, -3, -4, -5, -6, -7};

    static int[] pixels(File f) throws Exception {
        BufferedImage img = ImageIO.read(f);
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        img.getRGB(0, 0, w, h, px, 0, w);
        return px;
    }

    public static void main(String[] args) throws Exception {
        String shot = args.length > 0 ? args[0] : "E:\\deepseek\\apk_re\\verify\\an1.png";
        String skin = args.length > 1 ? args[1]
                : "E:\\deepseek\\xiangqi-studio\\android\\assets\\skins\\jj3d";
        int n = args.length > 2 ? Integer.parseInt(args[2]) : 16;

        BufferedImage img = ImageIO.read(new File(shot));
        int w = img.getWidth(), h = img.getHeight();
        int[] buf = new int[w * h];
        img.getRGB(0, 0, w, h, buf, 0, w);

        float[][] tpl = new float[14][];
        float[] ratio = new float[14];
        for (int i = 0; i < 14; i++) {
            File f = new File(skin, KEYS[i] + ".png");
            BufferedImage bi = ImageIO.read(f);
            int tw = bi.getWidth(), th = bi.getHeight();
            int[] tp = new int[tw * th];
            bi.getRGB(0, 0, tw, th, tp, 0, tw);
            tpl[i] = Scanner.inkVectorCenter(tp, tw, th, n, Scanner.INK_SPAN);
            int red = 0, ink = 0;
            for (int c : tp) {
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (!Scanner.isInk(r, g, b)) continue;
                ink++;
                if (r / 255f > 0.45f && (r - g) / 255f > 0.25f && g / 255f < 0.55f) red++;
            }
            ratio[i] = ink == 0 ? 0f : (float) red / ink;
        }
        Scanner.InkPack pack = Scanner.InkPack.of(tpl, CODES, n, ratio);
        System.out.println("shot " + w + "x" + h + "  n=" + n);

        long best = Long.MIN_VALUE;
        int bestY = -1;
        System.out.println("  y0  |  inkScore");
        for (int y0 = 390; y0 <= 454; y0 += 4) {
            Lattice l = new Lattice();
            l.cx[0] = 90; l.cy[0] = y0;
            l.cx[1] = 1002; l.cy[1] = y0;
            l.cx[2] = 999; l.cy[2] = y0 + 9 * 113.2f;
            l.cx[3] = 87; l.cy[3] = y0 + 9 * 113.2f;
            long sc = Scanner.inkScore(buf, w, h, l, pack);
            System.out.printf("%5d | %d%n", y0, sc);
            if (sc > best) {
                best = sc;
                bestY = y0;
            }
        }
        System.out.println("峰值 y0=" + bestY + "  score=" + best);
    }
}
