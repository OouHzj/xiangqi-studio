package hsh.ou.zz;

/**
 * 棋盘命中判定：屏幕坐标 → 交叉点下标（0..89，行 0 在上）。
 *
 * <p>从 {@link GameView#nearestPoint} 抽出来，因为这段数学最容易写错又最不容易在真机上发现：
 * 翻转棋盘只差一个 `8 - f` / `9 - r`，错了就是"点左边的子走右边"。
 * 抽成纯函数后可以断言：**翻转后的下标必须等于 89 - 未翻转下标**。
 */
public final class BoardHit {

    private BoardHit() {
    }

    /**
     * @param cellW/cellH 相邻交叉点的像素间距
     * @param flipped     是否翻转棋盘（黑方在下）
     * @return 0..89；点到棋盘外返回 -1
     */
    public static int index(float x, float y, float originX, float originY,
                            float cellW, float cellH, boolean flipped) {
        if (cellW <= 0f || cellH <= 0f) return -1;
        int bf = Math.round((x - originX) / cellW);
        int br = Math.round((y - originY) / cellH);
        if (bf < 0 || bf > 8 || br < 0 || br > 9) return -1;
        return flipped ? (9 - br) * 9 + (8 - bf) : br * 9 + bf;
    }

    /** 下标 → 屏幕坐标（画子、画圈都用它，保证与命中判定同一套换算）。 */
    public static float xOf(int index, float originX, float cellW, boolean flipped) {
        int f = index % 9;
        return originX + (flipped ? 8 - f : f) * cellW;
    }

    public static float yOf(int index, float originY, float cellH, boolean flipped) {
        int r = index / 9;
        return originY + (flipped ? 9 - r : r) * cellH;
    }
}
