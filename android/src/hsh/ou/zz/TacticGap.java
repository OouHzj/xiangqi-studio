package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 战术落差：搜索评分掉了很多，静态评估却没怎么变 —— 说明这一步看漏了战术（不是白丢子）。
 *
 * <p>复盘里单列这个指标，比单纯按"掉分多少"排序更有指向性：
 * 掉 10 分但静态也掉了 9 分，那叫"明显亏子"；掉 10 分而静态只动 0.3 分，那叫"漏算"。
 */
public final class TacticGap {

    /** 一手棋的落差。 */
    public static final class Hit {
        public final int ply;
        public final int dropCp;     // 走子方视角，搜索掉分（正数）
        public final int staticCp;   // 走子方视角，静态变化（正数=变好）
        public final int gapCp;      // drop - static

        Hit(int ply, int dropCp, int staticCp) {
            this.ply = ply;
            this.dropCp = dropCp;
            this.staticCp = staticCp;
            this.gapCp = dropCp - staticCp;
        }

        @Override
        public String toString() {
            return "第 " + ply + " 手（搜索掉 " + fmt(dropCp) + "，静态 " + sign(staticCp) + "）";
        }
    }

    private TacticGap() {
    }

    /**
     * 挑出落差最大的几手。
     *
     * @param dropMover   每手"走子方视角"的掉分（缺失传 {@link Trend#MISSING}）
     * @param staticMover 每手"走子方视角"的静态变化
     * @param minGapCp    落差门槛（低于它不认为漏算）
     */
    public static List<Hit> worst(int[] dropMover, int[] staticMover, int minGapCp, int limit) {
        List<Hit> out = new ArrayList<>();
        if (dropMover == null || dropMover.length == 0) return out;
        for (int ply = 1; ply < dropMover.length; ply++) {
            int drop = dropMover[ply];
            if (drop == Trend.MISSING || drop <= 0) continue;
            int st = staticMover != null && ply < staticMover.length ? staticMover[ply] : 0;
            if (st == Trend.MISSING) st = 0;
            int gap = drop - st;
            if (gap < minGapCp) continue;
            out.add(new Hit(ply, drop, st));
        }
        out.sort((a, b) -> Integer.compare(b.gapCp, a.gapCp));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    static String fmt(int cp) {
        return Units.mag(Math.abs(cp));   // 第 838 轮：与候选行同尺
    }

    static String sign(int cp) {
        return Units.text(cp);            // 第 838 轮：与候选行同尺
    }
}
