package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

import java.util.ArrayList;
import java.util.List;

/**
 * 走法生成。伪合法只看形状（等价旧 {@code ChessBoard.getTacticList}），
 * 合法性过滤在 rules/Rules 做。
 */
public final class MoveGenerator {

    private static final Square[] ROW_MAJOR = Square.allRowMajor();

    private MoveGenerator() {
    }

    /**
     * 行主序枚举。顺序与旧 getTacticList:411-427 的四层循环一致，
     * 因为该输出会原样进 engine 的 searchmoves，顺序属于可观测行为。
     */
    public static List<Move> pseudoLegal(Position p) {
        Side side = p.sideToMove();
        List<Move> out = new ArrayList<>(64);
        for (Square from : ROW_MAJOR) {
            char g = p.at(from);
            if (g == Position.EMPTY_SQUARE || Side.ofGlyph(g) != side) {
                continue;
            }
            for (Square to : ROW_MAJOR) {
                if (to.equals(from)) {
                    continue;
                }
                if (MoveShape.canGo(p, from, to)) {
                    out.add(new Move(from, to));
                }
            }
        }
        return out;
    }

    /** 发给引擎 searchmoves 的那串东西。 */
    public static List<String> pseudoLegalIccs(Position p) {
        List<String> out = new ArrayList<>();
        for (Move m : pseudoLegal(p)) {
            out.add(m.iccs());
        }
        return out;
    }
}
