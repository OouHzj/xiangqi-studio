package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

/**
 * 单步"走法形状"：只看棋子自身的走法规则（蹩马腿、塞象眼、河界、九宫、炮隔一子），
 * 不看走完会不会被将。后者在 rules/Rules。
 *
 * <p>与旧 {@code XiangqiUtils.canGo:65-196} 逐条等价。旧形参 x 实为 row、y 实为 col，
 * 本类改用 ICCS 的 (file, rank)，因此所有 row 阈值都反向：
 * <pre>
 *   红方河界 row&gt;=5  &lt;=&gt; rank&lt;=4      黑方河界 row&lt;=4  &lt;=&gt; rank&gt;=5
 *   红九宫   row&gt;=7  &lt;=&gt; rank&lt;=2      黑九宫   row&lt;=2  &lt;=&gt; rank&gt;=7
 * </pre>
 */
public final class MoveShape {

    private MoveShape() {
    }

    public static boolean canGo(Position p, Square from, Square to) {
        char src = p.at(from);
        char dst = p.at(to);
        if (src == Position.EMPTY_SQUARE) {
            return false;
        }
        if (dst != Position.EMPTY_SQUARE && Side.ofGlyph(src) == Side.ofGlyph(dst)) {
            return false;
        }
        boolean red = Side.ofGlyph(src) == Side.RED;

        return switch (Character.toLowerCase(src)) {
            case 'r' -> straight(from, to) && between(p, from, to) == 0;
            case 'n' -> knightShape(from, to) && leg(p, from, to) == Position.EMPTY_SQUARE;
            case 'b' -> bishopShape(p, from, to, red);
            case 'a' -> inPalace(to, red) && diagonal(from, to);
            case 'k' -> inPalace(to, red) && orthogonalStep(from, to);
            case 'c' -> canonShape(p, from, to, dst);
            case 'p' -> pawnShape(from, to, red);
            default -> false;
        };
    }

    private static boolean straight(Square a, Square b) {
        return a.x() == b.x() || a.y() == b.y();
    }

    /** 两端之间（不含端点）的占子数。 */
    private static int between(Position p, Square a, Square b) {
        int count = 0;
        if (a.x() == b.x()) {
            for (int y = Math.min(a.y(), b.y()) + 1; y < Math.max(a.y(), b.y()); y++) {
                if (p.at(new Square(a.x(), y)) != Position.EMPTY_SQUARE) {
                    count++;
                }
            }
        } else {
            for (int x = Math.min(a.x(), b.x()) + 1; x < Math.max(a.x(), b.x()); x++) {
                if (p.at(new Square(x, a.y())) != Position.EMPTY_SQUARE) {
                    count++;
                }
            }
        }
        return count;
    }

    private static boolean knightShape(Square a, Square b) {
        int dx = Math.abs(a.x() - b.x());
        int dy = Math.abs(a.y() - b.y());
        return (dx == 1 && dy == 2) || (dx == 2 && dy == 1);
    }

    /** 马腿 = 沿"两步"那个方向相邻的那一格。 */
    private static char leg(Position p, Square from, Square to) {
        Square s = Math.abs(from.x() - to.x()) == 2
                ? new Square(from.x() + Integer.signum(to.x() - from.x()), from.y())
                : new Square(from.x(), from.y() + Integer.signum(to.y() - from.y()));
        return p.at(s);
    }

    private static boolean bishopShape(Position p, Square from, Square to, boolean red) {
        if (Math.abs(from.x() - to.x()) != 2 || Math.abs(from.y() - to.y()) != 2) {
            return false;
        }
        if (red ? to.y() > 4 : to.y() < 5) {
            return false;
        }
        Square eye = new Square((from.x() + to.x()) / 2, (from.y() + to.y()) / 2);
        return p.at(eye) == Position.EMPTY_SQUARE;
    }

    /** 九宫：file 3..5；红 rank 0..2，黑 rank 7..9。 */
    private static boolean inPalace(Square s, boolean red) {
        if (s.x() < 3 || s.x() > 5) {
            return false;
        }
        return red ? s.y() <= 2 : s.y() >= 7;
    }

    private static boolean diagonal(Square a, Square b) {
        return Math.abs(a.x() - b.x()) == 1 && Math.abs(a.y() - b.y()) == 1;
    }

    private static boolean orthogonalStep(Square a, Square b) {
        int dx = Math.abs(a.x() - b.x());
        int dy = Math.abs(a.y() - b.y());
        return (dx == 1 && dy == 0) || (dx == 0 && dy == 1);
    }

    private static boolean canonShape(Position p, Square from, Square to, char dst) {
        if (!straight(from, to)) {
            return false;
        }
        int screens = between(p, from, to);
        return dst == Position.EMPTY_SQUARE ? screens == 0 : screens == 1;
    }

    private static boolean pawnShape(Square from, Square to, boolean red) {
        int forward = red ? 1 : -1;
        boolean crossed = red ? from.y() >= 5 : from.y() <= 4;
        if (to.x() == from.x() && to.y() - from.y() == forward) {
            return true;
        }
        return crossed && to.y() == from.y() && Math.abs(to.x() - from.x()) == 1;
    }
}
