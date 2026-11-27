package hsh.ou.zz.connect;

/** 目标棋盘的几何：四个角点 + 棋子直径比例，用单应变换铺出 9x10 的交叉点。
 *  平面棋盘的 3D 斜视（JJ 象棋那种近大远小）是射影变换，双线性插值会把中间的行列铺偏，
 *  所以这里用四角到单位方格的单应矩阵：直线仍是直线，透视也能对准。
 *  四角正好是矩形/平行四边形时，单应退化成仿射，与原来的双线性结果完全一致。
 *  刻意不依赖 Android，宿主机可以直接跑同一份代码做回归。 */
public final class Lattice {
    /** 0=左上 1=右上 2=右下 3=左下 */
    public final float[] cx = new float[4];
    public final float[] cy = new float[4];
    public float pieceSize = 0.9f;
    /** true = 单应（透视校正）；false = 旧的双线性铺点，仅供回归对比。 */
    public boolean perspective = true;

    public Lattice() {
        cx[0] = 60; cy[0] = 200;
        cx[1] = 660; cy[1] = 200;
        cx[2] = 660; cy[2] = 1200;
        cx[3] = 60; cy[3] = 1200;
    }

    public Lattice copy() {
        Lattice l = new Lattice();
        System.arraycopy(cx, 0, l.cx, 0, 4);
        System.arraycopy(cy, 0, l.cy, 0, 4);
        l.pieceSize = pieceSize;
        return l;
    }

    Lattice oriented(boolean flipped) {
        if (!flipped) return this;
        Lattice oriented = copy();
        oriented.perspective = perspective;
        for (int i = 0; i < 4; i++) {
            oriented.cx[i] = cx[(i + 2) % 4];
            oriented.cy[i] = cy[(i + 2) % 4];
        }
        return oriented;
    }

    // ---- 单位方格 (u,v) -> 屏幕的单应矩阵 ----
    private double ha, hb, hc, hd, he, hf, hg, hh;
    private boolean affine;
    private boolean coefOk;
    private final float[] coefKey = new float[8];
    private final float[] pa = new float[2];
    private final float[] pb = new float[2];

    private void ensureCoef() {
        if (coefOk
                && coefKey[0] == cx[0] && coefKey[1] == cy[0]
                && coefKey[2] == cx[1] && coefKey[3] == cy[1]
                && coefKey[4] == cx[2] && coefKey[5] == cy[2]
                && coefKey[6] == cx[3] && coefKey[7] == cy[3]) {
            return;
        }
        double x0 = cx[0], y0 = cy[0], x1 = cx[1], y1 = cy[1];
        double x2 = cx[2], y2 = cy[2], x3 = cx[3], y3 = cy[3];
        // 单位方格四角 (0,0)(1,0)(1,1)(0,1) 依次对应 左上/右上/右下/左下。
        double sx = x0 - x1 + x2 - x3;
        double sy = y0 - y1 + y2 - y3;
        affine = Math.abs(sx) < 1e-4 && Math.abs(sy) < 1e-4;
        if (!affine) {
            double dx1 = x1 - x2, dx2 = x3 - x2, dx3 = x0 - x1 + x2 - x3;
            double dy1 = y1 - y2, dy2 = y3 - y2, dy3 = y0 - y1 + y2 - y3;
            double den = dx1 * dy2 - dx2 * dy1;
            if (Math.abs(den) < 1e-9) {
                affine = true;
            } else {
                hg = (dx3 * dy2 - dx2 * dy3) / den;
                hh = (dx1 * dy3 - dx3 * dy1) / den;
                ha = x1 - x0 + hg * x1;
                hb = x3 - x0 + hh * x3;
                hc = x0;
                hd = y1 - y0 + hg * y1;
                he = y3 - y0 + hh * y3;
                hf = y0;
            }
        }
        if (affine) {
            hg = 0;
            hh = 0;
            ha = x1 - x0;
            hb = x3 - x0;
            hc = x0;
            hd = y1 - y0;
            he = y3 - y0;
            hf = y0;
        }
        coefKey[0] = cx[0]; coefKey[1] = cy[0];
        coefKey[2] = cx[1]; coefKey[3] = cy[1];
        coefKey[4] = cx[2]; coefKey[5] = cy[2];
        coefKey[6] = cx[3]; coefKey[7] = cy[3];
        coefOk = true;
    }

    /** 棋盘坐标（u=列/8，v=行/9，可超出 0..1 做外插）-> 屏幕像素。 */
    public void pointUV(float u, float v, float[] out) {
        if (!perspective) {
            float tx = cx[0] + (cx[1] - cx[0]) * u;
            float ty = cy[0] + (cy[1] - cy[0]) * u;
            float bx = cx[3] + (cx[2] - cx[3]) * u;
            float by = cy[3] + (cy[2] - cy[3]) * u;
            out[0] = tx + (bx - tx) * v;
            out[1] = ty + (by - ty) * v;
            return;
        }
        ensureCoef();
        double w = hg * u + hh * v + 1;
        if (Math.abs(w) < 1e-6) w = w < 0 ? -1e-6 : 1e-6;
        out[0] = (float) ((ha * u + hb * v + hc) / w);
        out[1] = (float) ((hd * u + he * v + hf) / w);
    }

    /** 第 rank 行第 file 列的交叉点，写进 out[0]=x、out[1]=y（rank0 = 顶行）。 */
    public void point(int rank, int file, float[] out) {
        pointUV(file / 8f, rank / 9f, out);
    }

    /** 屏幕像素 -> 棋盘坐标 (u,v)，用于把点击/手势位置换算成格点。 */
    public void inverse(float x, float y, float[] outUV) {
        ensureCoef();
        double det = ha * (he - hf * hh) - hb * (hd - hf * hg) + hc * (hd * hh - he * hg);
        if (Math.abs(det) < 1e-9) {
            outUV[0] = 0;
            outUV[1] = 0;
            return;
        }
        double i00 = he - hf * hh, i01 = hc * hh - hb, i02 = hb * hf - hc * he;
        double i10 = hf * hg - hd, i11 = ha - hc * hg, i12 = hc * hd - ha * hf;
        double i20 = hd * hh - he * hg, i21 = hb * hg - ha * hh, i22 = ha * he - hb * hd;
        double w = i20 * x + i21 * y + i22;
        if (Math.abs(w) < 1e-9) w = w < 0 ? -1e-9 : 1e-9;
        outUV[0] = (float) ((i00 * x + i01 * y + i02) / w);
        outUV[1] = (float) ((i10 * x + i11 * y + i12) / w);
    }

    /** 相邻点的平均间距，用来定裁片边长（透视下逐格变化）。 */
    public float cell(int rank, int file) {
        point(rank, file, pa);
        point(Math.min(9, rank + 1), file, pb);
        float dh = pb[1] - pa[1];
        point(rank, Math.min(8, file + 1), pb);
        float dw = pb[0] - pa[0];
        return (float) Math.sqrt((dh * dh + dw * dw) / 2f);
    }

    /** 格点阵围成的矩形写进 out：{左, 上, 右, 下}。裁片必须夹在里面，
     *  否则顶/底行的棋子会把棋盘外的黑背景当成笔画。 */
    public void bounds(float[] out) {
        out[0] = Math.min(Math.min(cx[0], cx[1]), Math.min(cx[2], cx[3]));
        out[1] = Math.min(Math.min(cy[0], cy[1]), Math.min(cy[2], cy[3]));
        out[2] = Math.max(Math.max(cx[0], cx[1]), Math.max(cx[2], cx[3]));
        out[3] = Math.max(Math.max(cy[0], cy[1]), Math.max(cy[2], cy[3]));
    }

    /** 四角是否明显不是平行四边形（即目标棋盘有透视）。 */
    public boolean isPerspective() {
        ensureCoef();
        return perspective && !affine;
    }

    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            sb.append((int) cx[i]).append(',').append((int) cy[i]).append(',');
        }
        sb.append((int) (pieceSize * 100));
        return sb.toString();
    }

    public static Lattice decode(String s) {
        Lattice l = new Lattice();
        if (s == null || s.length() == 0) return l;
        String[] p = s.split(",");
        if (p.length < 9) return l;
        try {
            for (int i = 0; i < 4; i++) {
                l.cx[i] = Float.parseFloat(p[i * 2]);
                l.cy[i] = Float.parseFloat(p[i * 2 + 1]);
            }
            l.pieceSize = Float.parseFloat(p[8]) / 100f;
        } catch (NumberFormatException e) {
            return new Lattice();
        }
        return l;
    }
}
