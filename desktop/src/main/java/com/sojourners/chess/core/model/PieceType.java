package com.sojourners.chess.core.model;

/**
 * 七种棋子。字母逐字取自 XiangqiUtils:20-30：车r 马n 象b/相B 士a/仕A 将k/帅K
 * 炮c/C 卒p/兵P。
 */
public enum PieceType {
    ROOK('r'), KNIGHT('n'), BISHOP('b'), ADVISOR('a'), KING('k'), CANON('c'), PAWN('p');

    private final char base;

    PieceType(char base) {
        this.base = base;
    }

    public char base() {
        return base;
    }

    /** 大小写均可；非棋子字母返回 null。 */
    public static PieceType ofBase(char glyph) {
        char b = Character.toLowerCase(glyph);
        for (PieceType t : values()) {
            if (t.base == b) {
                return t;
            }
        }
        return null;
    }
}
