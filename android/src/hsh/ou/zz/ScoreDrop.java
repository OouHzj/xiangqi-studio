package hsh.ou.zz;

/**
 * 单手掉分（纯逻辑，宿主机可测）。
 *
 * <p>导航里每手都能看到"这步比上一步掉了多少"——不用打开复盘报告才知道哪步亏了。
 * 分数统一用红方视角（与面板、报告一致）。
 */
public final class ScoreDrop {

    /** 小于这个掉分不显示（避免满屏小数字）。 */
    public static final int MIN_CP = 30;

    private ScoreDrop() {
    }

    /**
     * @param beforeCp 走这步之前的红方视角分数
     * @param afterCp  走这步之后（对手还没走）的红方视角分数
     * @return `（掉 1.20）` 这种文字；没数据或掉分太小返回空串
     */
    public static String text(int beforeCp, int afterCp) {
        if (beforeCp == Trend.MISSING || afterCp == Trend.MISSING) return "";
        int drop = beforeCp - afterCp;
        if (drop < MIN_CP) return "";
        return String.format(java.util.Locale.US, "（掉 %.2f）", drop / 100f);
    }

    /** 是否有值得提的掉分（供 UI 决定要不要标红）。 */
    public static boolean notable(int beforeCp, int afterCp) {
        return !text(beforeCp, afterCp).isEmpty();
    }
}
