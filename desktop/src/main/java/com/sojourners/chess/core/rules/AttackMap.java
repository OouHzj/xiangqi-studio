package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.PieceType;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

/**
 * "某格是否被某一方的棋子攻击"。取代旧 {@code XiangqiUtils.jieJiang:358-632}
 * 那约 275 行反向枚举 —— 它把马腿/象眼/炮架/九宫/河界又独立写了一遍，
 * 与 {@code canGo} 因而会分叉。
 *
 * <p>本类不重复规则：滑动子（车/炮）必须沿射线数遮挡，单独处理；
 * 其余子力（马/兵/帅/士/象）能攻击到的格子离目标不超过 2，因此只在候选格里
 * 调 {@link MoveShape#canGo}，规则仍只有一份。
 *
 * <p>白脸将不在这里，由 {@link Rules} 单独判——它不是任何一枚棋子的常规走法，
 * 旧 isJiang:330-341 也是单列一段处理的。
 */
public final class AttackMap {

    private static final int[][] RAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** 非滑动子的候选攻击位：8 个马点 + 4 个正邻 + 4 个斜邻 + 4 个象点。 */
    private static final int[][] NEIGHBOURS = {
            {1, 2}, {2, 1}, {2, -1}, {1, -2}, {-1, -2}, {-2, -1}, {-2, 1}, {-1, 2},
            {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {1, -1}, {-1, 1}, {-1, -1},
            {2, 2}, {2, -2}, {-2, 2}, {-2, -2},
    };

    private AttackMap() {
    }

    public static boolean attacked(Position p, Square target, Side by) {
        return rayAttacked(p, target, by) || pieceAttacked(p, target, by);
    }

    /** 车：第一个挡子即是；炮：第二个挡子即是。 */
    private static boolean rayAttacked(Position p, Square target, Side by) {
        for (int[] dir : RAYS) {
            int screens = 0;
            for (int step = 1; ; step++) {
                int x = target.x() + dir[0] * step;
                int y = target.y() + dir[1] * step;
                if (x < 0 || x > 8 || y < 0 || y > 9) {
                    break;
                }
                Square cur = new Square(x, y);
                char g = p.at(cur);
                if (g == Position.EMPTY_SQUARE) {
                    continue;
                }
                screens++;
                if (screens == 1) {
                    if (belongsTo(g, by, PieceType.ROOK)) {
                        return true;
                    }
                } else {
                    if (belongsTo(g, by, PieceType.CANON)) {
                        return true;
                    }
                    break;
                }
            }
        }
        return false;
    }

    private static boolean pieceAttacked(Position p, Square target, Side by) {
        for (int[] d : NEIGHBOURS) {
            int x = target.x() + d[0];
            int y = target.y() + d[1];
            if (x < 0 || x > 8 || y < 0 || y > 9) {
                continue;
            }
            Square from = new Square(x, y);
            char g = p.at(from);
            if (g == Position.EMPTY_SQUARE || Side.ofGlyph(g) != by) {
                continue;
            }
            PieceType t = PieceType.ofBase(g);
            if (t == PieceType.ROOK || t == PieceType.CANON) {
                continue;                                    // 已在 rayAttacked 里判过
            }
            if (MoveShape.canGo(p, from, target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean belongsTo(char glyph, Side side, PieceType type) {
        return Side.ofGlyph(glyph) == side && PieceType.ofBase(glyph) == type;
    }
}
