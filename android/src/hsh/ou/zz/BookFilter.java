package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 开局库条目筛选（纯逻辑，宿主机可测）。
 *
 * <p>库里 37% 是胜率 <30% 的试探性分支。勾了「只看推荐」就把它们滤掉——
 * 但**全滤光时不能返回空**：那样用户会以为库坏了，所以退化成"保留得分最高的那条"。
 */
public final class BookFilter {

    private BookFilter() {
    }

    public static List<OpeningBook.Entry> onlyStrong(List<OpeningBook.Entry> entries) {
        List<OpeningBook.Entry> out = new ArrayList<>();
        if (entries == null) return out;
        for (OpeningBook.Entry e : entries) {
            if (e != null && !OpeningBook.isWeak(e.rate)) out.add(e);
        }
        if (!out.isEmpty() || entries.isEmpty()) return out;

        // 一个强分支都没有：保留得分最高的那条，并标出来（否则面板会空着）
        OpeningBook.Entry best = null;
        for (OpeningBook.Entry e : entries) {
            if (e == null) continue;
            if (best == null || e.score > best.score) best = e;
        }
        if (best != null) out.add(best);
        return out;
    }
}
