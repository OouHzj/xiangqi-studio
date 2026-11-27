package hsh.ou.zz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 开局库"数据可疑项"审计（纯逻辑，宿主机可测）。
 *
 * <p>库里 `rate` 是**红方胜率**、`score` 是**红方分数**，都是局面属性。子节点与父节点之间
 * 出现"胜率跳 >15 个百分点 **且** 分数跳 >1.00"时，很可能是其中一条写错了
 * （单位写错、复制粘贴串行、或者凭印象填数）。这里只**列出来给人复核**，绝不自动改数据。
 */
public final class BookAudit {

    /** 一处可疑跳变。 */
    public static final class Jump {
        public final int parentId;
        public final int childId;
        public final String childName;
        public final float parentRate;
        public final float childRate;
        public final float parentScore;
        public final float childScore;

        Jump(OpeningBook.Entry p, OpeningBook.Entry c) {
            this.parentId = p == null ? 0 : p.id;
            this.childId = c.id;
            this.childName = c.name == null ? c.uci : c.name;
            this.parentRate = p == null ? 0f : p.rate;
            this.parentScore = p == null ? 0f : p.score;
            this.childRate = c.rate;
            this.childScore = c.score;
        }

        public float rateGap() {
            return Math.abs(childRate - parentRate);
        }

        public float scoreGap() {
            return Math.abs(childScore - parentScore);
        }

        @Override
        public String toString() {
            return String.format(java.util.Locale.US,
                    "id %d → %d %s：胜率 %.1f%%→%.1f%%（Δ%.1f），分数 %+.2f→%+.2f（Δ%.2f）",
                    parentId, childId, childName, parentRate, childRate, rateGap(),
                    parentScore, childScore, scoreGap());
        }
    }

    private BookAudit() {
    }

    /**
     * @param rateGapPct 胜率差阈值（百分点）
     * @param scoreGap   分数差阈值（与 score 同单位）
     */
    public static List<Jump> jumps(List<OpeningBook.Entry> entries, float rateGapPct, float scoreGap) {
        List<Jump> out = new ArrayList<>();
        if (entries == null) return out;
        Map<Integer, OpeningBook.Entry> byId = new HashMap<>();
        for (OpeningBook.Entry e : entries) {
            if (e != null) byId.put(e.id, e);
        }
        for (OpeningBook.Entry c : entries) {
            if (c == null || c.parent == 0) continue;
            OpeningBook.Entry p = byId.get(c.parent);
            if (p == null) continue;
            Jump j = new Jump(p, c);
            if (j.rateGap() >= rateGapPct && j.scoreGap() >= scoreGap) out.add(j);
        }
        out.sort((a, b) -> Float.compare(b.scoreGap(), a.scoreGap()));
        return out;
    }
}
