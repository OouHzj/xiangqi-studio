package com.xiangqi.studio.shared.chaos;

/**
 * 乱走棋配置。不可变；用 {@link #builder(ChaosProfile)} 改单项。
 */
public final class ChaosConfig {

    private final boolean enabled;
    private final ChaosProfile profile;
    private final int topK;
    private final int maxLossCp;
    private final double temperature;
    private final double bestFloor;
    private final boolean guard;
    private final boolean dynamic;
    private final boolean openingBoost;
    private final boolean antiRepeat;
    private final long seed;

    private ChaosConfig(Builder b) {
        this.enabled = b.enabled;
        this.profile = b.profile;
        this.topK = clamp(b.topK, 1, 10);
        this.maxLossCp = clamp(b.maxLossCp, 0, 2000);
        this.temperature = clamp(b.temperature, 1.0d, 500.0d);
        this.bestFloor = clamp(b.bestFloor, 0.0d, 1.0d);
        this.guard = b.guard;
        this.dynamic = b.dynamic;
        this.openingBoost = b.openingBoost;
        this.antiRepeat = b.antiRepeat;
        this.seed = b.seed;
    }

    public static ChaosConfig preset(ChaosProfile profile) {
        return builder(profile).build();
    }

    public static Builder builder(ChaosProfile profile) {
        ChaosProfile p = profile == null ? ChaosProfile.BALANCED : profile;
        return new Builder(p);
    }

    public boolean enabled() {
        return enabled;
    }

    public ChaosProfile profile() {
        return profile;
    }

    public int topK() {
        return topK;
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

    public boolean dynamic() {
        return dynamic;
    }

    public boolean openingBoost() {
        return openingBoost;
    }

    public boolean antiRepeat() {
        return antiRepeat;
    }

    public long seed() {
        return seed;
    }

    public Builder toBuilder() {
        return new Builder(this);
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static double clamp(double v, double lo, double hi) {
        if (Double.isNaN(v)) {
            return lo;
        }
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static final class Builder {
        private boolean enabled = true;
        private ChaosProfile profile;
        private int topK = 3;
        private int maxLossCp;
        private double temperature;
        private double bestFloor;
        private boolean guard;
        private boolean dynamic = true;
        private boolean openingBoost = true;
        private boolean antiRepeat = true;
        private long seed = System.nanoTime();

        private Builder(ChaosProfile p) {
            this.profile = p;
            this.maxLossCp = p.maxLossCp();
            this.temperature = p.temperature();
            this.bestFloor = p.bestFloor();
            this.guard = p.guard();
        }

        private Builder(ChaosConfig c) {
            this.enabled = c.enabled;
            this.profile = c.profile;
            this.topK = c.topK;
            this.maxLossCp = c.maxLossCp;
            this.temperature = c.temperature;
            this.bestFloor = c.bestFloor;
            this.guard = c.guard;
            this.dynamic = c.dynamic;
            this.openingBoost = c.openingBoost;
            this.antiRepeat = c.antiRepeat;
            this.seed = c.seed;
        }

        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder profile(ChaosProfile profile) {
            this.profile = profile;
            return this;
        }

        public Builder topK(int topK) {
            this.topK = topK;
            return this;
        }

        public Builder maxLossCp(int maxLossCp) {
            this.maxLossCp = maxLossCp;
            return this;
        }

        public Builder temperature(double temperature) {
            this.temperature = temperature;
            return this;
        }

        public Builder bestFloor(double bestFloor) {
            this.bestFloor = bestFloor;
            return this;
        }

        public Builder guard(boolean guard) {
            this.guard = guard;
            return this;
        }

        public Builder dynamic(boolean dynamic) {
            this.dynamic = dynamic;
            return this;
        }

        public Builder openingBoost(boolean openingBoost) {
            this.openingBoost = openingBoost;
            return this;
        }

        public Builder antiRepeat(boolean antiRepeat) {
            this.antiRepeat = antiRepeat;
            return this;
        }

        public Builder seed(long seed) {
            this.seed = seed;
            return this;
        }

        public ChaosConfig build() {
            return new ChaosConfig(this);
        }
    }
}
