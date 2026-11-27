import hsh.ou.zz.connect.AutoCorners;
import hsh.ou.zz.connect.Lattice;

/** 自动取角：合成一张"棋子按 9x10 摆好"的图，验证包围盒与四角换算。 */
public class AutoCornersTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + name + "  " + detail); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** 造一张 w×h 的图，按给定格子中心画棋子（深色圆点）。 */
    static int[] board(int w, int h, float x0, float y0, float x1, float y1, int skip) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = 0xFFF2E2C0;   // 木色底
        float cw = (x1 - x0) / 8f, ch = (y1 - y0) / 9f;
        int n = 0;
        for (int r = 0; r < 10; r++) {
            for (int f = 0; f < 9; f++) {
                if (n++ == skip) continue;
                int cx = Math.round(x0 + cw * f), cy = Math.round(y0 + ch * r);
                int rad = Math.max(4, Math.round(Math.min(cw, ch) * 0.40f));
                for (int dy = -rad; dy <= rad; dy++) {
                    for (int dx = -rad; dx <= rad; dx++) {
                        if (dx * dx + dy * dy > rad * rad) continue;
                        int x = cx + dx, y = cy + dy;
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        px[y * w + x] = 0xFF1A1A1A;
                    }
                }
            }
        }
        return px;
    }

    public static void main(String[] a) {
        int w = 1080, h = 1500;
        float x0 = 120, y0 = 200, x1 = 900, y1 = 1100;

        int[] px = board(w, h, x0, y0, x1, y1, -1);
        int[] box = AutoCorners.box(px, w, h);
        check("box-found", box != null, String.valueOf(box == null ? "null" : "ok"));
        if (box != null) {
            float cw = (x1 - x0) / 8f, ch = (y1 - y0) / 9f;
            float tolX = cw * 0.55f, tolY = ch * 0.55f;
            check("box-left", Math.abs(box[0] - (x0 - cw * 0.40f)) <= tolX, "x0=" + box[0]);
            check("box-right", Math.abs(box[2] - (x1 + cw * 0.40f)) <= tolX, "x1=" + box[2]);
            check("box-top", Math.abs(box[1] - (y0 - ch * 0.40f)) <= tolY, "y0=" + box[1]);
            check("box-bottom", Math.abs(box[3] - (y1 + ch * 0.40f)) <= tolY, "y1=" + box[3]);
        }

        float[] c = new float[8];
        check("corners-ok", AutoCorners.corners(box, c), "written");
        if (box != null) {
            float cw = (x1 - x0) / 8f, ch = (y1 - y0) / 9f;
            check("corner-tl", Math.abs(c[0] - (box[0] - cw * 0.5f)) < cw * 0.30f, "x=" + c[0] + " want≈" + Math.round(box[0] - cw * 0.5f));
            check("corner-br", Math.abs(c[5] - (box[3] + ch * 0.5f)) < ch * 0.30f, "y=" + c[5] + " want≈" + Math.round(box[3] + ch * 0.5f));
            check("corner-order", c[0] < c[2] && c[1] == c[3] && c[5] > c[1], "TL/TR/BR/BL");
        }

        Lattice l = new Lattice();
        boolean applied = AutoCorners.apply(l, px, w, h);
        check("apply", applied, "lattice");
        float[] pt = new float[2];
        l.point(0, 0, pt);
        check("apply-topleft-near-pieces",
                Math.abs(pt[0] - x0) < (x1 - x0) / 8f * 1.2f, "=" + Math.round(pt[0]));
        l.point(9, 8, pt);
        check("apply-bottomright-near-pieces",
                Math.abs(pt[1] - y1) < (y1 - y0) / 9f * 1.2f, "=" + Math.round(pt[1]));

        // 边界：空图 / 太小
        int[] blank = new int[w * h];
        for (int i = 0; i < blank.length; i++) blank[i] = 0xFFF2E2C0;
        check("blank-null", AutoCorners.box(blank, w, h) == null, "no ink");
        check("null-safe", AutoCorners.box(null, w, h) == null, "null");
        check("short-array", AutoCorners.box(new int[10], w, h) == null, "short");


        // 第 703 轮：质心法——角上的棋子中心就是棋盘角，不再"外扩半格"
        float[] cs = AutoCorners.centers(px, w, h);
        check("centers-found", cs != null, cs == null ? "null" : ("n=" + (int) cs[0]));
        if (cs != null) {
            check("centers-count", (int) cs[0] >= 30, "n=" + (int) cs[0]);
            float[] cc = new float[8];
            check("corners-from-centers", AutoCorners.cornersFromCenters(cs, cc), "ok");
            check("centers-topleft", Math.abs(cc[0] - x0) < 6 && Math.abs(cc[1] - y0) < 6,
                    "=" + Math.round(cc[0]) + "," + Math.round(cc[1]));
            check("centers-bottomright", Math.abs(cc[4] - x1) < 6 && Math.abs(cc[5] - y1) < 6,
                    "=" + Math.round(cc[4]) + "," + Math.round(cc[5]));
        }
        check("centers-null-safe", AutoCorners.centers(null, w, h) == null, "null");
        System.out.println(fail == 0 ? "AUTOCORNERS_PASS " + pass : "AUTOCORNERS_FAIL " + fail);
        if (fail != 0) System.exit(1);
    }
}
