package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 合法性与局面状态。取代旧的两套走子规则：正向 {@code canGo} 与反向
 * {@code jieJiang} —— 后者本是前者的复制品，两者会分叉。
 */
public final class Rules {

    public enum GameStatus { CHECKMATE, STALEMATE, ONGOING }

    private Rules() {
    }

    /** 当前走子方是否被将。 */
    public static boolean inCheck(Position p) {
        return isAttacked(p, p.sideToMove());
    }

    /**
     * side 这一方在其局面里是否被将。
     *
     * <p>单独抽出这个方法是因为一个已被差分测试抓到的错：legalMoves 里若写成
     * {@code inCheck(p.play(m))}，play 已经换过边，判的就变成【对手】是否被将，
     * 于是所有送将着法都会被放行。合法性必须始终问"走子方自己的将安不安全"。
     */
    static boolean isAttacked(Position p, Side side) {
        Optional<Square> king = p.kingSquare(side);
        if (king.isEmpty()) {
            // 旧 isJiang:222 用 x==0&&y==0 当"找不到将"的哨兵并返回 false。
            // 差别在于旧实现只在九宫内搜将，本实现全盘搜；见 BC-9。
            return facingKings(p);
        }
        return facingKings(p) || AttackMap.attacked(p, king.get(), side.opponent());
    }

    /** 两只将帅同列且中间无子。旧 isJiang:330-341 的等价物。 */
    static boolean facingKings(Position p) {
        Optional<Square> red = p.kingSquare(Side.RED);
        Optional<Square> black = p.kingSquare(Side.BLACK);
        if (red.isEmpty() || black.isEmpty() || red.get().x() != black.get().x()) {
            return false;
        }
        int lo = Math.min(red.get().y(), black.get().y());
        int hi = Math.max(red.get().y(), black.get().y());
        for (int y = lo + 1; y < hi; y++) {
            if (p.at(new Square(red.get().x(), y)) != Position.EMPTY_SQUARE) {
                return false;
            }
        }
        return true;
    }

    /** 走完后走子方自己不被将 —— 取代旧 jieJiang 的"走完再判再复原"。 */
    public static List<Move> legalMoves(Position p) {
        Side mover = p.sideToMove();
        List<Move> out = new ArrayList<>();
        for (Move m : MoveGenerator.pseudoLegal(p)) {
            if (!isAttacked(p.play(m), mover)) {
                out.add(m);
            }
        }
        return out;
    }

    public static List<String> legalMovesIccs(Position p) {
        List<String> out = new ArrayList<>();
        for (Move m : legalMoves(p)) {
            out.add(m.iccs());
        }
        return out;
    }

    public static GameStatus status(Position p) {
        if (!legalMoves(p).isEmpty()) {
            return GameStatus.ONGOING;
        }
        return inCheck(p) ? GameStatus.CHECKMATE : GameStatus.STALEMATE;
    }
}
