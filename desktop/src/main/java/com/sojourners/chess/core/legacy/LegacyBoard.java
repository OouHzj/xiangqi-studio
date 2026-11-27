package com.sojourners.chess.core.legacy;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

import java.util.Arrays;

/**
 * core 与旧 char[10][9] 世界之间唯一的接缝。
 *
 * <p>阶段 1 结束时它仍然存在：渲染器、开局库、棋谱解析都还在用裸数组，
 * 阶段 4 才随 static 下沉一并收掉。这里不做 isReverse 处理，那是 FenCodec 的职责。
 */
public final class LegacyBoard {

    private LegacyBoard() {
    }

    public static char[][] toCells(Position p) {
        char[] flat = p.cellsClone();
        char[][] out = new char[10][9];
        for (int row = 0; row < 10; row++) {
            out[row] = Arrays.copyOfRange(flat, row * 9, row * 9 + 9);
        }
        return out;
    }

    public static Position fromCells(char[][] cells, Side side) {
        char[] flat = new char[90];
        Arrays.fill(flat, Position.EMPTY_SQUARE);
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 9; col++) {
                flat[row * 9 + col] = cells[row][col];
            }
        }
        return Position.ofCells(flat, side);
    }

    public static Position fromCells(char[][] cells, boolean redGo) {
        return fromCells(cells, redGo ? Side.RED : Side.BLACK);
    }

    /** 与 ChessBoard.stepForEngine 逐字符一致：字母 = col，数字 = 9 - row。 */
    public static String stepForEngine(Square from, Square to) {
        return from.iccs() + to.iccs();
    }
}
