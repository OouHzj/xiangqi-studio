package com.sojourners.chess.core.model;

/**
 * 一步走法。被吃子不落字段 —— 它恒可由 {@code position.at(m.to())} 派生，
 * 存起来只会给"字段与局面不一致"留出空间。
 */
public record Move(Square from, Square to) {

    public Move {
        if (from.equals(to)) {
            throw new IllegalArgumentException("null move: " + from.iccs());
        }
    }

    public static Move ofIccs(String iccs) {
        if (iccs == null || iccs.length() != 4) {
            throw new IllegalArgumentException("bad iccs move: " + iccs);
        }
        return new Move(Square.ofIccs(iccs.substring(0, 2)), Square.ofIccs(iccs.substring(2, 4)));
    }

    /** 与旧 ChessBoard.stepForEngine 的输出逐字符相同。 */
    public String iccs() {
        return from.iccs() + to.iccs();
    }
}
