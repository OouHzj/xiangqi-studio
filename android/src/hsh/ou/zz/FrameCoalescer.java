package hsh.ou.zz;

/**
 * 帧合并器：窗口内的多帧只保留**最新一帧**，到点再补画一次（纯逻辑，宿主机可测）。
 *
 * <p>为什么不是简单节流：真机上踩过坑——引擎在开局 0.1 秒就跑完深度 8，24 条 info
 * 全落在同一个 120ms 窗口里，而"直接丢帧"的节流把整段搜索结果扔了，面板永远停在第一帧
 * （深度 1），看起来像卡死。正确做法是**合并**：窗口内记下最新帧，窗口结束补画。
 */
public final class FrameCoalescer<T> {

    private final long windowMs;
    private long lastPaintMs = Long.MIN_VALUE / 2;
    private T pending;
    private boolean flushScheduled;

    public FrameCoalescer(long windowMs) {
        this.windowMs = Math.max(0, windowMs);
    }

    /**
     * 交来一帧。
     *
     * @param frame 最新内容
     * @param now   当前时间（毫秒）
     * @return true 表示现在就画这一帧；false 表示已并入待画帧
     */
    public synchronized boolean offer(T frame, long now) {
        if (now - lastPaintMs >= windowMs) {
            lastPaintMs = now;
            pending = null;
            flushScheduled = false;
            return true;
        }
        pending = frame;
        return false;
    }

    /** 是否需要安排一次补画（窗口内已经攒了东西且还没安排过）。 */
    public synchronized boolean needsFlush() {
        if (pending == null || flushScheduled) return false;
        flushScheduled = true;
        return true;
    }

    /** 距补画还有多久（毫秒）；已可补画返回 0。 */
    public synchronized long flushDelayMs(long now) {
        long left = windowMs - (now - lastPaintMs);
        return left <= 0 ? 0 : left;
    }

    /** 取走待画帧（没有则 null），并把它记成"刚画过"。 */
    public synchronized T poll(long now) {
        T f = pending;
        pending = null;
        flushScheduled = false;
        if (f != null) lastPaintMs = now;
        return f;
    }

    /** 窗口内是否还有没画的帧。 */
    public synchronized boolean hasPending() {
        return pending != null;
    }
}
