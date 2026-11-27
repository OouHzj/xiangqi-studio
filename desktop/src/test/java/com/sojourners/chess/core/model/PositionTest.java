package com.sojourners.chess.core.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PositionTest {

    /** 两只光杆老将同列、中间全空 —— 用于测白脸将。 */
    private static Position facingKings() {
        return Position.builder()
                .put(Square.ofRowCol(0, 4), 'k')
                .put(Square.ofRowCol(9, 4), 'K')
                .side(Side.RED)
                .build();
    }

    @Test
    void builderStoresRowMajorAndReadsBack() {
        Position p = facingKings();
        assertEquals('k', p.at(Square.ofRowCol(0, 4)));
        assertEquals('K', p.at(Square.ofRowCol(9, 4)));
        assertEquals(' ', p.at(Square.ofRowCol(5, 4)));
        assertEquals(Side.RED, p.sideToMove());
        assertEquals(new Piece(PieceType.KING, Side.RED), p.pieceAt(Square.ofRowCol(9, 4)));
        assertNull(p.pieceAt(Square.ofRowCol(5, 4)));
    }

    @Test
    void playMovesAndFlipsSideWithoutMutatingOriginal() {
        Position p = facingKings();
        Move m = new Move(Square.ofIccs("e0"), Square.ofIccs("e1"));
        Position after = p.play(m);
        assertEquals(' ', after.at(Square.ofRowCol(9, 4)));
        assertEquals('K', after.at(Square.ofRowCol(8, 4)));
        assertEquals(Side.BLACK, after.sideToMove());
        assertEquals('K', p.at(Square.ofRowCol(9, 4)));
    }

    @Test
    void playCapturesAndKingSearchReflectsIt() {
        Position p = Position.builder()
                .put(Square.ofRowCol(9, 4), 'K')
                .put(Square.ofRowCol(8, 4), 'r')
                .side(Side.RED).build();
        Position after = p.play(new Move(Square.ofIccs("e0"), Square.ofIccs("e1")));
        assertEquals('K', after.at(Square.ofIccs("e1")));
        assertTrue(after.kingSquare(Side.RED).isPresent());
        assertTrue(after.kingSquare(Side.BLACK).isEmpty());
    }

    @Test
    void withPieceDoesNotFlipSide() {
        Position p = facingKings();
        Position q = p.withPiece(Square.ofRowCol(5, 5), 'c');
        assertEquals(Side.RED, q.sideToMove());
        assertEquals('c', q.at(Square.ofRowCol(5, 5)));
        assertEquals(' ', p.at(Square.ofRowCol(5, 5)));
    }

    @Test
    void withSideReturningSelfWhenUnchanged() {
        Position p = facingKings();
        assertEquals(p, p.withSide(Side.RED));
        assertNotEquals(p, p.withSide(Side.BLACK));
    }

    @Test
    void mirrorFlipsFilesOnlyAndIsInvolutive() {
        Position p = Position.builder()
                .put(Square.ofRowCol(9, 0), 'R')
                .put(Square.ofRowCol(3, 7), 'c')
                .side(Side.BLACK).build();
        Position m = p.mirror();
        assertEquals('R', m.at(Square.ofRowCol(9, 8)));
        assertEquals('c', m.at(Square.ofRowCol(3, 1)));
        assertEquals(Side.BLACK, m.sideToMove());
        assertEquals(p, m.mirror());
    }

    @Test
    void kingSquareTakesFirstHitInRowMajorOrder() {
        Position two = Position.builder()
                .put(Square.ofRowCol(0, 3), 'K')
                .put(Square.ofRowCol(9, 4), 'K')
                .side(Side.RED).build();
        // 旧 isJiang 也是"行主序第一个命中"，两边必须一致
        assertEquals(Square.ofRowCol(0, 3), two.kingSquare(Side.RED).orElseThrow());
    }

    @Test
    void cellsCloneIsDefensive() {
        Position p = facingKings();
        p.cellsClone()[0] = 'X';
        assertEquals('k', p.at(Square.ofRowCol(0, 4)));
    }

    @Test
    void ofCellsClonesInputAndRejectsBadArguments() {
        char[] cells = new char[90];
        java.util.Arrays.fill(cells, ' ');
        cells[4 + 9 * 9] = 'K';
        Position p = Position.ofCells(cells, Side.RED);
        cells[4 + 9 * 9] = 'z';
        assertEquals('K', p.at(Square.ofRowCol(9, 4)));

        assertThrows(IllegalArgumentException.class, () -> Position.ofCells(new char[89], Side.RED));
        assertThrows(NullPointerException.class, () -> Position.ofCells(new char[90], null));
    }

    @Test
    void emptyBoardHasNoPieces() {
        Position p = Position.empty(Side.BLACK);
        assertEquals(Side.BLACK, p.sideToMove());
        for (Square s : Square.allRowMajor()) {
            assertEquals(' ', p.at(s));
        }
        assertTrue(p.kingSquare(Side.RED).isEmpty());
    }

    @Test
    void equalityIsByCellsAndSide() {
        assertEquals(facingKings(), facingKings());
        assertEquals(facingKings().hashCode(), facingKings().hashCode());
        assertNotEquals(facingKings(), facingKings().withSide(Side.BLACK));
    }
}
