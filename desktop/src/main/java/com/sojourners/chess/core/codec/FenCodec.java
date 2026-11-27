package com.sojourners.chess.core.codec;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;

import java.util.Arrays;

/**
 * FEN 读写，与旧实现对齐到逐字符：读入的形状是 {@code XiangqiUtils.fenToBoard}，
 * 写出的形状是 {@code ChessBoard.fenCode}。
 */
public final class FenCodec {

    public static final String INITIAL_FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    private FenCodec() {
    }

    /**
     * 旧 XiangqiUtils.isReverse:692 的逐字端口。
     *
     * <p>这不是"解析"而是"猜"：靠 K 与 k 在字符串里出现的先后决定整盘是否上下转置，
     * 缺子时判据退化，同一个 FEN 可能被解析成转置局面。本轮刻意保持原样
     * （改了会让既有棋谱与 FEN 输入的解释发生变化），不要当 bug 顺手修。
     *
     * <p>与旧实现同样接收整条 fenCode（含边手字段）：两边都用 indexOf，
     * 而边手里没有 K/k，故传入整串与只传盘面部分结果一致。
     */
    public static boolean isReverse(String fenCode) {
        int rIndex = fenCode.indexOf('K');
        int bIndex = fenCode.indexOf('k');
        if (rIndex == -1 && bIndex == -1) {
            return false;
        } else if (rIndex == -1 || bIndex == -1) {
            int xIndex = 0;
            for (int i = 0; i < 5; i++) {
                xIndex = fenCode.indexOf('/', xIndex + 1);
            }
            return rIndex == -1 ? bIndex > xIndex : rIndex < xIndex;
        } else {
            return rIndex < bIndex;
        }
    }

    public static Position parse(String fen) {
        String trimmed = fen.trim();
        String[] tokens = trimmed.split("\\s+");
        String[] rows = tokens[0].split("/");
        if (rows.length != 10) {
            throw new IllegalArgumentException("FEN must have 10 rows, got " + rows.length + ": " + fen);
        }
        if (isReverse(trimmed)) {
            String[] flipped = new String[10];
            for (int i = 0; i < 10; i++) {
                flipped[i] = new StringBuilder(rows[9 - i]).reverse().toString();
            }
            rows = flipped;
        }
        char[] cells = new char[90];
        Arrays.fill(cells, Position.EMPTY_SQUARE);
        for (int row = 0; row < 10; row++) {
            int col = 0;
            for (char c : rows[row].toCharArray()) {
                if (c >= '1' && c <= '9') {
                    col += c - '0';
                } else {
                    if (col > 8) {
                        throw new IllegalArgumentException("FEN row overfull: " + rows[row]);
                    }
                    cells[row * 9 + col] = c;
                    col++;
                }
            }
        }
        // 旧 fenToBoard 不记录边手（由调用方用 boolean redGo 平行传递）；Position 必须自带，
        // 故无边手字段时按红方走子处理。边手只按空白分出的第二个 token 取，
        // 不能用 endsWith("b") —— 那会把以黑象 'b' 结尾的无空格 FEN 误判成黑方。
        boolean redGo = tokens.length < 2 || tokens[1].charAt(0) != 'b';
        return Position.ofCells(cells, redGo ? Side.RED : Side.BLACK);
    }

    /** 与 ChessBoard.fenCode(board, redGo) 输出逐字符相同。 */
    public static String write(Position p) {
        return writeRowsOnly(p) + (p.sideToMove() == Side.RED ? " w - - 0 1" : " b - - 0 1");
    }

    public static String writeRowsOnly(Position p) {
        char[] cells = p.cellsClone();
        StringBuilder sb = new StringBuilder(64);
        for (int row = 0; row < 10; row++) {
            int count = 0;
            for (int col = 0; col < 9; col++) {
                char g = cells[row * 9 + col];
                if (g != Position.EMPTY_SQUARE) {
                    if (count != 0) {
                        sb.append(count);
                        count = 0;
                    }
                    sb.append(g);
                } else {
                    count++;
                }
            }
            if (count != 0) {
                sb.append(count);
            }
            if (row != 9) {
                sb.append('/');
            }
        }
        return sb.toString();
    }
}
