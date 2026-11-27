package hsh.ou.zz;

/**
 * 「分析质量」三档预设（纯逻辑，宿主机可测）。
 *
 * <p>让用户不必自己去猜"该给多少时间、开几条线"——选一档就够。
 */
public final class QualityPreset {

    /** 快速 / 标准 / 精细（完整标签，设置页用）。 */
    public static final String[] LABELS = {"快速（2 秒·2 线）", "标准（5 秒·3 线）", "精细（12 秒·3 线）"};

    private QualityPreset() {
    }

    public static int stepMs(int level) {
        return level <= 0 ? 2000 : (level == 1 ? 5000 : 12000);
    }

    public static int lines(int level) {
        return level <= 0 ? 2 : 3;
    }

    /** 短标签：快速 / 标准 / 精细（面板标题用）。 */
    public static String shortLabel(int level) {
        return level <= 0 ? "快速" : (level == 1 ? "标准" : "精细");
    }

    /** 完整档位串：`快速（2 秒·2 线）`（报告头、分享文本用，写明参数才好复现）。 */
    public static String fullTag(int level) {
        int i = Math.max(0, Math.min(2, level));
        return LABELS[i];
    }

    public static String label(int level) {
        int i = Math.max(0, Math.min(2, level));
        return LABELS[i];
    }

    /** 从时长反推档位（设置里改过时长时，用来显示当前落在哪一档）。 */
    public static int guess(int stepMs) {
        if (stepMs <= 3000) return 0;
        if (stepMs <= 8000) return 1;
        return 2;
    }

    /**
     * 期望窗口半宽（cp）：快速档时间短，窗口收窄减少"打穿重搜"；精细档放宽，容忍分数漂移。
     */
    public static int aspiration(int level) {
        return level <= 0 ? 40 : (level == 1 ? 80 : 120);
    }
}
