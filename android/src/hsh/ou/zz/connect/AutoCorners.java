package hsh.ou.zz.connect;

/**
 * 从一帧画面里自动找棋盘四角（第 702 轮）。
 *
 * <p>做法很朴素但够稳：棋子是画面里最"重"的东西——要么深色（黑子），要么高饱和红（红子）。
 * 把这类像素的包围盒取出来，再按"最外圈棋子只到格心"这一事实，向外扩半格，
 * 就得到棋盘的四个角。相比让人用拖四个小圆圈，这个不会拖歪。
 *
 * <p>纯函数、不依赖 Android，宿主机 {@code AutoCornersTest} 直接回归。
 */
public final class AutoCorners {
    private AutoCorners() { }

    /** 判定"像棋子"的像素：够黑或够红。 */
    static boolean ink(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        int lum = (r * 299 + g * 587 + b * 114) / 1000;
        int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
        int sat = mx == 0 ? 0 : (mx - mn) * 100 / mx;
        if (lum <= 90) return true;                 // 深色棋子 / 黑字
        return r >= 110 && r - Math.max(g, b) >= 45 && sat >= 45;   // 红棋子
    }

    /**
     * @return {minX, minY, maxX, maxY}；找不到墨迹返回 null
     */
    public static int[] box(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        int minX = w, minY = h, maxX = -1, maxY = -1;
        // 每 2 像素取一个样本，够快也不影响包围盒精度
        for (int y = 0; y < h; y += 2) {
            int row = y * w;
            for (int x = 0; x < w; x += 2) {
                if (!ink(argb[row + x])) continue;
                if (x < minX) minX = x;
                if (y < minY) minY = y;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
            }
        }
        if (maxX < 0 || maxY < 0 || maxX - minX < w / 8 || maxY - minY < h / 8) return null;
        return new int[]{minX, minY, maxX, maxY};
    }

    /**
     * 棋子中心（第 703 轮）。象棋棋子就摆在格点上，所以**角上的棋子中心就是棋盘角**，
     * 不需要"包围盒再外扩半格"这种拍脑袋换算。
     *
     * <p>做法：把"像棋子"的像素连通域标出来，取面积在合理区间、形状接近圆形的块，
     * 返回它们的质心。返回 {n, x1,y1, x2,y2, …}，n 最多 32。
     */
    public static float[] centers(int[] argb, int w, int h) {
        return centers(argb, w, h, null);
    }

    /**
     * 只在给定区域里找棋子（第 705 轮）。
     *
     * <p>整屏图上，状态栏、工具条、分析面板里全是小图标，全部当棋子会把包围盒撑成整屏
     * （实测 `左上=69,51 右下=1009,2371`）。先用木色框圈出棋盘，再在框内找质心。
     *
     * @param region {x0,y0,x1,y1}，null 表示整幅
     */
    public static float[] centers(int[] argb, int w, int h, int[] region) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        int rx0 = 0, ry0 = 0, rx1 = w, ry1 = h;
        if (region != null) {
            rx0 = Math.max(0, region[0]);
            ry0 = Math.max(0, region[1]);
            rx1 = Math.min(w, region[2]);
            ry1 = Math.min(h, region[3]);
        }
        final int step = 2;
        int gw = w / step, gh = h / step;
        if (gw < 8 || gh < 8) return null;
        int gx0 = rx0 / step, gy0 = ry0 / step, gx1 = rx1 / step, gy1 = ry1 / step;
        if (gx1 <= gx0 || gy1 <= gy0) return null;
        boolean[] on = new boolean[gw * gh];
        for (int gy = gy0; gy < gy1; gy++) {
            int sy = gy * step;
            for (int gx = gx0; gx < gx1; gx++) {
                on[gy * gw + gx] = argb[sy * w + gx * step] != 0 && ink(argb[sy * w + gx * step]);
            }
        }
        int minCells = Math.max(10, (gw * gh) / 6000);     // 太小的当噪声（抗锯齿碎片）
        int maxCells = Math.max(minCells + 1, (gw * gh) / 120);
        int[] stack = new int[gw * gh];
        float[] out = new float[2 + 128 * 2];
        int n = 0;
        for (int i = 0; i < on.length; i++) {
            if (!on[i]) continue;
            int sp = 0;
            stack[sp++] = i;
            on[i] = false;
            int cnt = 0, sumX = 0, sumY = 0;
            int minX = gw, maxX = -1, minY = gh, maxY = -1;
            while (sp > 0) {
                int cur = stack[--sp];
                int cy = cur / gw, cx = cur % gw;
                cnt++;
                sumX += cx;
                sumY += cy;
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = cx + dx, ny = cy + dy;
                        if (nx < 0 || ny < 0 || nx >= gw || ny >= gh) continue;
                        int ni = ny * gw + nx;
                        if (on[ni]) { on[ni] = false; stack[sp++] = ni; }
                    }
                }
            }
            if (cnt < minCells || cnt > maxCells) continue;
            int bw = maxX - minX + 1, bh = maxY - minY + 1;
            if (bw < 3 || bh < 3) continue;
            if (bw > bh * 2 || bh > bw * 2) continue;          // 圆块，不是长条
            if (n >= 128) continue;
            out[2 + n * 2] = (sumX / (float) cnt) * step;
            out[3 + n * 2] = (sumY / (float) cnt) * step;
            n++;
        }
        out[0] = n;
        return n >= 4 ? out : null;
    }

    /** 用棋子质心的极值当四角：角上的子正好在棋盘角上。 */
    /**
     * 质心是否覆盖了棋盘的上下两端（第 718 轮）。
     *
     * <p>只认到半盘时，质心极值会给出"半个棋盘"的四角（实测 `左上=70,539`），
     * 用它校准等于把整盘往下压。判据：最上一行、最下一行各自至少 3 个子。
     */
    static boolean rowsCovered(float[] cs) {
        if (cs == null || cs.length < 2) return false;
        int n = (int) cs[0];
        if (n < 10) return false;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float y = cs[3 + i * 2];
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
        }
        float band = Math.max(12f, (maxY - minY) * 0.12f);
        int top = 0, bottom = 0;
        for (int i = 0; i < n; i++) {
            float y = cs[3 + i * 2];
            if (y - minY <= band) top++;
            if (maxY - y <= band) bottom++;
        }
        if (top < 3 || bottom < 3) return false;
        // 只认到半盘时，质心极值的高/宽会明显偏离 10/9（实测 0.71），几何上直接否掉
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float x = cs[2 + i * 2];
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
        }
        float bw = maxX - minX, bh = maxY - minY;
        if (bw <= 1f || bh <= 1f) return false;
        float ratio = bh / bw;
        return ratio > 0.85f && ratio < 1.35f;
    }
    public static boolean cornersFromCenters(float[] cs, float[] out) {
        if (cs == null || out == null || out.length < 8 || cs[0] < 4) return false;
        int n = (int) cs[0];
        float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float x = cs[2 + i * 2], y = cs[3 + i * 2];
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
        }
        if (maxX - minX < 8 || maxY - minY < 8) return false;
        out[0] = minX; out[1] = minY;
        out[2] = maxX; out[3] = minY;
        out[4] = maxX; out[5] = maxY;
        out[6] = minX; out[7] = maxY;
        return true;
    }

    /** 木色（棋盘底）：暖、亮、蓝分量低。 */
    static boolean wood(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return r >= 150 && g >= 105 && b <= 150 && r - b >= 35 && r - g <= 80;
    }

    /**
     * 找木色棋盘的外框（第 702 轮）。比"墨迹包围盒"稳：
     * 整屏截图里有状态栏、工具条、悬浮条，墨迹会铺满全屏；木色只有棋盘那一块。
     *
     * <p>做法：先按列/行统计木色像素数，再取"达到峰值 30% 以上"的那一段。
     */
    public static int[] boxWood(int[] argb, int w, int h) {
        if (argb == null || w <= 0 || h <= 0 || argb.length < w * h) return null;
        int step = 3;
        int[] col = new int[w];
        int[] row = new int[h];
        for (int y = 0; y < h; y += step) {
            int base = y * w;
            for (int x = 0; x < w; x += step) {
                if (wood(argb[base + x])) { col[x]++; row[y]++; }
            }
        }
        int maxC = 0, maxR = 0;
        for (int i = 0; i < w; i++) maxC = Math.max(maxC, col[i]);
        for (int i = 0; i < h; i++) maxR = Math.max(maxR, row[i]);
        if (maxC < 8 || maxR < 8) return null;
        int lo = (int) (maxC * 0.30), loR = (int) (maxR * 0.30);
        int x0 = -1, x1 = -1, y0 = -1, y1 = -1;
        for (int i = 0; i < w; i++) if (col[i] >= lo) { if (x0 < 0) x0 = i; x1 = i; }
        for (int i = 0; i < h; i++) if (row[i] >= loR) { if (y0 < 0) y0 = i; y1 = i; }
        if (x0 < 0 || y0 < 0 || x1 - x0 < w / 8 || y1 - y0 < h / 8) return null;
        return new int[]{x0, y0, x1, y1};
    }

    /**
     * 把墨迹包围盒扩成棋盘四角（顺序：左上、右上、右下、左下）。
     *
     * @param box {@link #box(int[], int, int)} 的结果
     * @param out 长度 8 的数组，写 x0,y0,x1,y1,x2,y2,x3,y3
     * @return 成功与否
     */
    public static boolean corners(int[] box, float[] out) {
        if (box == null || out == null || out.length < 8) return false;
        float x0 = box[0], y0 = box[1], x1 = box[2], y1 = box[3];
        float cellX = (x1 - x0) / 8f;
        float cellY = (y1 - y0) / 9f;
        // 最外圈棋子落在格心，向外扩半格才是棋盘边线
        x0 -= cellX * 0.5f;
        x1 += cellX * 0.5f;
        y0 -= cellY * 0.5f;
        y1 += cellY * 0.5f;
        out[0] = x0; out[1] = y0;
        out[2] = x1; out[3] = y0;
        out[4] = x1; out[5] = y1;
        out[6] = x0; out[7] = y1;
        return true;
    }

    /** 直接写进 {@link Lattice}。 */
    public static boolean apply(Lattice l, int[] argb, int w, int h) {
        if (l == null) return false;
        float[] c = new float[8];
        // 先在木色棋盘框内找棋子质心（整屏图里别把工具条图标当棋子），再退回外扩
        int[] bb0 = boxWood(argb, w, h);
        if (cornersFromCenters(centers(argb, w, h, bb0), c)) {
            for (int i = 0; i < 4; i++) { l.cx[i] = c[i * 2]; l.cy[i] = c[i * 2 + 1]; }
            return true;
        }
        int[] b = bb0 != null ? bb0 : box(argb, w, h);
        if (!corners(b, c)) return false;
        for (int i = 0; i < 4; i++) {
            l.cx[i] = c[i * 2];
            l.cy[i] = c[i * 2 + 1];
        }
        return true;
    }

    /**
     * 四角有四种"起点"，选对起点才不至于把盘面转 90/180 度（第 707 轮）。
     *
     * <p>评分很直接：按这套四角把 90 个格点算出来，数一数有多少个点正好落在棋子上（有墨迹）。
     * 起点正确时这个数接近棋子数，起点错时明显偏小。
     *
     * @param c 四角（TL,TR,BR,BL 顺序）
     * @return 最佳顺序的四角（写回 out），并返回得分
     */
    public static int bestOrder(int[] argb, int w, int h, float[] c, float[] out) {
        if (c == null || out == null || c.length < 8) return -1;
        int best = -1, bestScore = -1;
        for (int k = 0; k < 4; k++) {
            float[] t = new float[8];
            for (int i = 0; i < 4; i++) {
                int src = (i + k) & 3;
                t[i * 2] = c[src * 2];
                t[i * 2 + 1] = c[src * 2 + 1];
            }
            int score = hitScore(argb, w, h, t);
            if (score > bestScore) { bestScore = score; best = k; System.arraycopy(t, 0, out, 0, 8); }
        }
        return bestScore;
    }

    /**
     * 用"格点压在棋子上的个数"决定木色框该内缩多少（第 729 轮）。
     *
     * <p>木色框是棋盘外沿，四角应该落在"角上棋子中心"，两者差多少取决于描边留白，
     * 拍一个 1/16 只能碰运气。这里在 0~35% 格距内网格搜索，取 hitScore 最高的一组。
     *
     * @return 最佳得分；四角写进 out
     */
    public static int fitInset(int[] argb, int w, int h, int[] bb, float[] out) {
        if (argb == null || bb == null || out == null) return -1;
        float bw = bb[2] - bb[0], bh = bb[3] - bb[1];
        if (bw < 100 || bh < 100) return -1;
        float cellW = bw / 8f, cellH = bh / 9f;
        int best = -1, bestScore = -1;
        float[] c = new float[8];
        for (int i = 0; i <= 7; i++) {
            float fx = i * 0.05f * cellW;
            for (int j = 0; j <= 7; j++) {
                float fy = j * 0.05f * cellH;
                c[0] = bb[0] + fx; c[1] = bb[1] + fy;
                c[2] = bb[2] - fx; c[3] = bb[1] + fy;
                c[4] = bb[2] - fx; c[5] = bb[3] - fy;
                c[6] = bb[0] + fx; c[7] = bb[3] - fy;
                int sc = hitScore(argb, w, h, c);
                if (sc > bestScore) {
                    bestScore = sc;
                    best = i * 8 + j;
                    System.arraycopy(c, 0, out, 0, 8);
                }
            }
        }
        return bestScore;
    }

    /** 90 个格点里有多少个压在墨迹上。 */
    static int hitScore(int[] argb, int w, int h, float[] c) {
        if (argb == null) return -1;
        int hit = 0;
        for (int rank = 0; rank < 10; rank++) {
            for (int file = 0; file < 9; file++) {
                float u = file / 8f, v = rank / 9f;
                float tx = c[0] + (c[2] - c[0]) * u;
                float ty = c[1] + (c[3] - c[1]) * u;
                float bx = c[6] + (c[4] - c[6]) * u;
                float by = c[7] + (c[5] - c[7]) * u;
                int x = Math.round(tx + (bx - tx) * v);
                int y = Math.round(ty + (by - ty) * v);
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                if (ink(argb[y * w + x])) hit++;
            }
        }
        return hit;
    }
}