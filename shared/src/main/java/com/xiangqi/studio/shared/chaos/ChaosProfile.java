package com.xiangqi.studio.shared.chaos;

/**
 * 乱走棋人格预设。数值是起点，最终以自对弈标定校准。
 */
public enum ChaosProfile {

    /** 几乎正着，偶尔次优。 */
    STEADY("steady", 20, 12.0d, 0.88d, true),

    /** 默认：明显不重复，但不送。 */
    BALANCED("balanced", 40, 22.0d, 0.75d, true),

    /** 常走第二/第三，仍过滤送杀；guard 关闭。 */
    WILD("wild", 90, 45.0d, 0.50d, false),

    /** 偏好将军/吃子/复杂局面。 */
    ASSASSIN("assassin", 45, 25.0d, 0.65d, true),

    /** 偏好兑子/稳守，落后时更保守。 */
    FORTRESS("fortress", 30, 15.0d, 0.80d, true),

    /** 手调。 */
    CUSTOM("custom", 40, 22.0d, 0.75d, true);

    private final String id;
    private final int maxLossCp;
    private final double temperature;
    private final double bestFloor;
    private final boolean guard;

    ChaosProfile(String id, int maxLossCp, double temperature, double bestFloor, boolean guard) {
        this.id = id;
        this.maxLossCp = maxLossCp;
        this.temperature = temperature;
        this.bestFloor = bestFloor;
        this.guard = guard;
    }

    public String id() {
        return id;
    }

    public int maxLossCp() {
        return maxLossCp;
    }

    public double temperature() {
        return temperature;
    }

    public double bestFloor() {
        return bestFloor;
    }

    public boolean guard() {
        return guard;
    }

    public static ChaosProfile fromId(String id) {
        if (id != null) {
            for (ChaosProfile p : values()) {
                if (p.id.equalsIgnoreCase(id)) {
                    return p;
                }
            }
        }
        return BALANCED;
    }
}
