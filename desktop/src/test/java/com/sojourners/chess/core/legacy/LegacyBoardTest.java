package com.sojourners.chess.core.legacy;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LegacyBoardTest {

    private static char[][] fresh() {
        char[][] b = new char[10][9];
        for (char[] row : b) {
            Arrays.fill(row, ' ');
        }
        return b;
    }

    @Test
    void toCellsProducesLegacyShape() {
        Position p = Position.builder()
                .put(Square.ofRowCol(9, 4), 'K')
                .put(Square.ofRowCol(0, 4), 'k')
                .put(Square.ofRowCol(7, 1), 'N')
                .side(Side.RED).build();
        char[][] cells = LegacyBoard.toCells(p);
        assertEquals(10, cells.length);
        assertEquals(9, cells[0].length);
        assertEquals('K', cells[9][4]);
        assertEquals('k', cells[0][4]);
        assertEquals('N', cells[7][1]);
        assertEquals(' ', cells[5][5]);
    }

    @Test
    void roundTripIsIdentity() {
        Random rnd = new Random(20260918L);
        char[] alphabet = "rnbackpRNBACKP".toCharArray();
        for (int trial = 0; trial < 500; trial++) {
            char[][] b = fresh();
            for (int i = 0; i < 30; i++) {
                b[rnd.nextInt(10)][rnd.nextInt(9)] = alphabet[rnd.nextInt(alphabet.length)];
            }
            Position p = LegacyBoard.fromCells(b, Side.RED);
            assertArrayEquals(b, LegacyBoard.toCells(p));
            assertEquals(p, LegacyBoard.fromCells(LegacyBoard.toCells(p), Side.RED));
        }
    }

    @Test
    void booleanOverloadAgreesWithSideOverload() {
        char[][] b = fresh();
        b[9][4] = 'K';
        assertEquals(LegacyBoard.fromCells(b, Side.RED), LegacyBoard.fromCells(b, true));
        assertEquals(LegacyBoard.fromCells(b, Side.BLACK), LegacyBoard.fromCells(b, false));
    }

    @Test
    void fromCellsDoesNotRetainCallerArray() {
        char[][] b = fresh();
        b[9][4] = 'K';
        Position p = LegacyBoard.fromCells(b, Side.RED);
        b[9][4] = ' ';
        assertEquals('K', p.at(Square.ofRowCol(9, 4)));
    }

    /** 90x90 全量对照：锁住 ICCS rank = 9 - row 这一约定。 */
    @Test
    void stepForEngineMatchesLegacyOverAllPairs() {
        for (int r1 = 0; r1 < 10; r1++) {
            for (int c1 = 0; c1 < 9; c1++) {
                for (int r2 = 0; r2 < 10; r2++) {
                    for (int c2 = 0; c2 < 9; c2++) {
                        if (r1 == r2 && c1 == c2) {
                            continue;
                        }
                        Square from = Square.ofRowCol(r1, c1);
                        Square to = Square.ofRowCol(r2, c2);
                        assertEquals(ChessBoard.stepForEngine(c1, r1, c2, r2),
                                LegacyBoard.stepForEngine(from, to),
                                "mismatch " + from.iccs() + to.iccs());
                    }
                }
            }
        }
    }

    /**
     * 旧规则方法（canGo/isJiang/isSha/jieJiang/validateChessBoard）与 ZobristUtils
     * 已随阶段 1 删除，因此本类不再拿旧实现做 oracle：
     * 转换正确性由 roundTripIsIdentity + stepForEngineMatchesLegacyOverAllPairs
     * 保证，行为等价由 GoldenSnapshotTest 保证。
     */
}
