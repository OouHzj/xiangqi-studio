package hsh.ou.zz;

/**
 * 分阶段耗时的展示文字（纯逻辑，宿主机可测）。
 *
 * <p>主搜索与二次候选各花了多久——多线分析比单线贵多少，用户看一眼就知道。
 */
public final class PhaseText {

    private PhaseText() {
    }

    /** `主 1.2s` / `主 1.2s · 次 0.8s`；两段都没有返回空串。 */
    public static String of(long mainMs, long secondMs) {
        StringBuilder sb = new StringBuilder();
        if (mainMs > 0) sb.append(fmt("主", mainMs));
        if (secondMs > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(fmt("次", secondMs));
        }
        return sb.toString();
    }

    /** `3.2s`：搜索进行中的已耗时。 */
    public static String elapsed(long ms) {
        return String.format(java.util.Locale.US, "%.1fs", Math.max(0, ms) / 1000f);
    }

    /**
     * 阶段提示：主搜索期间只有 1 条候选，得说清"这是正常的"。
     *
     * @param secondMs 二次候选已耗时（0 = 还在主搜索）
     */
    public static String stageHint(long secondMs) {
        return secondMs > 0 ? "（候选已补齐）" : "（主搜索中，候选稍后补）";
    }

    private static String fmt(String label, long ms) {
        return String.format(java.util.Locale.US, "%s %.1fs", label, ms / 1000f);
    }
}
