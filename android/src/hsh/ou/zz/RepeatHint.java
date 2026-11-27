package hsh.ou.zz;

/**
 * 「这次分析大半是缓存」的判定（纯逻辑，宿主机可测）。
 *
 * <p>同一局面连续分析时，置换表里已经有结果，搜索节点会明显低于上一次——
 * 用户看到分数没变，容易以为"引擎没在算"。这里给一个明确判据，界面据此提示。
 */
public final class RepeatHint {

    /** 低于上一次的 40% 就算"大半命中缓存"。 */
    public static final double RATIO = 0.4d;

    private RepeatHint() {
    }

    public static boolean shouldHint(long prevNodes, long curNodes) {
        if (prevNodes <= 0 || curNodes <= 0) return false;   // 没有可比数据就别提示
        return curNodes < prevNodes * RATIO;
    }

    public static String text() {
        return "这次分析与上次基本相同（多为缓存命中）";
    }
}
