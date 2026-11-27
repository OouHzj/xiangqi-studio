package hsh.ou.zz;

/**
 * 复盘报告的"数据缺口"提示（纯逻辑，宿主机可测）。
 *
 * <p>报告里写"没发现明显失误"有两种完全不同的情况：真的下得干净，或者**根本没评分**。
 * 不说清楚，用户会以为前者。另外"快速档"本来就是只搜 2 秒，深度浅是预期的，
 * 这时该解释原因，而不是一律喊"数据不足"。
 */
public final class ReportGaps {

    /** 分析覆盖率低于这个比例就提示补数据。 */
    public static final int MIN_COVERAGE = 60;

    private ReportGaps() {
    }

    /** `3/8（38%）`：命中率的统一写法，库里 0 命中时也写清分母。 */
    public static String hitRate(int hit, int total) {
        if (total <= 0) return "0/0";
        return hit + "/" + total + "（" + (hit * 100 / total) + "%）";
    }

    public static String note(int plies, int evaluated) {
        return note(plies, evaluated, 1);
    }

    /**
     * @param quality 质量档位（0 快速 / 1 标准 / 2 精细）
     */
    public static String note(int plies, int evaluated, int quality) {
        if (plies <= 0) return "";
        int pct = evaluated * 100 / plies;
        if (pct >= MIN_COVERAGE) return "";
        if (quality <= 0) {
            return "当前为快速档（2 秒/步），只有 " + evaluated + "/" + plies + " 手有评分（" + pct
                    + "%）属正常；想更准可在设置里切到「标准」或「精细」。";
        }
        return "数据不足：只有 " + evaluated + "/" + plies + " 手有引擎评分（" + pct
                + "%），下面的失误与走势仅供参考；开「连续分析」再走一遍会更准。";
    }
}
