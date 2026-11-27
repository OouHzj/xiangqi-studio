package com.sojourners.chess.core.model;

/** 一枚带阵营的棋子。glyph 即旧 char[][] 里的那个字符。 */
public record Piece(PieceType type, Side side) {

    public char glyph() {
        return side == Side.RED ? Character.toUpperCase(type.base()) : type.base();
    }

    /** 空格或非棋子字符返回 null。 */
    public static Piece ofGlyph(char glyph) {
        if (glyph == ' ') {
            return null;
        }
        PieceType t = PieceType.ofBase(glyph);
        return t == null ? null : new Piece(t, Side.ofGlyph(glyph));
    }
}
