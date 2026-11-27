package com.xiangqi.studio.shared.chaos;

import java.util.List;

/**
 * 把 {@link ChaosSelector} 接到引擎 bestmove 上：候选 + 上下文 -> 最终着法。
 *
 * <p>纯 Java，桌面与安卓共用。合法性过滤由 {@link ChaosContext#legalMoves()} 完成；
 * guard 是选择器里的保守损失上限（见 {@link ChaosSelector}），不需要额外引擎搜索。
 */
public final class ChaosMovePicker {

    private volatile ChaosConfig config;
    private volatile ChaosSelector selector;
    private volatile ChaosContext context;
    private volatile ChaosDecision lastDecision;
    private final ChaosStats stats = new ChaosStats();

    public ChaosMovePicker(ChaosConfig config) {
        setConfig(config);
    }

    public synchronized void setConfig(ChaosConfig config) {
        this.config = config;
        this.selector = config == null || !config.enabled() ? null : new ChaosSelector(config);
        if (config == null) {
            this.lastDecision = null;
        }
    }

    public void setContext(ChaosContext context) {
        this.context = context;
    }

    public boolean enabled() {
        return selector != null;
    }

    public ChaosConfig config() {
        return config;
    }

    public ChaosContext context() {
        return context;
    }

    public ChaosDecision lastDecision() {
        return lastDecision;
    }

    public ChaosStats stats() {
        return stats;
    }

    public synchronized void resetStats() {
        stats.reset();
    }

    /**
     * @param candidates 引擎最后一轮 MultiPV 候选
     * @param fallback   引擎 bestmove（候选为空/无合法候选/未启用时使用）
     */
    public synchronized String pick(List<Candidate> candidates, String fallback) {
        if (selector == null) {
            return fallback;
        }
        ChaosDecision decision = selector.choose(candidates, context);
        lastDecision = decision;
        if (!decision.hasMove()) {
            return fallback;
        }
        stats.record(decision);
        return decision.chosen().uci();
    }

    /** guard 拒绝非最优后的回退。 */
    public synchronized String pickBest(List<Candidate> candidates, String fallback) {
        if (selector == null || candidates == null || candidates.isEmpty()) {
            return fallback;
        }
        ChaosDecision decision = selector.chooseBest(candidates, "guard-fallback");
        lastDecision = decision;
        stats.recordGuardFallback();
        return decision.hasMove() ? decision.chosen().uci() : fallback;
    }
}
