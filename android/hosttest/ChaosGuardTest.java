import com.xiangqi.studio.shared.chaos.Candidate;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import com.xiangqi.studio.shared.chaos.ChaosSelector;
import com.xiangqi.studio.shared.chaos.ChaosStats;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * 「乱走棋」强度闸门（宿主机，不需要引擎）。
 *
 * <p>要守住三件事：
 * 1. **损失上限**：无论随机怎么摇，选出来的着法不能比最佳着法差超过 maxLossCp；
 * 2. **合法性**：平台给了合法集合时，绝不返回集合外的着法；
 * 3. **有保底**：候选全部超出损失上限（或只剩一条）时，必须回落到最佳着法，而不是随便挑。
 *
 * <p>用固定 seed 跑大量轮次，把"偶尔才发生的坏选择"也逼出来。
 */
public class ChaosGuardTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void check(String name, boolean cond) {

        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    static List<Candidate> cands(int... cps) {
        List<Candidate> out = new ArrayList<>();
        for (int i = 0; i < cps.length; i++) {
            out.add(Candidate.builder(String.format("a%db%d", i, i))
                    .scoreCp(cps[i]).depth(8).rank(i + 1).build());
        }
        return out;
    }

    /** 选择结果的 UCI；没选出来时给一个不会和真实着法撞车的标记。 */
    static String name(ChaosDecision d) {
        return d == null || d.chosen() == null ? "<none>" : d.chosen().uci();
    }

    /** 温度按预设取真实量级：BALANCED 是 22cp（曾被写成 1.0，导致 e^{-loss} 直接把随机性抹平）。 */
    static ChaosConfig cfg(int topK, int maxLoss, boolean guard, long seed) {
        double temperature = 22.0d;
        double floor = 0.0d;
        return ChaosConfig.builder(ChaosProfile.BALANCED)
                .enabled(true)
                .topK(topK)
                .maxLossCp(maxLoss)
                .guard(guard)
                .temperature(temperature)
                .bestFloor(floor)
                .dynamic(false)
                .openingBoost(false)
                .antiRepeat(false)
                .seed(seed)
                .build();
    }

    public static void main(String[] args) {
        // 1) 损失上限：候选 -0.00 / -0.30 / -1.20，maxLoss=40 → 永远不该选 -1.20 那条
        int pickedWorst = 0;
        int rounds = 400;
        for (int r = 0; r < rounds; r++) {
            ChaosSelector sel = new ChaosSelector(cfg(3, 40, false, 12345L + r));
            ChaosDecision d = sel.choose(cands(0, -30, -120), null);
            if (d.chosen() != null && "a2b2".equals(d.chosen().uci())) pickedWorst++;
        }
        checkEq("maxloss-never-picks-beyond-limit", 0, pickedWorst);

        // 2) 关掉乱走时必须给最佳
        int notBest = 0;
        for (int r = 0; r < 200; r++) {
            ChaosConfig off = cfg(3, 40, false, 999L + r).toBuilder().enabled(false).build();
            ChaosDecision d = new ChaosSelector(off).choose(cands(0, -5, -10), null);
            if (d.chosen() == null || !"a0b0".equals(d.chosen().uci())) notBest++;
        }
        checkEq("disabled-always-best", 0, notBest);

        // 3) 合法性过滤：平台只认 a1b1，就不许返回 a0b0
        Set<String> legal = new HashSet<>(Arrays.asList("a1b1"));
        ChaosContext ctx = ChaosContext.builder().evalCp(0).ply(6).legalMoves(legal).build();
        int illegal = 0;
        for (int r = 0; r < 200; r++) {
            ChaosDecision d = new ChaosSelector(cfg(3, 40, false, 777L + r)).choose(cands(0, -5, -10), ctx);
            if (d.chosen() == null || !"a1b1".equals(d.chosen().uci())) illegal++;
        }
        checkEq("illegal-never-chosen", 0, illegal);

        // 4) 候选全部超限 → 必须回落最佳（保底）
        int fallback = 0;
        for (int r = 0; r < 200; r++) {
            ChaosDecision d = new ChaosSelector(cfg(3, 10, false, 4242L + r))
                    .choose(cands(0, -500, -800), null);
            if (d.chosen() != null && "a0b0".equals(d.chosen().uci())) fallback++;
        }
        checkEq("fallback-to-best", 200, fallback);

        // 5) guard 打开时损失上限被压到 20cp：-30 那条不允许再被选中
        int guardViolation = 0;
        for (int r = 0; r < 400; r++) {
            ChaosDecision d = new ChaosSelector(cfg(3, 40, true, 5150L + r))
                    .choose(cands(0, -30), null);
            if (d.chosen() != null && "a1b1".equals(d.chosen().uci())) guardViolation++;
        }
        checkEq("guard-tightens-limit", 0, guardViolation);

        // 6) 单一候选：永远返回它，且不会 no-candidate
        ChaosDecision one = new ChaosSelector(cfg(3, 40, false, 1L)).choose(cands(-42), null);
        check("single-candidate-returned", one.chosen() != null && "a0b0".equals(one.chosen().uci()));

        // 7) 空候选要安全返回 none（上层据此不落子）
        ChaosDecision none = new ChaosSelector(cfg(3, 40, false, 1L))
                .choose(new ArrayList<Candidate>(), null);
        check("empty-candidates-safe", none == null || !none.hasMove());

        // 8) 分布：按 exp(-loss/T) 摇骰子，必须真的摇得开。
        //    曾经的坑：new java.util.Random(seed) 的首个 nextDouble() 对**相邻种子**高度相关，
        //    实测 seed 31337..31386 全部落在 0.024 附近 → 永远选最优，看起来像权重算错。
        //    修法是用 SplitMix64 把 seed 雪崩一遍（ChaosSelector.mixSeed）。下面的断言守住两件事：
        //    a) 三个候选的概率接近理论值；b) seed+1 不能给出和 seed 一样的选择。
        int n = 2000;
        int[] hist = new int[3];
        for (int r = 0; r < n; r++) {
            ChaosDecision d = new ChaosSelector(cfg(3, 40, false, 100000L + r))
                    .choose(cands(0, -10, -20), null);
            String u = d.chosen() == null ? "" : d.chosen().uci();
            if ("a0b0".equals(u)) hist[0]++;
            else if ("a1b1".equals(u)) hist[1]++;
            else if ("a2b2".equals(u)) hist[2]++;
        }
        // 理论值 T=22：w = 1 / .6347 / .4029 → p = 49.1% / 31.2% / 19.8%
        double[] want = {0.491d, 0.312d, 0.198d};
        StringBuilder distLine = new StringBuilder();
        boolean distOk = true;
        for (int i = 0; i < 3; i++) {
            double p = hist[i] / (double) n;
            distLine.append(String.format(" a%db%d=%.3f", i, i, p));
            if (Math.abs(p - want[i]) > 0.06d) distOk = false;
        }
        System.out.println("  [dist] n=" + n + distLine + "  want=" + String.format("%.3f/%.3f/%.3f", want[0], want[1], want[2]));
        check("distribution-matches-softmax", distOk);

        // 相邻种子必须解耦（这条是上面那个坑的回归闸门）
        int adjacentDiffer = 0;
        for (int r = 0; r < 200; r++) {
            long seed = 5000L + r;
            String u1 = name(new ChaosSelector(cfg(3, 40, false, seed)).choose(cands(0, -10, -20), null));
            String u2 = name(new ChaosSelector(cfg(3, 40, false, seed + 1L)).choose(cands(0, -10, -20), null));
            if (!u1.equals(u2)) adjacentDiffer++;
        }
        System.out.println("  [adjacent] seed 与 seed+1 选择不同的次数 = " + adjacentDiffer + "/200（理论约 110）");
        check("adjacent-seeds-decorrelated", adjacentDiffer >= 60);

        // 同一个 seed 必须可复现（乱走也要能复盘）
        int unstable = 0;
        String base = null;
        for (int r = 0; r < 20; r++) {
            String u = name(new ChaosSelector(cfg(3, 40, false, 24680L)).choose(cands(0, -10, -20), null));
            if (base == null) base = u;
            else if (!base.equals(u)) unstable++;
        }
        checkEq("same-seed-reproducible", 0, unstable);
        System.out.println("  [repro] seed=24680 恒定选择 " + base);

        // 9) 统计口径：rank 计数、平均损失，以及"负零"不能漏到界面上
        ChaosStats st = new ChaosStats();
        check("stats-empty-summary", "n=0".equals(st.summary()));
        st.record(ChaosDecision.best(cands(0).get(0), "best"));
        String sum1 = st.summary();
        System.out.println("  [stats] " + sum1);
        check("stats-no-negative-zero-elo", sum1.contains("estElo=+0") && !sum1.contains("estElo=-0"));
        st.record(ChaosDecision.of(cands(0, -10).get(1), 10, "second", false, 22.0d, 3));
        String sum2 = st.summary();
        System.out.println("  [stats] " + sum2);
        check("stats-rank-percent", sum2.contains("n=2") && sum2.contains("best=50%")
                && sum2.contains("second=50%") && sum2.contains("avgLoss=5.0cp")
                && sum2.contains("maxLoss=10cp"));

        if (fails > 0) {
            System.out.println("CHAOS_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("CHAOS_PASS");
    }
}
