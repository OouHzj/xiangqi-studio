package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 摆盘一律用 ofRowCol(row, col)，避免在测试里再引入一次 rank 翻转。
 *
 * 将帅固定放在红 (9,4) / 黑 (0,3)：都在各自九宫内、且不同列，因此不会因白脸将
 * 让失败信息变得难以解释 —— 形状层本来就不看被将。
 */
class MoveShapeTest {

    private static final int[] RK = {9, 4, 'K'};
    private static final int[] BK = {0, 3, 'k'};

    private static Position pos(int[]... placements) {
        Position.Builder b = Position.builder().side(Side.RED);
        b.put(Square.ofRowCol(RK[0], RK[1]), (char) RK[2]);
        b.put(Square.ofRowCol(BK[0], BK[1]), (char) BK[2]);
        for (int[] a : placements) {
            b.put(Square.ofRowCol(a[0], a[1]), (char) a[2]);
        }
        return b.build();
    }

    private static boolean go(Position p, int r1, int c1, int r2, int c2) {
        return MoveShape.canGo(p, Square.ofRowCol(r1, c1), Square.ofRowCol(r2, c2));
    }

    @Test
    void rejectsEmptySourceAndSameSideTarget() {
        Position p = pos(new int[]{8, 4, 'R'});
        assertFalse(go(p, 8, 3, 8, 4));
        assertFalse(go(p, 9, 4, 8, 4));
        assertFalse(go(p, 8, 4, 9, 4));
    }

    @Test
    void rookNeedsClearOrthogonalPath() {
        Position p = pos(new int[]{9, 0, 'R'}, new int[]{9, 2, 'P'}, new int[]{9, 5, 'r'});
        assertTrue(go(p, 9, 0, 9, 1));
        assertFalse(go(p, 9, 0, 9, 3));
        assertFalse(go(p, 9, 0, 9, 5));
        assertFalse(go(p, 9, 0, 9, 6));
        assertTrue(go(p, 9, 0, 8, 0));
        assertFalse(go(p, 9, 0, 7, 1));

        Position v = pos(new int[]{9, 0, 'R'}, new int[]{5, 0, 'r'});
        assertTrue(go(v, 9, 0, 8, 0));
        assertTrue(go(v, 9, 0, 6, 0));
        assertTrue(go(v, 9, 0, 5, 0));
        assertFalse(go(v, 9, 0, 4, 0));
    }

    @Test
    void knightIsBlockedByItsLeg() {
        Position free = pos(new int[]{7, 1, 'N'});
        assertTrue(go(free, 7, 1, 9, 2));
        assertTrue(go(free, 7, 1, 9, 0));
        assertTrue(go(free, 7, 1, 8, 3));
        assertTrue(go(free, 7, 1, 6, 3));
        assertFalse(go(free, 7, 1, 6, 1));
        assertFalse(go(free, 7, 1, 5, 1));
        assertFalse(go(free, 7, 1, 6, 0));

        Position blockedForward = pos(new int[]{7, 1, 'N'}, new int[]{8, 1, 'P'});
        assertFalse(go(blockedForward, 7, 1, 9, 2));
        assertFalse(go(blockedForward, 7, 1, 9, 0));
        assertTrue(go(blockedForward, 7, 1, 5, 2));

        Position blockedSideways = pos(new int[]{7, 1, 'N'}, new int[]{7, 2, 'P'});
        assertFalse(go(blockedSideways, 7, 1, 8, 3));
        assertFalse(go(blockedSideways, 7, 1, 6, 3));
        assertTrue(go(blockedSideways, 7, 1, 9, 2));
    }

    @Test
    void bishopIsConfinedByRiverAndBlockedAtEye() {
        Position red = pos(new int[]{9, 2, 'B'});
        assertTrue(go(red, 9, 2, 7, 4));
        assertTrue(go(red, 9, 2, 7, 0));
        assertFalse(go(red, 9, 2, 8, 3));

        Position blockedEye = pos(new int[]{9, 2, 'B'}, new int[]{8, 3, 'P'});
        assertFalse(go(blockedEye, 9, 2, 7, 4));
        assertTrue(go(blockedEye, 9, 2, 7, 0));

        Position redAtRiver = pos(new int[]{5, 2, 'B'});
        assertTrue(go(redAtRiver, 5, 2, 7, 0));
        assertTrue(go(redAtRiver, 5, 2, 7, 4));
        assertFalse(go(redAtRiver, 5, 2, 3, 0));
        assertFalse(go(redAtRiver, 5, 2, 3, 4));

        Position black = pos(new int[]{0, 2, 'b'});
        assertTrue(go(black, 0, 2, 2, 4));
        assertFalse(go(black, 0, 2, 1, 1));

        Position blackMid = pos(new int[]{2, 4, 'b'});
        assertTrue(go(blackMid, 2, 4, 4, 6));
        assertTrue(go(blackMid, 2, 4, 4, 2));
        assertTrue(go(blackMid, 2, 4, 0, 6));

        Position blackAtRiver = pos(new int[]{4, 6, 'b'});
        assertTrue(go(blackAtRiver, 4, 6, 2, 4));
        assertTrue(go(blackAtRiver, 4, 6, 2, 8));
        assertFalse(go(blackAtRiver, 4, 6, 6, 4));
        assertFalse(go(blackAtRiver, 4, 6, 6, 8));
    }

    @Test
    void advisorMovesDiagonallyInsidePalaceOnly() {
        Position red = pos(new int[]{9, 3, 'A'});
        assertTrue(go(red, 9, 3, 8, 4));
        assertFalse(go(red, 9, 3, 8, 3));
        assertFalse(go(red, 9, 3, 7, 2));
        assertFalse(go(red, 9, 3, 9, 4));

        Position redCenter = pos(new int[]{8, 4, 'A'});
        assertTrue(go(redCenter, 8, 4, 9, 3));
        assertTrue(go(redCenter, 8, 4, 7, 3));
        assertFalse(go(redCenter, 8, 4, 6, 4));
        assertFalse(go(redCenter, 8, 4, 8, 5));

        Position black = Position.builder()
                .put(Square.ofRowCol(9, 4), 'K')
                .put(Square.ofRowCol(0, 0), 'k')
                .put(Square.ofRowCol(0, 3), 'a')
                .side(Side.RED).build();
        assertTrue(go(black, 0, 3, 1, 4));
        assertFalse(go(black, 0, 3, 2, 2));
        assertFalse(go(black, 0, 3, 0, 4));
    }

    @Test
    void kingIsConfinedToPalaceAndStepsOne() {
        Position p = Position.builder()
                .put(Square.ofRowCol(9, 4), 'K')
                .put(Square.ofRowCol(0, 0), 'k')
                .side(Side.RED).build();
        assertTrue(go(p, 9, 4, 8, 4));
        assertTrue(go(p, 9, 4, 9, 3));
        assertTrue(go(p, 9, 4, 9, 5));
        assertFalse(go(p, 9, 4, 7, 4));
        assertFalse(go(p, 9, 4, 9, 2));
        assertFalse(go(p, 9, 4, 9, 6));
        assertFalse(go(p, 9, 4, 8, 3));
        assertFalse(go(p, 9, 4, 8, 5));

        Position redCorner = Position.builder()
                .put(Square.ofRowCol(9, 3), 'K')
                .put(Square.ofRowCol(0, 0), 'k')
                .side(Side.RED).build();
        assertTrue(go(redCorner, 9, 3, 8, 3));
        assertTrue(go(redCorner, 9, 3, 9, 4));
        assertFalse(go(redCorner, 9, 3, 8, 4));
        assertFalse(go(redCorner, 9, 3, 8, 2));
    }

    /**
     * 横向一律放在 row 8、纵向一律放在 col 8 —— fixture 的两只将分别在 (9,4) 与 (0,3)，
     * 留在 row 9 / col 3~4 上会多出一层看不见的炮架。（本方法第一版就栽在这个坑里：
     * 断言算的是"1 层架"，实际盘上是"2 层架"，而实现是对的。）
     */
    @Test
    void canonNeedsZeroScreenToMoveAndExactlyOneToCapture() {
        Position p = pos(new int[]{8, 0, 'C'}, new int[]{8, 2, 'P'}, new int[]{8, 5, 'r'});
        assertTrue(go(p, 8, 0, 8, 1));
        assertFalse(go(p, 8, 0, 8, 3));
        assertFalse(go(p, 8, 0, 8, 4));
        assertTrue(go(p, 8, 0, 8, 5));
        assertFalse(go(p, 8, 0, 8, 6));
        assertTrue(go(p, 8, 0, 7, 0));

        Position v = pos(new int[]{9, 8, 'C'}, new int[]{7, 8, 'p'}, new int[]{6, 8, 'r'});
        assertTrue(go(v, 9, 8, 8, 8));
        assertFalse(go(v, 9, 8, 7, 8));
        assertTrue(go(v, 9, 8, 6, 8));
        assertFalse(go(v, 9, 8, 5, 8));

        Position twoScreens = pos(new int[]{9, 8, 'C'}, new int[]{8, 8, 'p'},
                new int[]{7, 8, 'p'}, new int[]{6, 8, 'r'});
        assertFalse(go(twoScreens, 9, 8, 8, 8));
        assertTrue(go(twoScreens, 9, 8, 7, 8));
        assertFalse(go(twoScreens, 9, 8, 6, 8));
    }

    @Test
    void pawnAdvancesOnlyUntilItCrossesTheRiver() {
        Position redHome = pos(new int[]{6, 0, 'P'});
        assertTrue(go(redHome, 6, 0, 5, 0));
        assertFalse(go(redHome, 6, 0, 6, 1));
        assertFalse(go(redHome, 6, 0, 7, 0));
        assertFalse(go(redHome, 6, 0, 5, 1));

        Position redAtRiver = pos(new int[]{5, 0, 'P'});
        assertTrue(go(redAtRiver, 5, 0, 4, 0));
        assertFalse(go(redAtRiver, 5, 0, 5, 1));

        Position redAcross = pos(new int[]{4, 0, 'P'});
        assertTrue(go(redAcross, 4, 0, 3, 0));
        assertTrue(go(redAcross, 4, 0, 4, 1));
        assertFalse(go(redAcross, 4, 0, 5, 0));
        assertFalse(go(redAcross, 4, 0, 4, 2));

        Position blackHome = pos(new int[]{3, 8, 'p'});
        assertTrue(go(blackHome, 3, 8, 4, 8));
        assertFalse(go(blackHome, 3, 8, 3, 7));
        assertFalse(go(blackHome, 3, 8, 2, 8));

        Position blackAtRiver = pos(new int[]{4, 8, 'p'});
        assertTrue(go(blackAtRiver, 4, 8, 5, 8));
        assertFalse(go(blackAtRiver, 4, 8, 4, 7));

        Position blackAcross = pos(new int[]{5, 8, 'p'});
        assertTrue(go(blackAcross, 5, 8, 6, 8));
        assertTrue(go(blackAcross, 5, 8, 5, 7));
        assertFalse(go(blackAcross, 5, 8, 4, 8));
    }

    @Test
    void sameSquareIsRejectedBecauseTargetHoldsOwnPiece() {
        // 旧 canGo:66 的短路是 "目标非空且同方 => false"，from==to 时恰好命中，
        // 所以 getTacticList:419 的 (i != i2 || j != j2) 是防御性的、并非承重条件。
        // 两边都在源头就挡掉，MoveGenerator 另有一道 equals 过滤，行为不变。
        assertFalse(go(pos(), 9, 4, 9, 4));
        assertFalse(go(pos(), 5, 5, 5, 5));
    }
}
