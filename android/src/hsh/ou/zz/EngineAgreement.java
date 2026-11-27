package hsh.ou.zz;

import java.util.List;

/**
 * 「走的是不是引擎首选」统计（纯逻辑，宿主机可测）。
 *
 * <p>分母只算**父局面确实被分析过**的手（`parent.engineBest != null`），否则会把"没测"
 * 当成"没走对"，指标就假了。这一点和节点小结、导航 `✔` 用的是同一口径。
 */
public final class EngineAgreement {

    /** 命中/可统计。 */
    public static final class Stat {
        public final int hits;
        public final int measured;

        Stat(int hits, int measured) {
            this.hits = hits;
            this.measured = measured;
        }

        public int percent() {
            return measured == 0 ? 0 : Math.round(hits * 100f / measured);
        }

        /** `6/9 手（67%）`；一次都没测过返回 `—`。 */
        public String text() {
            if (measured == 0) return "—（还没有分析数据）";
            return hits + "/" + measured + " 手（" + percent() + "%）";
        }
    }

    private EngineAgreement() {
    }

    public static Stat of(List<GameTree.Node> path) {
        int hits = 0;
        int measured = 0;
        if (path == null) return new Stat(0, 0);
        for (GameTree.Node n : path) {
            if (n == null || n.parent == null) continue;
            String best = n.parent.engineBest;
            if (best == null) continue;
            measured++;
            if (best.equals(Notation.packedToUci(n.packed))) hits++;
        }
        return new Stat(hits, measured);
    }
}
