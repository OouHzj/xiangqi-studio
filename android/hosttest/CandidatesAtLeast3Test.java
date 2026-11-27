import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

import java.util.List;

/**
 * ④「库外分析始终给出 ≥3 条候选（含并列最优/次优）」的宿主机回归。
 *
 * 用法：java CandidatesAtLeast3Test [样本数=20] [每步毫秒=300]
 *
 * 做法：从开局起按**确定性**伪随机（不引入 Random，避免不可复现）走 12~17 步，
 * 得到一批"大概率不在库里"的中局/中后局；每个局面用 `setMultiPv(6)` + `searchSync(64, movetime)`，
 * 断言：
 *   1. 候选数 ≥ min(3, 合法着法数)（④ 的硬要求；被将军/残局只剩 2 着时物理上不可能给 3 条）；
 *      若首轮时间预算内只出 1~2 条（搜索被时间截断），**自动用 4 倍时间重试一次**再判定；
 *   2. 分数非递增（排序正确）；
 *   3. 候选着法互不相同（防止重复列同一着）。
 *
 * 并列（分数完全相同）是**允许**的（MultiPvExactTest 已证明同分是真实现象），这里只统计并打印。
 *
 * 末行：CANDIDATES_OK min=N ties=K 或 CANDIDATES_BAD
 */
public class CandidatesAtLeast3Test {

    static int fails = 0;

    static XqSearch.Result search(Board b, long movetime) {
        XqSearch e = new XqSearch(null);
        e.setBoard(b);
        e.setMultiPv(6);
        return e.searchSync(64, movetime);
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) {
        int samples = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        long movetime = args.length > 1 ? Long.parseLong(args[1]) : 300L;

        int minCand = Integer.MAX_VALUE;
        int tiePositions = 0, shortPositions = 0, unsorted = 0, dupMoves = 0, legalShort = 0;

        for (int i = 0; i < samples; i++) {
            Board b = new Board();
            int plies = 12 + (i % 6);
            boolean ok = true;
            for (int s = 1; s <= plies; s++) {
                List<Integer> moves = b.genMovesPacked(b.redToMove);
                if (moves.isEmpty()) { ok = false; break; }
                int pick = moves.get((i * 7 + s * 13) % moves.size());
                if (!b.legal(pick)) { ok = false; break; }
                b.make(pick);
            }
            if (!ok) continue;

            // 注意：genMovesPacked 只生成"伪合法"着法（不检查自将），必须用 b.legal 过滤，
            // 否则被将军时会把 30+ 个送将着法也算进来，得出"合法着法很多、引擎却只给 2 条"的假缺口。
            int legalCount = 0;
            for (int mv : b.genMovesPacked(b.redToMove)) {
                if (b.legal(mv)) legalCount++;
            }
            if (legalCount < 3) legalShort++;
            int want = Math.min(3, legalCount);

            XqSearch.Result r = search(b, movetime);
            if (r == null || r.moves.size() < want) {
                // 首轮可能被时间截断（300ms 只跑出 1~2 条 PV），按界面的做法"再多等一会儿"重试一次
                XqSearch.Result r2 = search(b, Math.min(2000L, movetime * 4));
                if (r2 != null && r2.moves.size() > (r == null ? 0 : r.moves.size())) r = r2;
            }
            if (r == null || r.moves.isEmpty()) { shortPositions++; continue; }

            int n = r.moves.size();
            if (n < minCand) minCand = n;
            if (n < want) {
                shortPositions++;
                System.out.println("  SHORT sample=" + i + " n=" + n + " legal=" + legalCount + " want=" + want
                        + " fen=" + b.fen() + " moves=" + r.moves);
            }

            boolean sorted = true;
            for (int k = 1; k < n; k++) {
                if (r.scores.get(k) > r.scores.get(k - 1)) sorted = false;
            }
            if (!sorted) unsorted++;

            boolean dup = false;
            for (int a = 0; a < n; a++) {
                for (int c = a + 1; c < n; c++) {
                    if (r.moves.get(a).equals(r.moves.get(c))) dup = true;
                }
            }
            if (dup) dupMoves++;

            boolean tie = false;
            for (int k = 1; k < n; k++) {
                if (r.scores.get(k).intValue() == r.scores.get(k - 1).intValue()) tie = true;
            }
            if (tie) tiePositions++;
        }

        System.out.printf("  样本 %d：最少候选 %d，候选不足 %d，合法着法<3 的局面 %d，并列局面 %d，排序错误 %d，重复着法 %d%n",
                samples, minCand == Integer.MAX_VALUE ? 0 : minCand, shortPositions, legalShort,
                tiePositions, unsorted, dupMoves);

        check("min-candidates>=3", shortPositions == 0, "short=" + shortPositions);
        check("scores-non-increasing", unsorted == 0, "unsorted=" + unsorted);
        check("no-duplicate-moves", dupMoves == 0, "dup=" + dupMoves);

        System.out.println(fails == 0
                ? String.format("CANDIDATES_OK min=%d ties=%d", minCand == Integer.MAX_VALUE ? 0 : minCand, tiePositions)
                : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}
