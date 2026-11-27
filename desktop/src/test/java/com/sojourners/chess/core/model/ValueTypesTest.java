package com.sojourners.chess.core.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValueTypesTest {

    @Test
    void squareMapsBetweenIccsAndLegacyRowCol() {
        // 实证依据：ChessBoard.stepForEngine:431 是 sb.append(9 - y1)，即 rank = 9 - row
        Square redHome = Square.ofRowCol(9, 4);
        assertEquals(4, redHome.x());
        assertEquals(0, redHome.y());
        assertEquals("e0", redHome.iccs());
        assertEquals(9, redHome.row());
        assertEquals(4, redHome.col());
        assertEquals(4 + 9 * 9, redHome.index());

        Square blackHome = Square.ofRowCol(0, 4);
        assertEquals("e9", blackHome.iccs());
        assertEquals(4, blackHome.index());
    }

    @Test
    void iccsRoundTripsOverWholeBoard() {
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 9; col++) {
                Square s = Square.ofRowCol(row, col);
                assertEquals(s, Square.ofIccs(s.iccs()));
            }
        }
    }

    @Test
    void squareRejectsOutOfRange() {
        assertThrows(IllegalArgumentException.class, () -> new Square(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(9, 0));
        assertThrows(IllegalArgumentException.class, () -> new Square(0, 10));
        assertThrows(IllegalArgumentException.class, () -> Square.ofIccs("e"));
        assertThrows(IllegalArgumentException.class, () -> Square.ofIccs(null));
    }

    @Test
    void allRowMajorIsInLegacyScanOrder() {
        Square[] all = Square.allRowMajor();
        assertEquals(90, all.length);
        assertEquals(Square.ofRowCol(0, 0), all[0]);
        assertEquals(Square.ofRowCol(0, 8), all[8]);
        assertEquals(Square.ofRowCol(1, 0), all[9]);
        assertEquals(Square.ofRowCol(9, 8), all[89]);
    }

    @Test
    void indexIsUniqueAcrossBoard() {
        boolean[] seen = new boolean[90];
        for (Square s : Square.allRowMajor()) {
            if (seen[s.index()]) {
                throw new AssertionError("duplicate index at " + s.iccs());
            }
            seen[s.index()] = true;
        }
    }

    @Test
    void mirrorFlipsFileOnly() {
        assertEquals(new Square(0, 3), new Square(8, 3).mirror());
        assertEquals(new Square(8, 0), new Square(0, 0).mirror());
        assertEquals(3, new Square(5, 3).mirror().y());
    }

    @Test
    void sideIsDeterminedByLetterCase() {
        assertEquals(Side.RED, Side.ofGlyph('K'));
        assertEquals(Side.BLACK, Side.ofGlyph('k'));
        assertEquals(Side.RED, Side.ofGlyph('P'));
        assertEquals(Side.BLACK, Side.ofGlyph('p'));
        assertEquals(Side.RED, Side.BLACK.opponent());
        assertTrue(Side.RED.red());
    }

    @Test
    void pieceTypeCoversExactlyTheSevenLegacyGlyphs() {
        for (char base : new char[]{'r', 'n', 'b', 'a', 'k', 'c', 'p'}) {
            PieceType t = PieceType.ofBase(base);
            assertNotNull(t, "missing type for " + base);
            assertEquals(base, t.base());
            assertEquals(t, PieceType.ofBase(Character.toUpperCase(base)));
        }
        assertNull(PieceType.ofBase('z'));
        assertEquals(7, PieceType.values().length);
    }

    @Test
    void pieceGlyphRoundTrips() {
        for (PieceType t : PieceType.values()) {
            for (Side s : Side.values()) {
                Piece p = new Piece(t, s);
                assertEquals(p, Piece.ofGlyph(p.glyph()));
            }
        }
        assertNull(Piece.ofGlyph(' '));
        assertNull(Piece.ofGlyph('z'));
    }

    @Test
    void moveIccsIsTwoSquaresConcatenated() {
        Move m = new Move(Square.ofIccs("b0"), Square.ofIccs("c2"));
        assertEquals("b0c2", m.iccs());
        assertEquals(m, Move.ofIccs("b0c2"));
        assertThrows(IllegalArgumentException.class, () -> Move.ofIccs("b0c"));
        assertThrows(IllegalArgumentException.class, () -> Move.ofIccs("b0c2x"));
        assertThrows(IllegalArgumentException.class, () -> Move.ofIccs("j0c2"));
        assertThrows(IllegalArgumentException.class,
                () -> new Move(Square.ofIccs("b0"), Square.ofIccs("b0")));
    }
}
