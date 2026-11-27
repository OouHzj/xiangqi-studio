package com.sojourners.chess.core.model;

/**
 * 棋盘上一格。x = file 0..8（ICCS 'a'..'i'），y = ICCS rank 0..9（0 = 红方底线）。
 *
 * <p>内部沿用旧数组的 row/col 存储（row 0 = 黑方底线、row 9 = 红方底线），因此
 * row = 9 - y。这个翻转是全工程唯一的 legacy/ICCS 分歧点，只允许出现在下面
 * ofRowCol() 与 row() 两个互逆方法里。
 */
public record Square(int x, int y) {

    public Square {
        if (x < 0 || x > 8) {
            throw new IllegalArgumentException("file out of range: " + x);
        }
        if (y < 0 || y > 9) {
            throw new IllegalArgumentException("rank out of range: " + y);
        }
    }

    /** 由旧的 board[row][col] 下标构造。 */
    public static Square ofRowCol(int row, int col) {
        return new Square(col, 9 - row);
    }

    public static Square ofIccs(String iccs) {
        if (iccs == null || iccs.length() != 2) {
            throw new IllegalArgumentException("bad iccs: " + iccs);
        }
        return new Square(iccs.charAt(0) - 'a', iccs.charAt(1) - '0');
    }

    /** 旧数组第一维。 */
    public int row() {
        return 9 - y;
    }

    /** 旧数组第二维。 */
    public int col() {
        return x;
    }

    /** 与 ZobristUtils:24 的 index = col + 9*row 同式，故哈希层零换算。 */
    public int index() {
        return x + 9 * row();
    }

    public String iccs() {
        return "" + (char) ('a' + x) + y;
    }

    /** 左右镜像（开局库与连线模块都要用）。只翻 file。 */
    public Square mirror() {
        return new Square(8 - x, y);
    }

    /** 行主序的全 90 格，顺序与 ChessBoard.getTacticList 的四层循环一致。 */
    public static Square[] allRowMajor() {
        Square[] out = new Square[90];
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 9; col++) {
                out[row * 9 + col] = Square.ofRowCol(row, col);
            }
        }
        return out;
    }
}
