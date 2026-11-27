package hsh.ou.zz;

import java.util.List;

/**
 * 失误的分期统计（纯逻辑，宿主机可测）。
 *
 * <p>用户看复盘时最想知道"这盘是开局就走坏了，还是残局撑不住"。把失误按手数分成三段：
 * 开局 ≤20 手、中局 21~60 手、残局 &gt;60 手（按半回合计，即 FEN 的 ply）。
 */
public final class PhaseStats {

    public static final int OPENING = 0;
    public static final int MIDDLE = 1;
    public static final int ENDING = 2;

    private PhaseStats() {
    }

    /** 手数落在哪一段。 */
    public static int phaseOf(int ply) {
        if (ply <= 20) return OPENING;
        if (ply <= 60) return MIDDLE;
        return ENDING;
    }

    /** 统计三段各有多少处失误。 */
    public static int[] count(List<Integer> plies) {
        int[] out = new int[3];
        if (plies == null) return out;
        for (Integer p : plies) {
            if (p == null) continue;
            out[phaseOf(p)]++;
        }
        return out;
    }

    /** `开局 1 · 中局 2 · 残局 0`；全为 0 时返回空串（报告里不必占一行）。 */
    public static String line(int[] counts) {
        if (counts == null) return "";
        int total = counts[OPENING] + counts[MIDDLE] + counts[ENDING];
        if (total == 0) return "";
        return String.format(java.util.Locale.US, "开局 %d · 中局 %d · 残局 %d",
                counts[OPENING], counts[MIDDLE], counts[ENDING]);
    }
}
