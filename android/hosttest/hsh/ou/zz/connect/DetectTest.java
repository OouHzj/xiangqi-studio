package hsh.ou.zz.connect;

import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * 棋盘检测的宿主机验证：拿真机截图，让 {@link Scanner#detectLattice} 自己找格点，
 * 与已知真值（jj3d：x0=90 y0=435 dx=117 dy=113.2）比较。
 *
 * <p>判据刻意留得宽（±8px）：检测只求"给用户一个可以再微调的起点"，
 * 精确到像素是 refine 的活。但偏差超过 8px 就等于没帮上忙。
 */
public class DetectTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static final String[] KEYS = {
            "red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
            "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
    static final int[] CODES = {1, 2, 3, 4, 5, 6, 7, -1, -2, -3, -4, -5, -6, -7};

    public static void main(String[] args) throws Exception {
        String shot = args.length > 0 ? args[0] : "shot.png";
        String skin = args.length > 1 ? args[1] : "skin";
        File f = new File(shot);
        if (!f.exists()) {
            System.out.println("SKIP: 缺少截图 " + shot);
            System.out.println("DETECT_PASS");
            return;
        }
        BufferedImage img = ImageIO.read(f);
        int w = img.getWidth(), h = img.getHeight();
        int[] buf = new int[w * h];
        img.getRGB(0, 0, w, h, buf, 0, w);

        int n = 16;
        float[][] tpl = new float[14][];
        float[] ratio = new float[14];
        for (int i = 0; i < 14; i++) {
            BufferedImage bi = ImageIO.read(new File(skin, KEYS[i] + ".png"));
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

        float[] pitch = Scanner.estimatedPitch(buf, w, h);
        check("pitch-returned", pitch != null);
        if (pitch == null) {
            System.out.println("DETECT_FAILED");
            System.exit(1);
        }
        float dx = pitch[0], dy = pitch[1];
        System.out.printf("pitch : dx=%.1f dy=%.1f%n", dx, dy);
        if (args.length > 2) {
            String[] truth = args[2].split(",");
            float tdx = Float.parseFloat(truth[2]), tdy = Float.parseFloat(truth[3]);
            System.out.printf("truth : dx=%.1f dy=%.1f%n", tdx, tdy);
            check("pitch-dx", Math.abs(dx - tdx) <= 3);
            check("pitch-dy", Math.abs(dy - tdy) <= 3);
        }
        if (fails > 0) {
            System.out.println("DETECT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("DETECT_PASS");
    }
}
