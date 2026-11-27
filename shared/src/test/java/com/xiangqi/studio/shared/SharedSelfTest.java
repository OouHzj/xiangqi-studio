package com.xiangqi.studio.shared;

import com.xiangqi.studio.shared.chaos.Candidate;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import com.xiangqi.studio.shared.chaos.ChaosSelector;
import com.xiangqi.studio.shared.chaos.ChaosStats;
import com.xiangqi.studio.shared.uci.MultiPvCollector;
import com.xiangqi.studio.shared.uci.UciCommand;
import com.xiangqi.studio.shared.uci.UciInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * 无 JUnit 依赖的共享层自测；JDK 8+ 可跑，安卓 hosttest 也可复用。
 * 运行：tools/test-shared.ps1
 */
public final class SharedSelfTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        chaosTests();
        uciTests();
        System.out.println("PASS " + passed + " FAIL " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void check(boolean ok, String msg) {
        if (ok) {
            passed++;
            System.out.println("PASS " + msg);
        } else {
            failed++;
            System.out.println("FAIL " + msg);
        }
    }

    private static Candidate cp(String uci, int score, int rank) {
        return Candidate.builder(uci).scoreCp(score).rank(rank).depth(20).build();
    }

    private static Candidate mate(String uci, int mateIn, int rank) {
        return Candidate.builder(uci).mateIn(mateIn).rank(rank).depth(20).build();
    }

    private static void chaosTests() {
        // effectiveScore / mate 折算
        check(cp("a0a1", 50, 1).effectiveScore() == 50, "cp effectiveScore");
        check(mate("a0a1", 3, 1).effectiveScore() == Candidate.MATE_BASE - 3, "mate 3 effectiveScore");
        check(mate("a0a1", -1, 1).effectiveScore() == -Candidate.MATE_BASE + 1, "mated 1 effectiveScore");
        check(mate("a0a1", 3, 1).lossAgainst(mate("b0b1", 1, 2)) == 2, "mate loss 2");

        // 关闭 -> 永远最优
        List<Candidate> three = new ArrayList<Candidate>();
        three.add(cp("a0a1", 50, 1));
        three.add(cp("b0b1", 30, 2));
        three.add(cp("c0c1", 10, 3));
        ChaosConfig off = ChaosConfig.builder(ChaosProfile.BALANCED)
                .enabled(false).seed(7L).build();
        ChaosDecision d0 = new ChaosSelector(off).choose(three, ChaosContext.of(50, 10));
        check(d0.hasMove() && "a0a1".equals(d0.chosen().uci()), "disabled picks best");

        // maxLoss=10 -> 只有 best（loss 20/40 被剔除）
        ChaosConfig tight = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(10).bestFloor(0.0d).seed(11L).build();
        ChaosSelector tightSel = new ChaosSelector(tight, new Random(11L));
        boolean tightOk = true;
        for (int i = 0; i < 2000; i++) {
            ChaosDecision d = tightSel.choose(three, ChaosContext.of(50, 10));
            if (!"a0a1".equals(d.chosen().uci())) {
                tightOk = false;
                break;
            }
        }
        check(tightOk, "maxLoss excludes second/third");

        // bestFloor=1.0 -> 永远最优
        ChaosConfig floor1 = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(100).bestFloor(1.0d).seed(13L).build();
        ChaosSelector floorSel = new ChaosSelector(floor1, new Random(13L));
        boolean floorOk = true;
        for (int i = 0; i < 2000; i++) {
            ChaosDecision d = floorSel.choose(three, ChaosContext.of(50, 10));
            if (!"a0a1".equals(d.chosen().uci())) {
                floorOk = false;
                break;
            }
        }
        check(floorOk, "bestFloor=1 always best");

        // 放开后三路都可能出现，且损失不超过上限
        ChaosConfig open = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).temperature(20.0d)
                .guard(false).dynamic(false).openingBoost(false).antiRepeat(false)
                .seed(42L).build();
        ChaosSelector openSel = new ChaosSelector(open, new Random(42L));
        int b = 0, s = 0, t = 0;
        boolean lossOk = true;
        for (int i = 0; i < 5000; i++) {
            ChaosDecision d = openSel.choose(three, ChaosContext.of(50, 10));
            if (d.lossCp() > 40) {
                lossOk = false;
            }
            if (d.rank() == 1) {
                b++;
            } else if (d.rank() == 2) {
                s++;
            } else if (d.rank() == 3) {
                t++;
            }
        }
        check(b > 0 && s > 0 && t > 0, "open selects all three ranks: " + b + "/" + s + "/" + t);
        check(lossOk, "open never exceeds maxLoss");

        // 同 seed 同局面可复现
        ChaosConfig seed = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).dynamic(false).openingBoost(false)
                .antiRepeat(false).seed(123456L).build();
        ChaosSelector s1 = new ChaosSelector(seed);
        ChaosSelector s2 = new ChaosSelector(seed);
        boolean same = true;
        for (int i = 0; i < 20; i++) {
            ChaosDecision a = s1.choose(three, ChaosContext.of(50, 10));
            ChaosDecision c = s2.choose(three, ChaosContext.of(50, 10));
            if (!a.chosen().uci().equals(c.chosen().uci())) {
                same = false;
                break;
            }
        }
        check(same, "same seed reproduces");

        // 我方有杀：优先最短杀（即便它在 multipv 2）
        List<Candidate> mates = new ArrayList<Candidate>();
        mates.add(mate("a0a1", 3, 1));
        mates.add(mate("b0b1", 1, 2));
        mates.add(cp("c0c1", 100, 3));
        ChaosDecision dm = new ChaosSelector(ChaosConfig.preset(ChaosProfile.BALANCED))
                .choose(mates, ChaosContext.of(0, 10));
        check(dm.hasMove() && dm.chosen().mateIn() == 1 && dm.rank() == 2, "shortest mate chosen");

        // 被将死的候选被排除
        List<Candidate> danger = new ArrayList<Candidate>();
        danger.add(cp("a0a1", 100, 1));
        danger.add(mate("b0b1", -1, 2));
        danger.add(cp("c0c1", 90, 3));
        ChaosConfig dangerCfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).dynamic(false).openingBoost(false)
                .antiRepeat(false).seed(99L).build();
        ChaosSelector dangerSel = new ChaosSelector(dangerCfg, new Random(99L));
        boolean noMated = true;
        for (int i = 0; i < 1000; i++) {
            ChaosDecision d = dangerSel.choose(danger, ChaosContext.of(100, 10));
            if (d.chosen().mateIn() < 0) {
                noMated = false;
                break;
            }
        }
        check(noMated, "mate-against-us excluded");

        // 空候选
        ChaosDecision none = new ChaosSelector(ChaosConfig.preset(ChaosProfile.BALANCED))
                .choose(new ArrayList<Candidate>(), ChaosContext.of(0, 0));
        check(!none.hasMove(), "empty candidates -> no move");

        // legalMoves 过滤：非法的最优被剔除，只在合法集合里选
        List<Candidate> legalPool = new ArrayList<Candidate>();
        legalPool.add(cp("a0a1", 50, 1));
        legalPool.add(cp("b0b1", 30, 2));
        legalPool.add(cp("c0c1", 10, 3));
        ChaosConfig legalCfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).dynamic(false).openingBoost(false)
                .antiRepeat(false).seed(5L).build();
        ChaosSelector legalSel = new ChaosSelector(legalCfg, new Random(5L));
        boolean legalOk = true;
        for (int i = 0; i < 1000; i++) {
            ChaosDecision d = legalSel.choose(legalPool, ChaosContext.builder()
                    .evalCp(100).ply(10)
                    .legalMoves(new java.util.LinkedHashSet<String>(Arrays.asList("b0b1", "c0c1")))
                    .build());
            if (!"b0b1".equals(d.chosen().uci()) && !"c0c1".equals(d.chosen().uci())) {
                legalOk = false;
                break;
            }
        }
        check(legalOk, "legalMoves filter excludes illegal best");

        // guard=true 时非最优损失收紧到 20cp：第三路 loss=40 不应出现。
        ChaosConfig guardCfg = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40).bestFloor(0.0d).temperature(20.0d)
                .guard(true).dynamic(false).openingBoost(false).antiRepeat(false)
                .seed(77L).build();
        ChaosSelector guardSel = new ChaosSelector(guardCfg, new Random(77L));
        boolean noThird = true;
        boolean sawSecond = false;
        for (int i = 0; i < 3000; i++) {
            ChaosDecision d = guardSel.choose(three, ChaosContext.of(50, 10));
            if (d.rank() == 3) {
                noThird = false;
                break;
            }
            if (d.rank() == 2) {
                sawSecond = true;
            }
        }
        check(noThird, "guard caps non-best loss to 20cp");
        check(sawSecond, "guard still allows second within 20cp");

        // 统计
        ChaosStats stats = new ChaosStats();
        stats.record(ChaosDecision.best(cp("a0a1", 50, 1), "test"));
        stats.record(ChaosDecision.of(cp("b0b1", 30, 2), 20, "second", true, 20, 3));
        stats.record(ChaosDecision.of(cp("c0c1", 10, 3), 40, "third", true, 20, 3));
        stats.recordGuardFallback();
        check(stats.total() == 3 && stats.secondCount() == 1 && stats.thirdCount() == 1,
                "stats counts");
        check(Math.abs(stats.averageLoss() - 20.0d) < 0.001d, "stats avg loss");
        check(stats.summary().contains("avgLoss=20.0cp"), "stats summary: " + stats.summary());
    }

    private static void uciTests() {
        UciInfo info = UciInfo.parse(
                "info depth 12 seldepth 18 multipv 2 score cp -34 nodes 12345 nps 67890 time 300 pv h7g7 b0c2");
        check(info != null, "parse info");
        check(info.depth() == 12 && info.multipv() == 2, "info depth/multipv");
        check(info.scoreCp() == -34 && info.mateIn() == 0, "info score cp");
        check(info.pv().size() == 2 && "h7g7".equals(info.pv().get(0)), "info pv");
        Candidate c = info.toCandidate();
        check(c != null && "h7g7".equals(c.uci()) && c.rank() == 2, "info to candidate");

        UciInfo made = UciInfo.of(20, 2, 30, 0, Arrays.asList("b0b1"));
        check(made.depth() == 20 && made.multipv() == 2 && made.scoreCp() == 30,
                "UciInfo.of fields");
        check(made.toCandidate() != null && "b0b1".equals(made.toCandidate().uci()),
                "UciInfo.of candidate");

        UciInfo mateInfo = UciInfo.parse("info depth 8 score mate -3 nodes 1 pv a0a1");
        check(mateInfo != null && mateInfo.mateIn() == -3, "info mate -3");

        MultiPvCollector col = new MultiPvCollector();
        col.accept("info depth 10 multipv 1 score cp 50 nodes 1 pv a0a1");
        col.accept("info depth 10 multipv 2 score cp 30 nodes 1 pv b0b1");
        col.accept("info depth 10 multipv 3 score cp 10 nodes 1 pv c0c1");
        check(col.candidates().size() == 3 && col.depth() == 10, "collector depth 10");
        col.accept("info depth 11 multipv 1 score cp 55 nodes 2 pv a0a1");
        col.accept("info depth 11 multipv 2 score cp 35 nodes 2 pv b0b1");
        col.accept("info depth 11 multipv 3 score cp 15 nodes 2 pv c0c1");
        check(col.candidates().size() == 3 && col.depth() == 11, "collector keeps latest depth");
        check(col.candidates().get(0).scoreCp() == 55, "collector latest score");

        // Pikafish 实测：depth 17 的 PV1/PV2 已到，PV3 还停在 16。不能因此清空。
        col.accept("info depth 10 multipv 3 score cp 12 nodes 2 pv c0c1");
        check(col.candidates().size() == 3 && col.depth() == 11,
                "lagging PV keeps the other two");
        check(col.candidates().get(2).scoreCp() == 12, "lagging PV replaced third");

        col.accept("info depth 9 multipv 1 score cp 40 nodes 1 pv a0a1");
        check(col.candidates().size() == 1 && col.depth() == 9, "collector resets on lower depth");

        col.accept("bestmove a0a1 ponder b0b1");
        check("a0a1".equals(col.bestMove()) && "b0b1".equals(col.ponder()), "collector bestmove");
        col.accept("info depth 1 multipv 1 score cp 5 nodes 1 pv a0a1");
        check(col.candidates().size() == 1 && col.depth() == 1, "new search after bestmove");

        MultiPvCollector col2 = new MultiPvCollector();
        col2.accept(UciInfo.of(12, 1, 50, 0, Arrays.asList("a0a1")));
        check(col2.candidates().size() == 1 && col2.depth() == 12, "collector accept parsed");

        check(UciCommand.goDepth(12).equals("go depth 12"), "cmd go depth");
        check(UciCommand.goMovetime(1500).equals("go movetime 1500"), "cmd go movetime");
        check(UciCommand.position("fen w", Arrays.asList("a0a1", "b0b1"))
                .equals("position fen fen w moves a0a1 b0b1"), "cmd position");
        check(UciCommand.setOption("MultiPV", "3").equals("setoption name MultiPV value 3"),
                "cmd setoption");
        check(UciCommand.goMovetimeSearchMoves(100, Arrays.asList("a0a1"))
                .equals("go movetime 100 searchmoves a0a1"), "cmd searchmoves");
    }
}
