package com.sojourners.chess.core.model;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * 一局面的不可变快照：90 格 + 轮到谁。
 *
 * <p>存储沿用旧数组的行主序（row 0 = 黑方底线 … row 9 = 红方底线），索引
 * {@code col + 9*row} 与 ZobristUtils 同式，因此两侧之间无换算成本。
 */
public final class Position {

    public static final char EMPTY_SQUARE = ' ';

    private final char[] cells;
    private final Side sideToMove;

    private Position(char[] cells, Side sideToMove) {
        this.cells = cells;
        this.sideToMove = sideToMove;
    }

    /** 入参被 clone，调用方保留所有权。 */
    public static Position ofCells(char[] cells, Side sideToMove) {
        if (cells.length != 90) {
            throw new IllegalArgumentException("expected 90 cells, got " + cells.length);
        }
        return new Position(cells.clone(), Objects.requireNonNull(sideToMove));
    }

    public static Position empty(Side sideToMove) {
        return new Position(newEmpty(), Objects.requireNonNull(sideToMove));
    }

    public static Builder builder() {
        return new Builder();
    }

    private static char[] newEmpty() {
        char[] c = new char[90];
        Arrays.fill(c, EMPTY_SQUARE);
        return c;
    }

    public char at(Square s) {
        return cells[s.index()];
    }

    /** 空格或非棋子字符返回 null。 */
    public Piece pieceAt(Square s) {
        return Piece.ofGlyph(at(s));
    }

    public Side sideToMove() {
        return sideToMove;
    }

    public char[] cellsClone() {
        return cells.clone();
    }

    public Position withSide(Side side) {
        return side == sideToMove ? this : new Position(cells, Objects.requireNonNull(side));
    }

    /** 只做位移与换边，不校验合法性；合法性在 rules/Rules。 */
    public Position play(Move m) {
        char[] next = cells.clone();
        next[m.to().index()] = next[m.from().index()];
        next[m.from().index()] = EMPTY_SQUARE;
        return new Position(next, sideToMove.opponent());
    }

    /** 只挪子、不换边；供 rules 摆盘与测试用。 */
    public Position withPiece(Square s, char glyph) {
        char[] next = cells.clone();
        next[s.index()] = glyph;
        return new Position(next, sideToMove);
    }

    /** 行主序第一个命中，与旧 isJiang 的搜法一致。 */
    public Optional<Square> kingSquare(Side side) {
        char g = side == Side.RED ? 'K' : 'k';
        for (Square s : Square.allRowMajor()) {
            if (cells[s.index()] == g) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    /** 左右镜像。取代原先散在 ZobristUtils / XqbOpenBook / AbstractGraphLinker 的三份实现。 */
    public Position mirror() {
        char[] next = newEmpty();
        for (Square s : Square.allRowMajor()) {
            next[s.mirror().index()] = cells[s.index()];
        }
        return new Position(next, sideToMove);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Position p
                && p.sideToMove == sideToMove
                && Arrays.equals(p.cells, cells);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(cells) + sideToMove.hashCode();
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int row = 0; row < 10; row++) {
            for (int col = 0; col < 9; col++) {
                sb.append(cells[row * 9 + col]);
            }
            sb.append('\n');
        }
        return sb.append(sideToMove == Side.RED ? "red to move" : "black to move").toString();
    }

    public static final class Builder {
        private final char[] cells = newEmpty();
        private Side side = Side.RED;

        public Builder put(Square s, char glyph) {
            cells[s.index()] = glyph;
            return this;
        }

        public Builder put(Square s, Piece p) {
            return put(s, p.glyph());
        }

        public Builder side(Side side) {
            this.side = side;
            return this;
        }

        public Position build() {
            return new Position(cells.clone(), side);
        }
    }
}
