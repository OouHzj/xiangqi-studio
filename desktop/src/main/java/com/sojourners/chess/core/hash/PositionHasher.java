package com.sojourners.chess.core.hash;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

/**
 * 局面 -&gt; Zobrist key，等价于已删除的旧 ZobristUtils.getZobristFromBoard；
 * 回归依据是 golden.tsv 的 zobrist 两列。
 *
 * <p>索引公式与旧实现同为 {@code col + 9*row}，故零换算（spec §6/§8）。
 *
 * <p>每次从头重算 90 格，与旧实现同复杂度。增量更新属性能优化，不在阶段 1 范围内。
 */
public final class PositionHasher {

    private PositionHasher() {
    }

    public static long key(Position p) {
        return key(p, false);
    }

    /**
     * 逐行对应 ZobristUtils:17-34。
     *
     * <p>刻意不加"未知字符跳过"的防御：旧实现对非空且非棋子的字符（例如畸形 FEN 里的
     * '-'）会在自动拆箱处抛 NPE。那是可观测行为，本轮保持原样；要改成宽容处理属于
     * 行为变更，得先过 BC 台账。
     */
    public static long key(Position p, boolean mirrored) {
        char[] cells = p.cellsClone();
        long zobrist = 0;
        for (Square s : Square.allRowMajor()) {
            char letter = cells[s.index()];
            if (letter != Position.EMPTY_SQUARE) {
                int chess = ZobristTables.pieces.get(letter);
                int index = (mirrored ? (8 - s.col()) : s.col()) + s.row() * 9;
                int square = ZobristTables.c90[index];
                zobrist ^= ZobristTables.zobristTable[chess * 256 + square];
            }
        }
        if (p.sideToMove() == Side.RED) {
            zobrist ^= ZobristTables.zobristPlayer;
        }
        return zobrist;
    }
}
