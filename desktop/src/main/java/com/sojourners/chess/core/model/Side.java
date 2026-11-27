package com.sojourners.chess.core.model;

/** 一方。大写字母恒为红方（旧 XiangqiUtils.isRed:646 即 c >= 'A' && c <= 'Z'）。 */
public enum Side {
    RED, BLACK;

    public static Side ofGlyph(char glyph) {
        return Character.isUpperCase(glyph) ? RED : BLACK;
    }

    public Side opponent() {
        return this == RED ? BLACK : RED;
    }

    public boolean red() {
        return this == RED;
    }
}
