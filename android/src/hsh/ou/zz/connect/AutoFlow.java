package hsh.ou.zz.connect;

import hsh.ou.zz.Board;

/** 连续自动的纯逻辑：我方着法是否落地、对手那步是不是合法应答。
 *  不依赖 Android，宿主机可以用同一份代码回归（android/hosttest/AutoFlowTest.java）。 */
public final class AutoFlow {

    private AutoFlow() {
    }

    /** An incomplete scan of the opening can omit pieces without changing the side to move. */
    static boolean looksLikeOpening(int[] squares, int[] opening) {
        int missing = 0;
        for (int i = 0; i < 90; i++) {
            if (squares[i] == opening[i]) continue;
            if (squares[i] != 0 || ++missing > 2) return false;
        }
        return true;
    }

    /** 1 means red at the bottom, -1 means red at the top, 0 means insufficient evidence. */
    public static int orientation(int[] screen) {
        int red = -1, black = -1;
        for (int i = 0; i < 90; i++) {
            if (screen[i] == Board.K) {
                if (red >= 0) return 0;
                red = Board.rank(i);
            } else if (screen[i] == -Board.K) {
                if (black >= 0) return 0;
                black = Board.rank(i);
            }
        }
        if (red >= 7 && black >= 0 && black <= 2) return 1;
        if (black >= 7 && red >= 0 && red <= 2) return -1;
        return 0;
    }

    public static boolean landed(int packed, int[] now, int[] before) {
        return landed(packed, now, before, false);
    }

    /** Require the piece at the destination or an empty origin plus a changed, obscured destination. */
    public static boolean landed(int packed, int[] now, int[] before, boolean destinationChanged) {
        if (packed <= 0 || now == null || before == null || now.length != 90 || before.length != 90) {
            return false;
        }
        int from = packed / 90, to = packed % 90;
        if (from < 0 || from >= 90 || to < 0 || to >= 90) return false;
        int piece = before[from];
        return from != to && piece != 0 && now[from] != piece
                && (now[to] == piece || (now[from] == 0 && now[to] == 0 && destinationChanged));
    }

    /** 对手这步是不是 from 局面上的一步合法着法（过滤动画中间帧与误识别）。
     *  maxMissing：允许观测盘比候选盘少几个子（高亮圈导致漏认）；另容忍 1 个多出来的子
     *  （起点小十字可能被误认）。命中后返回补全的候选盘。 */
    public static int[] matchReply(int[] fromSq, int[] toSq, boolean opponentRed, int maxMissing) {
        return match(fromSq, toSq, opponentRed, maxMissing, 1);
    }

    /** 精确版：观测盘必须与候选盘完全一致。 */
    public static boolean isReply(int[] fromSq, int[] toSq, boolean opponentRed) {
        return match(fromSq, toSq, opponentRed, 0, 0) != null;
    }

    /** 在所有合法着法里找差异最小的候选：漏认 1 子记 1 分，多认 1 子记 2 分。 */
    private static int[] match(int[] fromSq, int[] toSq, boolean opponentRed,
                               int maxMissing, int maxExtra) {
        if (fromSq == null || toSq == null || fromSq.length != 90 || toSq.length != 90) return null;
        Board b = new Board();
        System.arraycopy(fromSq, 0, b.sq, 0, 90);
        b.redToMove = opponentRed;
        int[] best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int m : b.genMoves(opponentRed)) {
            if (!b.legal(m)) continue;
            int from = m / 90;
            if (toSq[m % 90] != fromSq[from]) continue;
            Board c = new Board();
            System.arraycopy(fromSq, 0, c.sq, 0, 90);
            c.redToMove = opponentRed;
            c.make(m);
            int missing = 0, extra = 0;
            boolean ok = true;
            for (int i = 0; i < 90; i++) {
                if (toSq[i] == c.sq[i]) continue;
                if (toSq[i] == 0 && c.sq[i] != 0) {
                    if (++missing > maxMissing) { ok = false; break; }
                    continue;
                }
                // 起点上的小十字标记：放过这一格。
                if (i == from && c.sq[i] == 0 && toSq[i] != 0) continue;
                if (c.sq[i] == 0 && toSq[i] != 0) {
                    if (++extra > maxExtra) { ok = false; break; }
                    continue;
                }
                ok = false;
                break;
            }
            if (!ok) continue;
            int score = missing + extra * 2;
            if (score < bestScore) {
                bestScore = score;
                best = c.sq;
            } else if (score == bestScore) {
                best = null;
            }
        }
        return best;
    }
}
