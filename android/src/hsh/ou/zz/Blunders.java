package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 从逐手评分里挑出双方各自的失误（纯逻辑，宿主机可测）。
 *
 * <p>为什么单独成类：这段归属逻辑以前写在 Activity 里，且<b>两边都记一遍</b>，
 * 导致"红方最大失误"里混进黑方的棋（真机上出现过 `红方最大失误：第 4 步 砲7进4`）。
 * 规则其实很简单：第 1/3/5… 手是红方，第 2/4/6… 手是黑方，谁走的就记谁。
 */
public final class Blunders {

    /** 一处失误。 */
    public static final class Hit {
        public final int ply;      // 第几手（1 开始）
        public final boolean red;  // 是红方走的吗
        public final int dropCp;   // 走子方视角掉了多少（正数）

        Hit(int ply, boolean red, int dropCp) {
            this.ply = ply;
            this.red = red;
            this.dropCp = dropCp;
        }

        @Override
        public String toString() {
            return "第 " + ply + " 手 " + (red ? "红" : "黑") + " 掉 " + dropCp + "cp";
        }
    }

    private Blunders() {
    }

    /**
     * @param byPly     下标 = 手数，值 = **红方视角** 的评分（缺失传 {@link Trend#MISSING}）
     * @param threshold 掉分超过多少才算失误（cp）
     * @param limit     每边最多返回几条（按掉分从大到小）
     */
    public static List<Hit> top(int[] byPly, int threshold, int limit) {
        List<Hit> red = new ArrayList<>();
        List<Hit> black = new ArrayList<>();
        if (byPly != null) {
            for (int ply = 1; ply < byPly.length; ply++) {
                int a = byPly[ply - 1];
                int b = byPly[ply];
                if (a == Trend.MISSING || b == Trend.MISSING) continue;
                boolean redMoved = ply % 2 == 1;
                int drop = redMoved ? (a - b) : (b - a);
                if (drop <= threshold) continue;
                (redMoved ? red : black).add(new Hit(ply, redMoved, drop));
            }
        }
        red.sort((x, y) -> Integer.compare(y.dropCp, x.dropCp));
        black.sort((x, y) -> Integer.compare(y.dropCp, x.dropCp));
        List<Hit> out = new ArrayList<>();
        out.addAll(trim(red, limit));
        out.addAll(trim(black, limit));
        return out;
    }

    /** 只取红方的失误（报告里分开显示用）。 */
    public static List<Hit> redOf(List<Hit> all) {
        return filter(all, true);
    }

    /** 只取黑方的失误。 */
    public static List<Hit> blackOf(List<Hit> all) {
        return filter(all, false);
    }

    private static List<Hit> filter(List<Hit> all, boolean red) {
        List<Hit> out = new ArrayList<>();
        if (all == null) return out;
        for (Hit h : all) if (h.red == red) out.add(h);
        return out;
    }

    private static List<Hit> trim(List<Hit> list, int limit) {
        if (limit <= 0 || list.size() <= limit) return list;
        return new ArrayList<>(list.subList(0, limit));
    }
}
