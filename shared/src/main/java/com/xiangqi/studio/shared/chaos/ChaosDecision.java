package com.xiangqi.studio.shared.chaos;

/**
 * 选择结果。{@link #hasMove()} 为 false 时表示没有候选（平台应回退到引擎 bestmove）。
 */
public final class ChaosDecision {

    private final Candidate chosen;
    private final int rank;
    private final int lossCp;
    private final String reason;
    private final boolean guardSuggested;
    private final double temperature;
    private final int considered;

    private ChaosDecision(Candidate chosen, int rank, int lossCp, String reason,
                          boolean guardSuggested, double temperature, int considered) {
        this.chosen = chosen;
        this.rank = rank;
        this.lossCp = lossCp;
        this.reason = reason;
        this.guardSuggested = guardSuggested;
        this.temperature = temperature;
        this.considered = considered;
    }

    public static ChaosDecision none(String reason) {
        return new ChaosDecision(null, 0, 0, reason, false, 0.0d, 0);
    }

    public static ChaosDecision best(Candidate best, String reason) {
        if (best == null) {
            return none(reason);
        }
        return new ChaosDecision(best, best.rank(), 0, reason, false, 0.0d, 1);
    }

    public static ChaosDecision of(Candidate chosen, int lossCp, String reason,
                                   boolean guardSuggested, double temperature, int considered) {
        if (chosen == null) {
            return none(reason);
        }
        return new ChaosDecision(chosen, chosen.rank(), Math.max(0, lossCp), reason,
                guardSuggested, temperature, considered);
    }

    public boolean hasMove() {
        return chosen != null;
    }

    public Candidate chosen() {
        return chosen;
    }

    public int rank() {
        return rank;
    }

    public int lossCp() {
        return lossCp;
    }

    public String reason() {
        return reason;
    }

    public boolean guardSuggested() {
        return guardSuggested;
    }

    public double temperature() {
        return temperature;
    }

    public int considered() {
        return considered;
    }

    public String describe() {
        if (!hasMove()) {
            return "no-move(" + reason + ")";
        }
        return chosen.uci() + " rank=" + rank + " loss=" + lossCp + "cp"
                + " reason=" + reason + (guardSuggested ? " guard" : "")
                + " T=" + String.format(java.util.Locale.US, "%.1f", temperature)
                + " n=" + considered;
    }

    @Override
    public String toString() {
        return describe();
    }
}
