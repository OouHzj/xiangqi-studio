import hsh.ou.zz.Cand;
import hsh.ou.zz.Engine;

/**
 * 第 888 轮：候选并列的纯逻辑测试（不需要 Android、不需要引擎）。
 *
 * <p>验四件事：
 * 1) 同分的两条经稳定排序后**顺序不变**（引擎首选还在第一位，★ 不会跑）；
 * 2) 分数不同时降序排列；
 * 3) 并列条数统计正确（含第一名）；
 * 4) 补位条数：少于 3 条时补到 3，多则补 0。
 */
public final class CandTest {

    private static int bad = 0;

    private static void check(String name, boolean ok, String got) {
        if (!ok) {
            bad++;
            System.out.println("  FAIL " + name + "  got=" + got);
        }
    }

    private static Engine.Line line(int score, String uci) {
        Engine.Line l = new Engine.Line();
        l.score = score;
        l.pv.add(uci);
        return l;
    }

    private static String dump(java.util.List<Engine.Line> ls) {
        StringBuilder sb = new StringBuilder();
        for (Engine.Line l : ls) sb.append(l.pv.isEmpty() ? "-" : l.pv.get(0)).append(':').append(l.score).append(' ');
        return sb.toString().trim();
    }

    public static void main(String[] args) {
        // 1) 同分保持原顺序（稳定）
        java.util.List<Engine.Line> ties = new java.util.ArrayList<>();
        ties.add(line(30, "h2e2"));
        ties.add(line(30, "b2e2"));
        ties.add(line(10, "c3c4"));
        String before = dump(ties);
        java.util.List<Engine.Line> sorted = Cand.stableByScore(ties);
        check("tie-order-kept", dump(sorted).equals(before), dump(sorted));

        // 2) 不同分降序
        java.util.List<Engine.Line> mix = new java.util.ArrayList<>();
        mix.add(line(5, "a0a1"));
        mix.add(line(40, "b0b1"));
        mix.add(line(20, "c0c1"));
        java.util.List<Engine.Line> s2 = Cand.stableByScore(mix);
        check("desc", s2.get(0).score == 40 && s2.get(1).score == 20 && s2.get(2).score == 5, dump(s2));

        // 3) 并列条数
        check("tie-count-2", Cand.bestTieCount(ties) == 2, "" + Cand.bestTieCount(ties));
        check("tie-count-1", Cand.bestTieCount(mix) == 1, "" + Cand.bestTieCount(mix));
        check("tie-count-empty", Cand.bestTieCount(new java.util.ArrayList<Engine.Line>()) == 0,
                "" + Cand.bestTieCount(new java.util.ArrayList<Engine.Line>()));

        // 4) 补位
        check("pad-1-to-3", Cand.padCount(1, 3) == 2, "" + Cand.padCount(1, 3));
        check("pad-2-to-3", Cand.padCount(2, 3) == 1, "" + Cand.padCount(2, 3));
        check("pad-3-to-3", Cand.padCount(3, 3) == 0, "" + Cand.padCount(3, 3));
        check("pad-5-to-3", Cand.padCount(5, 3) == 0, "" + Cand.padCount(5, 3));

        // 5) 三列并列（三个同分）也要认出来
        java.util.List<Engine.Line> three = new java.util.ArrayList<>();
        three.add(line(12, "x1"));
        three.add(line(12, "x2"));
        three.add(line(12, "x3"));
        check("tie-count-3", Cand.bestTieCount(Cand.stableByScore(three)) == 3,
                "" + Cand.bestTieCount(Cand.stableByScore(three)));

        // 6) 补位行（depth=0）不该被算成并列：3 条占位 → 0 条已分析 → 不算并列
        java.util.List<Engine.Line> pads = new java.util.ArrayList<>();
        pads.add(line(0, "p1"));
        pads.add(line(0, "p2"));
        pads.add(line(0, "p3"));
        check("tie-scored-ignore-pad", Cand.bestTieCountScored(pads) == 0,
                "" + Cand.bestTieCountScored(pads));

        // 7) 真并列：两条 depth>0 同分 → 2
        java.util.List<Engine.Line> real = new java.util.ArrayList<>();
        Engine.Line r1 = line(25, "r1");
        Engine.Line r2 = line(25, "r2");
        r1.depth = 18;
        r2.depth = 18;
        real.add(r1);
        real.add(r2);
        check("tie-scored-real", Cand.bestTieCountScored(real) == 2, "" + Cand.bestTieCountScored(real));

        // 8) 显示文本：真并列 → " · 并列 2"；补位 → 空串；无并列 → 空串
        check("tie-label-real", " · 并列 2".equals(Cand.tieLabel(real)), Cand.tieLabel(real));
        check("tie-label-pad", "".equals(Cand.tieLabel(pads)), Cand.tieLabel(pads));
        java.util.List<Engine.Line> solo = new java.util.ArrayList<>();
        Engine.Line s1 = line(9, "s1");
        s1.depth = 15;
        solo.add(s1);
        check("tie-label-none", "".equals(Cand.tieLabel(solo)), Cand.tieLabel(solo));

        Engine.Line weaker = line(-20, "h2e2");
        Engine.Line stronger = line(-5, "h2e2");
        Engine.Line tied = line(-5, "b2e2");
        weaker.depth = stronger.depth = tied.depth = 15;
        stronger.pv.add("h9g7");
        java.util.List<Engine.Line> raw = java.util.Arrays.asList(weaker, stronger, tied,
                line(0, "c3c4"), new Engine.Line(), null);
        java.util.List<Engine.Line> ranked = Cand.rankedMoves(raw);
        check("best-distinct-real-moves", ranked.equals(java.util.Arrays.asList(stronger, tied)), dump(ranked));
        check("distinct-tie-count", Cand.bestTieCountScored(ranked) == 2, dump(ranked));
        check("input-preserved", raw.size() == 6 && raw.get(0) == weaker, "");
        check("no-engine-lines", Cand.rankedMoves(null).isEmpty(), "");

        Cand.Frames frames = new Cand.Frames();
        Engine.Line third = line(-10, "a0a1");
        third.depth = 15;
        tied.multipv = 2;
        third.multipv = 3;
        frames.accept(stronger);
        frames.accept(tied);
        java.util.List<Engine.Line> complete = frames.accept(third);
        Engine.Line promoted = line(10, "b2e2");
        promoted.depth = 16;
        check("partial-rank-swap", frames.accept(promoted).equals(complete), "");
        weaker.multipv = 2;
        check("completed-rank-swap", frames.accept(weaker).equals(
                java.util.Arrays.asList(promoted, third, weaker)), "");
        frames.clear();
        check("search-reset-forgets-previous-ranks", frames.accept(promoted).size() == 1, "");

        if (bad == 0) {
            System.out.println("CAND_TEST_OK");
        } else {
            System.out.println("CAND_TEST_FAIL " + bad);
            System.exit(1);
        }
    }
}
