package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 候选行的纯逻辑部分（不碰 Android 视图，方便 hosttest 直接验）。
 *
 * <p>第 888 轮起因「并列最优/次优」的需求抽出来：
 * <ul>
 *   <li>{@link #stableByScore} —— 按分数降序**稳定**排序：同分的两条保持引擎给的先后，
 *       不会因为排序把"引擎认为的首选"打乱；</li>
 *   <li>{@link #bestTieCount} —— 与第一名同分的条数（含第一名自己），用来在标题上标「并列 N」；</li>
 *   <li>{@link #padCount} —— 不足 3 条时还要补几条占位行（补的行分数位显示「—」）。</li>
 * </ul>
 */
public final class Cand {

    private Cand() {
    }

    /** MultiPV ranks arrive one at a time and can swap moves mid-iteration. */
    public static final class Frames {
        private final java.util.SortedMap<Integer, Engine.Line> slots = new java.util.TreeMap<>();
        private List<Engine.Line> published = new ArrayList<>();

        public List<Engine.Line> accept(Engine.Line line) {
            slots.put(line.multipv, line);
            List<Engine.Line> next = rankedMoves(new ArrayList<>(slots.values()));
            // A search can stop between two rank updates. Keep its last complete selection.
            if (next.size() >= published.size()) published = next;
            return published;
        }

        public void clear() {
            slots.clear();
            published = new ArrayList<>();
        }
    }

    /** 按分数稳定排序，按首着保留最优的真实候选。空主变没有可展示的着法。 */
    public static List<Engine.Line> rankedMoves(List<Engine.Line> lines) {
        List<Engine.Line> scored = new ArrayList<>();
        if (lines != null) {
            for (Engine.Line line : lines) {
                if (line != null && line.depth > 0 && line.pv != null && !line.pv.isEmpty()
                        && line.pv.get(0) != null && !line.pv.get(0).isEmpty()) scored.add(line);
            }
        }
        List<Engine.Line> ranked = stableByScore(scored);
        java.util.Set<String> seen = new java.util.HashSet<>();
        ranked.removeIf(line -> !seen.add(line.pv.get(0)));
        return ranked;
    }

    /** 按分数降序的**稳定**排序；分数相同者保持原有先后（模拟引擎 MultiPV 的顺序）。 */
    public static List<Engine.Line> stableByScore(List<Engine.Line> in) {
        List<Engine.Line> out = new ArrayList<>(in == null ? new ArrayList<Engine.Line>() : in);
        // 手写插入排序，保证"同分不打乱"，也避免 Arrays.sort 对对象的额外开销
        for (int i = 1; i < out.size(); i++) {
            Engine.Line cur = out.get(i);
            int j = i - 1;
            while (j >= 0 && out.get(j).score < cur.score) {
                out.set(j + 1, out.get(j));
                j--;
            }
            out.set(j + 1, cur);
        }
        return out;
    }

    /** 与第一名同分的条数（含第一名）。空列表返回 0。 */
    public static int bestTieCount(List<Engine.Line> lines) {
        if (lines == null || lines.isEmpty()) return 0;
        int best = lines.get(0).score;
        int n = 0;
        for (Engine.Line l : lines) if (l.score == best) n++;
        return n;
    }

    /**
     * 与第一名同分的**已分析**条数（含第一名）：只统计 depth &gt; 0 的线。
     *
     * <p>第 889 轮修：补位行（depth=0、score=0）本来就都是 0 分，
     * 若一起统计会把"3 条占位"误报成"并列 3"（真机上已复现）。
     */
    public static int bestTieCountScored(List<Engine.Line> lines) {
        int best = Integer.MIN_VALUE;
        int n = 0;
        for (Engine.Line l : lines) {
            if (l.depth <= 0) continue;
            if (l.score > best) {
                best = l.score;
                n = 1;
            } else if (l.score == best) {
                n++;
            }
        }
        return n;
    }

    /**
     * 标题里要追加的"并列"片段：有真并列（depth &gt; 0 且同分）时返回 {@code " · 并列 N"}，
     * 否则返回空串。第 890 轮从 `Panels` 搬过来，好让单元测试直接断言**显示文本**。
     */
    public static String tieLabel(List<Engine.Line> lines) {
        int n = bestTieCountScored(lines);
        return n > 1 ? " · 并列 " + n : "";
    }

    /** 不足 want 条时还需要补的占位数。 */
    public static int padCount(int have, int want) {
        return Math.max(0, want - Math.max(0, have));
    }
}
