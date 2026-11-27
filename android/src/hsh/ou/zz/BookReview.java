package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 开局阶段"有没有按库里的首选走"的对照（纯逻辑，宿主机可测）。
 *
 * <p>只统计还在谱内的手：一旦某一步库里没有，就认为已经脱谱，后面的不再评判——
 * 开局库只对开局负责，脱谱之后该由引擎评分说话。
 */
public final class BookReview {

    private BookReview() {
    }

    /** 一处偏离：实际走的 vs 库里胜率最高的那一手。 */
    public static final class Deviation {
        public final int ply;          // 第几手（1 开始）
        public final String played;    // 实际着法（UCI）
        public final String best;      // 库内首选（UCI）
        public final float rateGap;    // 首选胜率 - 实际胜率（百分点，正数表示走了次选）

        Deviation(int ply, String played, String best, float rateGap) {
            this.ply = ply;
            this.played = played;
            this.best = best;
            this.rateGap = rateGap;
        }

        @Override
        public String toString() {
            return "第 " + ply + " 手 " + played + "（首选 " + best + "，胜率差 "
                    + String.format(java.util.Locale.US, "%.1f", rateGap) + "%）";
        }
    }

    /**
     * @param path 从根到当前的 UCI 着法串
     * @return 按手数升序的偏离列表；脱谱之后不再统计
     */
    public static List<Deviation> deviations(List<String> path, OpeningBook book) {
        List<Deviation> out = new ArrayList<>();
        if (book == null || path == null || path.isEmpty()) return out;
        List<String> prefix = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            List<String> matched = new ArrayList<>();
            int node = book.descend(prefix, matched);
            List<OpeningBook.Entry> kids = book.at(node);
            if (kids == null || kids.isEmpty()) break;      // 脱谱：后面的不评
            OpeningBook.Entry best = null;
            OpeningBook.Entry played = null;
            for (OpeningBook.Entry e : kids) {
                if (best == null || e.rate > best.rate) best = e;
                if (e.uci.equals(path.get(i))) played = e;
            }
            if (played == null) break;                       // 这一步库里没有 → 已脱谱
            if (best != null && !best.uci.equals(played.uci)) {
                out.add(new Deviation(i + 1, played.uci, best.uci, best.rate - played.rate));
            }
            prefix.add(path.get(i));
        }
        return out;
    }
}
