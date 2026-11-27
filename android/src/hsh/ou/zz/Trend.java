package hsh.ou.zz;

/**
 * 把评分曲线折成文字（纯逻辑，宿主机可测）。
 *
 * <p>只做两件事：把逐手评分按窗口取平均（看走势），再找出跨度超过阈值的相邻窗口（看转折）。
 * 缺失的评分（没开连续分析时很常见）一律跳过，不会当成 0 分把曲线拉平。
 */
public final class Trend {

    /** 缺失评分。用 Integer.MIN_VALUE 而不是 0：0 是"均势"，和"没测"完全两回事。 */
    public static final int MISSING = Integer.MIN_VALUE;

    /** 曲线上的分数跟随当前变着。保留缺口，手数下标与落子位置一一对应。 */
    public static int[] scores(java.util.List<GameTree.Node> nodes) {
        int[] values = new int[nodes.size()];
        for (int i = 0; i < values.length; i++) {
            GameTree.Node node = nodes.get(i);
            values[i] = node.engineDepth >= EvalBook.MIN_DEPTH ? node.engineCp : MISSING;
        }
        return values;
    }

    public static int worstDrop(int[] values) {
        int worst = -1, maxDrop = 60;
        for (int i = 1; i < values.length; i++) {
            if (values[i - 1] == MISSING || values[i] == MISSING) continue;
            int drop = values[i - 1] - values[i];
            if (drop > maxDrop) {
                maxDrop = drop;
                worst = i;
            }
        }
        return worst;
    }

    private Trend() {
    }

    /**
     * 按窗口取平均分（红方视角 cp）。
     *
     * @param byPly 下标 = 手数，值 = 该手评分（{@link #MISSING} 表示没测）
     * @return 每个窗口一个平均分；整段都没测的窗口为 {@link #MISSING}
     */
    public static int[] buckets(int[] byPly, int window) {
        int w = Math.max(1, window);
        int n = byPly == null ? 0 : byPly.length;
        if (n == 0) return new int[0];
        int count = (n + w - 1) / w;
        int[] out = new int[count];
        for (int b = 0; b < count; b++) {
            long sum = 0;
            int hits = 0;
            for (int i = b * w; i < Math.min(n, (b + 1) * w); i++) {
                if (byPly[i] == MISSING) continue;
                sum += byPly[i];
                hits++;
            }
            out[b] = hits == 0 ? MISSING : (int) (sum / hits);
        }
        return out;
    }

    /**
     * 一段人话：走势 + 关键转折。
     *
     * @param window 每几手一段
     * @param turnCp 相邻两段平均分差超过多少算"转折"
     */
    /** `1-5 手` 这种区间标签，宽度固定：`11-15` 与 `1-5` 混排时后面才不会错位。 */
    public static String label(int bucket, int w) {
        return String.format(java.util.Locale.US, "%2d-%-2d 手", bucket * w + 1, (bucket + 1) * w);
    }

    public static String describe(int[] byPly, int window, int turnCp) {
        int w = Math.max(1, window);
        int[] buckets = buckets(byPly, w);
        int measured = 0;
        for (int v : buckets) if (v != MISSING) measured++;
        if (measured == 0) return "";

        StringBuilder sb = new StringBuilder("走势：");
        int shown = 0;
        for (int b = 0; b < buckets.length; b++) {
            if (buckets[b] == MISSING) continue;
            if (shown >= 6) {
                sb.append(" · …");
                break;
            }
            if (shown > 0) sb.append(" · ");
            sb.append(label(b, w)).append(' ').append(cp(buckets[b]));
            shown++;
        }

        // 转折：相邻两段都测过、且跨度够大
        int turns = 0;
        for (int b = 1; b < buckets.length && turns < 2; b++) {
            if (buckets[b] == MISSING || buckets[b - 1] == MISSING) continue;
            int delta = buckets[b] - buckets[b - 1];
            if (Math.abs(delta) < turnCp) continue;
            sb.append(turns == 0 ? "\n关键转折：" : "；")
                    .append("第 ").append(b * w + 1).append(" 手起 ")
                    .append(cp(buckets[b - 1])).append(" → ").append(cp(buckets[b]));
            turns++;
        }
        return sb.toString();
    }

    static String cp(int v) {
        return Units.text(v);   // 第 838 轮：与候选行同尺（500cp=1 分）
    }
}
