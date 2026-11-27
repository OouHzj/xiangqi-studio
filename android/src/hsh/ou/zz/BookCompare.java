package hsh.ou.zz;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 开局库与引擎的分数对照（纯逻辑，宿主机可测）。
 *
 * <p>库里给的是"胜率换算出来的分"（例如 +0.28），引擎给的是搜索分（例如 +0.14）。
 * 两套口径不一样，但**同一个着法**上的差距仍然有参考价值：差得越多，说明越值得复核。
 */
public final class BookCompare {

    /** 差多少算"明显分歧"（cp）。 */
    public static final int GAP_CP = 30;
    static final int WIN_RATE = 0;
    static final int TOP_THREE_RANDOM = 1;
    static final int RANDOM = 2;
    static final int SCORE = 3;

    private BookCompare() {
    }

    /** 从引擎候选里建"着法 → 分数"表（只取每条的首手）。 */
    public static Map<String, Integer> engineScores(List<Engine.Line> lines) {
        return engineScores(lines, true);
    }

    static Map<String, Integer> engineScores(List<Engine.Line> lines, boolean redToMove) {
        Map<String, Integer> out = new HashMap<>();
        int sign = redToMove ? 1 : -1;
        if (lines == null) return out;
        for (Engine.Line l : lines) {
            if (l.pv == null || l.pv.isEmpty()) continue;
            String uci = l.pv.get(0);
            if (uci != null && uci.length() == 4 && !out.containsKey(uci)) {
                out.put(uci, sign * (l.mate ? (l.score > 0 ? 900 : -900) : l.score));
            }
        }
        return out;
    }

    /**
     * 库内分与引擎分之差（**库 − 引擎**，单位 cp）。
     *
     * @return 引擎没给这一手时返回 null（界面显示"—"，不要拿 0 顶替）
     */
    public static Integer delta(OpeningBook.Entry e, Map<String, Integer> engineScores) {
        return delta(e, engineScores, 100f);
    }

    static Integer delta(OpeningBook.Entry e, Map<String, Integer> engineScores, float cpPerPoint) {
        if (e == null || engineScores == null) return null;
        Integer engine = engineScores.get(e.uci);
        if (engine == null) return null;
        return Math.round((e.score - engine / cpPerPoint) * 100f);
    }

    /** 差值的显示文本：`Δ+0.14` / `Δ-0.32` / `—`。 */
    public static String deltaText(Integer deltaCp) {
        if (deltaCp == null) return "—";
        return "Δ" + (deltaCp >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", deltaCp / 100f);
    }

    /**
     * 报告里要写清的"统计口径"：界面勾了「只看推荐」，报告里的库推荐就必须按同一口径算，
     * 否则用户会拿着两个不同基准的数字对照，越看越糊涂。
     */
    /**
     * 按 |库分 − 引擎分差| 从大到小排序（缺失实测分的排最后）。
     *
     * <p>抽成纯函数是为了能用构造数据断言顺序——真机上很难摆出"各着法分差都不同"的局面。
     */
    public static java.util.List<OpeningBook.Entry> orderByDelta(
            java.util.List<OpeningBook.Entry> entries, Map<String, Integer> engineScores) {
        return orderByDelta(entries, engineScores, 100f);
    }

    private static List<OpeningBook.Entry> orderByDelta(
            List<OpeningBook.Entry> entries, Map<String, Integer> engineScores, float cpPerPoint) {
        List<OpeningBook.Entry> out = new ArrayList<>(entries);
        out.sort((x, y) -> {
            Integer dx = delta(x, engineScores, cpPerPoint);
            Integer dy = delta(y, engineScores, cpPerPoint);
            if (dx == null && dy == null) return 0;
            if (dx == null) return 1;
            if (dy == null) return -1;
            return Long.compare(Math.abs((long) dy), Math.abs((long) dx));
        });
        return out;
    }

    static float displayScore(OpeningBook.Entry entry, Map<String, Integer> engineScores, float cpPerPoint) {
        Integer engine = engineScores == null ? null : engineScores.get(entry.uci);
        return engine == null ? entry.score : engine / cpPerPoint;
    }

    static List<OpeningBook.Entry> orderForDisplay(List<OpeningBook.Entry> entries,
            Map<String, Integer> engineScores, float cpPerPoint, int mode, boolean byDelta, int depth) {
        if (byDelta) return orderByDelta(entries, engineScores, cpPerPoint);
        List<OpeningBook.Entry> ordered = new ArrayList<>(entries);
        Comparator<OpeningBook.Entry> byRate =
                Comparator.comparingDouble((OpeningBook.Entry entry) -> sortable(entry.rate)).reversed();
        if (mode == SCORE) {
            ordered.sort(Comparator.comparingDouble(
                    (OpeningBook.Entry entry) -> sortable(displayScore(entry, engineScores, cpPerPoint)))
                    .reversed().thenComparing(byRate));
        } else {
            ordered.sort(byRate);
            if (mode == TOP_THREE_RANDOM || mode == RANDOM) {
                int seed = 7;
                for (OpeningBook.Entry entry : entries) seed = seed * 31 + entry.uci.hashCode();
                int count = mode == TOP_THREE_RANDOM ? Math.min(3, ordered.size()) : ordered.size();
                Collections.shuffle(ordered.subList(0, count), new Random(seed + depth));
            }
        }
        return ordered;
    }

    private static double sortable(float value) {
        return Float.isFinite(value) ? value : Double.NEGATIVE_INFINITY;
    }
    /** 带排序状态的说明：既能说明"只看推荐"，也能说明"按分差排序"是否开启。 */    public static String scopeNote(boolean onlyStrong, boolean sortByDelta) {
        String base = scopeNote(onlyStrong);
        return sortByDelta ? base + " · 已按分差排序" : base;
    }

    public static String scopeNote(boolean onlyStrong) {
        return onlyStrong ? "（口径：只看推荐，胜率 ≥30%）" : "（口径：全部库）";
    }

    /**
     * 库里主变的**下一手**和引擎首选是否不一致。
     *
     * <p>只有第一手能比——再往后引擎没分析过那些局面，拿来比就是胡说。
     *
     * @return 不一致返回引擎首选（UCI），一致或无可比数据返回 null
     */
    public static String divergeAtHead(java.util.List<OpeningBook.Entry> line, String engineBest) {
        if (line == null || line.isEmpty() || engineBest == null || engineBest.isEmpty()) return null;
        OpeningBook.Entry head = line.get(0);
        if (head == null || head.uci == null) return null;
        return head.uci.equals(engineBest) ? null : engineBest;
    }

    /** 分歧是否明显（用来决定要不要标红）。 */
    public static boolean notable(Integer deltaCp) {
        return deltaCp != null && Math.abs(deltaCp) >= GAP_CP;
    }

    /** 一处"库内推荐 vs 引擎实测"的分歧。 */
    public static final class Gap {
        public final int ply;
        public final String san;
        public final int bookCp;
        public final int engineCp;

        Gap(int ply, String san, int bookCp, int engineCp) {
            this.ply = ply;
            this.san = san;
            this.bookCp = bookCp;
            this.engineCp = engineCp;
        }

        public int diff() {
            return bookCp - engineCp;
        }

        @Override
        public String toString() {
            return "第 " + ply + " 手 " + san + "（库 " + fmt(bookCp) + " / 引擎 " + fmt(engineCp)
                    + "，差 " + Math.abs(diff()) + "cp）";
        }

        static String fmt(int cp) {
            return (cp >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", cp / 100f);
        }
    }

    /**
     * 从主变里挑出"库与引擎分歧最大"的几手（复盘报告用）。
     *
     * <p>只要真正来自开局库（`FLAG_BOOK`）且引擎测过（`engineDepth >= 0`）的手。
     */
    public static java.util.List<Gap> disagreements(java.util.List<GameTree.Node> path, int limit) {
        java.util.List<Gap> out = new java.util.ArrayList<>();
        if (path == null) return out;
        for (int i = 0; i < path.size(); i++) {
            GameTree.Node n = path.get(i);
            if (n == null || (n.flag & GameTree.FLAG_BOOK) == 0) continue;
            if (n.engineDepth < 0) continue;
            if (Math.abs(n.score - n.engineCp) < GAP_CP) continue;
            out.add(new Gap(i + 1, n.san == null ? "" : n.san, n.score, n.engineCp));
        }
        out.sort((a, b) -> Integer.compare(Math.abs(b.diff()), Math.abs(a.diff())));
        return out.size() > limit ? new java.util.ArrayList<>(out.subList(0, Math.max(0, limit))) : out;
    }

    /**
     * 节点级分歧：这一手来自开局库（库分 bookCp），而引擎给出的分是 engineCp。
     *
     * @param engineDepth 引擎测过没有（-1 = 没测）
     */
    public static boolean diverges(int bookCp, int engineCp, int engineDepth) {
        return engineDepth >= 0 && Math.abs(bookCp - engineCp) >= GAP_CP;
    }
}
