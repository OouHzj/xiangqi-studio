package com.xiangqi.studio.shared.chaos;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * 受控乱走选择器：损失上限 + 温度权重 + 最优保底 + 可选动态/开局/防重复/人格偏好。
 *
 * <p>纯函数式（除随机源），不依赖引擎与棋盘。平台层负责：
 * 合法性过滤、给候选打 tag（capture/check/trade/defend）、guard 验证与落子。
 */
public final class ChaosSelector {

    private final ChaosConfig config;
    private final Random random;
    /** 未注入随机源且没有 positionKey 时使用的有状态随机源：随每一手推进。 */
    private final Random stateful;

    public ChaosSelector(ChaosConfig config) {
        this(config, null);
    }

    /**
     * @param random 注入随机源时按调用顺序推进；为 null 时默认用 seed 建一个有状态随机源
     *               （种子先经 {@link #mixSeed(long)} 雪崩，避免相邻 seed 抽出同一结果）。
     *               {@link ChaosContext#positionKey()} 非 0 时改为按 seed ^ positionKey
     *               重新播种，便于同一局面复现。
     */
    public ChaosSelector(ChaosConfig config, Random random) {
        if (config == null) {
            throw new IllegalArgumentException("config == null");
        }
        this.config = config;
        this.random = random;
        this.stateful = new Random(mixSeed(config.seed()));
    }

    /**
     * 把外部 seed 打散成内部种子。
     *
     * <p>为什么必须打散：{@code new java.util.Random(s)} 的第一个 {@code nextDouble()}
     * 是种子经过一次 LCG 混淆后的高位，**相邻种子（s、s+1）的结果高度相关**。实测
     * {@code new Random(31337 + k).nextDouble()} 连续 50 个种子全部落在 0.024 附近，
     * 于是"按 seed 摇骰子"退化成"永远选第一个候选"——看起来像权重算错了，实际是随机源塌了。
     * 用 SplitMix64 先把种子雪崩一遍，相邻种子（nanoTime 连拍、seed+index）才会给出独立流。
     */
    public static long mixSeed(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public ChaosConfig config() {
        return config;
    }

    public ChaosDecision choose(List<Candidate> candidates, ChaosContext context) {
        if (candidates == null || candidates.isEmpty()) {
            return ChaosDecision.none("no-candidate");
        }

        List<Candidate> sorted = new ArrayList<Candidate>(candidates);
        Collections.sort(sorted, new Comparator<Candidate>() {
            @Override
            public int compare(Candidate a, Candidate b) {
                int s = Integer.compare(b.effectiveScore(), a.effectiveScore());
                if (s != 0) {
                    return s;
                }
                return Integer.compare(a.rank(), b.rank());
            }
        });

        int limit = Math.min(sorted.size(), config.topK());
        List<Candidate> pool = new ArrayList<Candidate>(sorted.subList(0, limit));

        // 平台给了合法着法集合时，先剔除引擎缓存里可能过期的着法。
        if (context != null && !context.legalMoves().isEmpty()) {
            List<Candidate> legal = new ArrayList<Candidate>();
            for (Candidate c : pool) {
                if (context.legalMoves().contains(c.uci())) {
                    legal.add(c);
                }
            }
            if (legal.isEmpty()) {
                return ChaosDecision.none("no-legal-candidate");
            }
            pool = legal;
        }

        Candidate best = pool.get(0);

        if (!config.enabled()) {
            return ChaosDecision.best(best, "disabled");
        }

        // 我方有杀：只在杀棋里选，优先最短杀。
        if (best.mateIn() > 0) {
            Candidate mate = best;
            for (Candidate c : pool) {
                if (c.mateIn() > 0 && c.mateIn() < mate.mateIn()) {
                    mate = c;
                }
            }
            return ChaosDecision.of(mate, 0, "mate", false, 0.0d, pool.size());
        }

        // guard 是“保守上限”，不是额外搜索：非最优着法的损失再收紧到 20cp。
        // 这样即使引擎在浅层漏算，也不会为了乱走而把明显亏子的着法放进来。
        int maxLoss = config.maxLossCp();
        if (config.guard() && maxLoss > 20) {
            maxLoss = 20;
        }

        List<Candidate> eligible = new ArrayList<Candidate>();
        for (Candidate c : pool) {
            if (c.mateIn() < 0) {
                continue; // 被将死，直接排除
            }
            int loss = c.lossAgainst(best);
            if (loss > maxLoss) {
                continue;
            }
            if (config.antiRepeat() && context != null
                    && !c.uci().equals(best.uci())
                    && context.repetitionMoves().contains(c.uci())) {
                continue;
            }
            eligible.add(c);
        }
        if (eligible.isEmpty()) {
            eligible.add(best);
        }
        if (eligible.size() == 1) {
            return ChaosDecision.best(best, "only-one");
        }

        double t = effectiveTemperature(best, context);
        double[] weights = new double[eligible.size()];
        double sum = 0.0d;
        int bestIndex = 0;
        for (int i = 0; i < eligible.size(); i++) {
            Candidate c = eligible.get(i);
            int loss = c.lossAgainst(best);
            double w = Math.exp(-loss / t) * tagBias(c);
            if (w <= 0.0d || Double.isNaN(w)) {
                w = 0.0d;
            }
            weights[i] = w;
            sum += w;
            if (c.uci().equals(best.uci())) {
                bestIndex = i;
            }
        }
        if (sum <= 0.0d) {
            return ChaosDecision.best(best, "zero-weight");
        }

        double floor = config.bestFloor();
        if (floor >= 1.0d) {
            return ChaosDecision.best(best, "floor-1");
        }
        if (floor > 0.0d && weights[bestIndex] / sum < floor) {
            double others = sum - weights[bestIndex];
            if (others <= 0.0d) {
                return ChaosDecision.best(best, "floor-only");
            }
            weights[bestIndex] = floor;
            double scale = (1.0d - floor) / others;
            for (int i = 0; i < weights.length; i++) {
                if (i != bestIndex) {
                    weights[i] *= scale;
                }
            }
            sum = 1.0d;
        }

        Random rnd;
        if (random != null) {
            rnd = random;
        } else if (context != null && context.positionKey() != 0L) {
            rnd = new Random(mixSeed(config.seed() ^ context.positionKey()));
        } else {
            rnd = stateful;
        }
        double r = rnd.nextDouble() * sum;
        double acc = 0.0d;
        Candidate chosen = eligible.get(eligible.size() - 1);
        for (int i = 0; i < eligible.size(); i++) {
            acc += weights[i];
            if (r <= acc) {
                chosen = eligible.get(i);
                break;
            }
        }

        int loss = chosen.lossAgainst(best);
        boolean guard = config.guard() && !chosen.uci().equals(best.uci());
        return ChaosDecision.of(chosen, loss, reasonFor(chosen, best), guard, t, eligible.size());
    }

    /** guard 拒绝非最优后，回退到最优。 */
    public ChaosDecision chooseBest(List<Candidate> candidates, String reason) {
        if (candidates == null || candidates.isEmpty()) {
            return ChaosDecision.none("no-candidate");
        }
        Candidate best = candidates.get(0);
        for (Candidate c : candidates) {
            if (c.effectiveScore() > best.effectiveScore()
                    || (c.effectiveScore() == best.effectiveScore() && c.rank() < best.rank())) {
                best = c;
            }
        }
        return ChaosDecision.best(best, reason == null ? "fallback-best" : reason);
    }

    private double effectiveTemperature(Candidate best, ChaosContext ctx) {
        double t = config.temperature();
        if (config.dynamic() && ctx != null) {
            int eval = ctx.evalCp();
            if (eval > 150) {
                t *= 1.25d;
            } else if (eval < -50) {
                t *= 0.70d;
            }
            if (ctx.endgame()) {
                t *= 0.85d;
            }
        }
        if (config.openingBoost() && ctx != null && ctx.ply() < 20) {
            t *= 1.15d;
        }
        if (t < 1.0d) {
            t = 1.0d;
        }
        if (t > 200.0d) {
            t = 200.0d;
        }
        return t;
    }

    private double tagBias(Candidate c) {
        switch (config.profile()) {
            case ASSASSIN:
                if (c.hasTag("capture") || c.hasTag("check")) {
                    return 1.35d;
                }
                break;
            case FORTRESS:
                if (c.hasTag("trade") || c.hasTag("defend")) {
                    return 1.25d;
                }
                break;
            case WILD:
                if (c.hasTag("capture") || c.hasTag("check")) {
                    return 1.15d;
                }
                break;
            default:
                break;
        }
        return 1.0d;
    }

    private String reasonFor(Candidate chosen, Candidate best) {
        if (chosen.uci().equals(best.uci())) {
            return "best";
        }
        int rank = chosen.rank();
        if (rank == 2) {
            return "second";
        }
        if (rank == 3) {
            return "third";
        }
        return "rank-" + rank;
    }
}
