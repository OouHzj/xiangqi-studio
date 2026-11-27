package hsh.ou.zz;

/**
 * 每手评分的小仓库（纯逻辑，宿主机可测）。
 *
 * <p>为什么不是简单的 Map&lt;ply, cp&gt;：一个局面上引擎会输出很多次 info——
 * 主搜索每加深一层一条，两段式乱走棋还会再补一轮"短搜索"。如果无脑覆盖，
 * 一条 0.8 秒的浅搜索结果会把 5 秒的深结果冲掉，评分曲线上就出现莫名其妙的孤峰
 * （真机上见过 +3.70 的单点，而当时局面只有 +0.04）。
 *
 * <p>规则：**只接受不比已有结果更浅的评分**，并且丢掉层数太低的噪声。
 */
public final class EvalBook {

    /** 低于这个层数的评分一律不收：开局前几层抖动大，收进去只会污染曲线。 */
    public static final int MIN_DEPTH = 3;

    private final int[] cp;
    private final int[] depth;

    public EvalBook() {
        this(1024);
    }

    public EvalBook(int capacity) {
        int n = Math.max(16, capacity);
        cp = new int[n];
        depth = new int[n];
        java.util.Arrays.fill(depth, -1);
    }

    /** 这一手有没有评分。 */
    public boolean has(int ply) {
        return ply >= 0 && ply < depth.length && depth[ply] >= 0;
    }

    /** 取评分（红方视角 cp）；没有返回 def。 */
    public int get(int ply, int def) {
        return has(ply) ? cp[ply] : def;
    }

    /** 该手已记录的层数；没记录返回 -1。 */
    public int depthOf(int ply) {
        return ply >= 0 && ply < depth.length ? depth[ply] : -1;
    }

    /**
     * 尝试记录一条评分。
     *
     * @return 真的写进去了返回 true；层数太低或不如已有结果深，返回 false
     */
    public boolean offer(int ply, int lineDepth, int scoreCp) {
        if (ply < 0 || ply >= cp.length) return false;
        if (lineDepth < MIN_DEPTH) return false;
        if (depth[ply] >= 0 && lineDepth < depth[ply]) return false;
        depth[ply] = lineDepth;
        cp[ply] = scoreCp;
        return true;
    }

    /** 清空（新局/载入棋谱时用）。 */
    public void reset() {
        java.util.Arrays.fill(depth, -1);
        java.util.Arrays.fill(cp, 0);
    }

    /** 已记录的评分数。 */
    public int size() {
        int n = 0;
        for (int d : depth) if (d >= 0) n++;
        return n;
    }
}
