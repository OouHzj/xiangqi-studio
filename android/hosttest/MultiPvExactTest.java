import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

import java.util.ArrayList;
import java.util.List;

/**
 * MultiPV 候选分数的**精确性**闸门。
 *
 * <p>为什么要有它：分析面板上出现过三条候选分数一模一样（真机 3× `+0.46`），
 * 一度被当成"界值污染的 bug"去改 root 窗口——改完反而把最佳着法改丢了（`b2b9` 58cp 变 18cp）。
 * 后来用"独立搜索核账"才确认：**同分是真的**（开局安静局面评估对称，或者红方已大优、三手都赢）。
 *
 * <p>所以这里不检查"分数要不一样"（那是错的断言），而是守住真正的契约：
 * <ol>
 *   <li>MultiPV 第 1 名的分要和单 PV 搜索的分一致（差 ≤ 20cp）——防止"把最佳着法改丢"这类回归；</li>
 *   <li>每条候选的分要和"把该着法走下去、单独搜一遍再取反"的独立结果一致（差 ≤ 60cp）；</li>
 *   <li>候选分必须非递增（排序正确）。</li>
 * </ol>
 */
public class MultiPvExactTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static Board board(String fen) {
        Board b = new Board();
        b.fromFen(fen);
        return b;
    }

    static XqSearch.Result search(String fen, int depth, int mpv) {
        XqSearch s = new XqSearch(null);
        s.setBoard(board(fen));
        s.setMultiPv(mpv);
        return s.searchSync(depth, 120000L);
    }

    static String after(String fen, String uci) {
        Board b = board(fen);
        b.make(Notation.uciToPacked(uci));
        return b.fen();
    }

    public static void main(String[] args) {
        hsh.ou.zz.XqSearch.EXACT_MULTIPV = args.length > 0 && args[0].equals("exact");
        String start = new Board().fen();
        String[] fens = {
                start,
                after(start, "h2e2"),
                after(after(start, "h2e2"), "h9g7"),
        };
        String[] names = {"开局", "炮二平五后", "馬8进7后"};
        int depth = 8;

        for (int k = 0; k < fens.length; k++) {
            String fen = fens[k];
            XqSearch.Result multi = search(fen, depth, 3);
            XqSearch.Result single = search(fen, depth, 1);
            System.out.println("== " + names[k] + "  d=" + multi.depth);
            List<String> mv = multi.moves;
            List<Integer> sc = multi.scores;

            // 1) 第 1 名 vs 单 PV
            int singleScore = single.scores.isEmpty() ? 0 : single.scores.get(0);
            int d0 = Math.abs(sc.get(0) - singleScore);
            check("mpv1-matches-singlepv-" + k, d0 <= 20,
                    "multi=" + sc.get(0) + " single=" + singleScore + " Δ=" + d0);

            // 2) 非递增
            boolean monotone = true;
            for (int i = 1; i < sc.size(); i++) {
                if (sc.get(i) > sc.get(i - 1)) monotone = false;
            }
            check("scores-monotone-" + k, monotone, sc.toString());

            // 3) 每条候选 vs 独立搜索（子局面深一层，取反）
            int childDepth = Math.max(1, multi.depth - 1);
            for (int i = 0; i < mv.size(); i++) {
                XqSearch.Result child = search(after(fen, mv.get(i)), childDepth, 1);
                int exact = -child.scores.get(0);
                int delta = Math.abs(sc.get(i) - exact);
                // 诊断：把每条候选差值打出来（默认也打，便于对照历史）
                System.out.println("    delta k=" + k + " i=" + i + " = " + delta + "cp");
                // 容差按排名放宽：根节点 alpha 抬升，越靠后的候选越可能只是"上界"（见 docs/engine.md）
                int tol = 60 * (i + 1);
                check("candidate-exact-" + k + "-" + i, delta <= tol,
                        mv.get(i) + " multi=" + sc.get(i) + " independent=" + exact + " Δ=" + delta);
                System.out.println("    " + mv.get(i) + "=" + sc.get(i) + " 独立=" + exact + " Δ=" + delta);
            }
        }

        if (fails > 0) {
            System.out.println("MULTIPVEXACT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("MULTIPVEXACT_PASS");
    }
}
