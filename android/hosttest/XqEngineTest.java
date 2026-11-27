import hsh.ou.zz.Board;
import hsh.ou.zz.XqSearch;

import java.util.ArrayList;
import java.util.List;

/**
 * 内置搜索引擎的宿主机回归：不依赖手机/模拟器。
 * 覆盖：着法编解码往返、根着法合法、评估非零、时间预算、连走不崩、无路可走。
 */
public class XqEngineTest {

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

    static final String START = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1";

    public static void main(String[] args) {
        // 1) UCI 编解码往返（90*90 全覆盖）
        int bad = 0;
        for (int from = 0; from < 90; from++) {
            for (int to = 0; to < 90; to++) {
                if (from == to) continue;
                int packed = from * 90 + to;
                if (XqSearch.uciToPacked(XqSearch.packedToUci(packed)) != packed) bad++;
            }
        }
        checkEq("uci-encode-roundtrip-bad", 0, bad);

        // 2) 开局搜索：必须给出合法着法
        XqSearch e = new XqSearch(null);
        e.setFen(START);
        XqSearch.Result r = e.searchSync(4, 4000);
        check("start-has-move", r.hasMove());
        check("start-depth>=3", r.depth >= 3);
        Board b = new Board();
        check("start-move-legal", b.legal(XqSearch.uciToPacked(r.best())));
        System.out.println("  start best=" + r.best() + " score=" + r.bestScore()
                + " depth=" + r.depth + " nodes=" + r.nodes);

        // 3) 分数不能恒为 0（红多一个车必须显著为正）
        e.setFen("1nbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1");
        XqSearch.Result up = e.searchSync(4, 4000);
        check("material-up-positive", up.bestScore() > 300);
        System.out.println("  rook-up best=" + up.best() + " score=" + up.bestScore());

        // 4) 时间预算：给 300ms 就必须在 2.5s 内收工
        e.setFen(START);
        long t0 = System.currentTimeMillis();
        XqSearch.Result quick = e.searchSync(60, 300);
        long el = System.currentTimeMillis() - t0;
        check("time-budget<=2500ms", el <= 2500);
        System.out.println("  budget elapsed=" + el + "ms depth=" + quick.depth);

        // 5) 无路可走（黑被将死）：不许编出一个着法
        e.setFen("R3k4/1R7/9/9/9/9/9/9/9/3K5 b - - 0 1");
        XqSearch.Result dead = e.searchSync(3, 800);
        check("checkmate-no-move", !dead.hasMove());

        // 6) 自对弈 24 个半回合：每一步都必须合法，绝不能吃到将/帅
        e.setFen(START);
        Board sb = new Board();
        List<String> played = new ArrayList<>();
        boolean allLegal = true;
        boolean kingCaptured = false;
        String badPly = "";
        for (int ply = 0; ply < 24; ply++) {
            e.setBoard(sb);
            XqSearch.Result rr = e.searchSync(3, 400);
            if (!rr.hasMove()) break;
            int mv = XqSearch.uciToPacked(rr.best());
            if (Math.abs(sb.sq[mv % 90]) == Board.K) {
                kingCaptured = true;
                badPly = rr.best();
                break;
            }
            if (!sb.legal(mv)) {
                allLegal = false;
                badPly = rr.best() + " @" + ply;
                break;
            }
            played.add(rr.best());
            sb.make(mv);
        }
        check("selfplay-all-legal", allLegal);
        check("selfplay-no-king-capture", !kingCaptured);
        check("selfplay-advanced", played.size() >= 20);
        if (!allLegal || kingCaptured) System.out.println("  bad ply: " + badPly);
        System.out.println("  selfplay=" + String.join(" ", played));

        // 7) MultiPV：要 3 条就给 3 条，且互不相同
        e.setFen(START);
        e.setMultiPv(3);
        XqSearch.Result mp = e.searchSync(3, 600);
        checkEq("multipv-count", 3, mp.moves.size());
        check("multipv-distinct", mp.moves.size() == 3
                && !mp.moves.get(0).equals(mp.moves.get(1))
                && !mp.moves.get(1).equals(mp.moves.get(2)));

        // 8) 异步 go()：必须且只能回调一次 bestmove，且着法合法
        final List<String> bests = new ArrayList<>();
        final List<String> infos = new ArrayList<>();
        XqSearch async = new XqSearch(new XqSearch.Sink() {
            public void onInfo(String line) { infos.add(line); }
            public void onBestMove(String move, String ponder) { bests.add(move); }
        });
        async.setFen(START);
        async.setMultiPv(3);
        async.go(3, 500);
        async.go(3, 500);   // 连发两次，第一次要被顶掉
        long waitUntil = System.currentTimeMillis() + 6000;
        while (bests.isEmpty() && System.currentTimeMillis() < waitUntil) {
            try { Thread.sleep(20); } catch (InterruptedException ignored) { }
        }
        try { Thread.sleep(700); } catch (InterruptedException ignored) { }
        check("async-bestmove-once", bests.size() == 1);
        check("async-info-emitted", infos.size() >= 3);

        // 9) UCI 行解析：score cp / score mate 都要读对（老实现会把 "cp" 当数字，分数恒 0）
        hsh.ou.zz.Engine.Line cp = hsh.ou.zz.Engine.parse(
                "info depth 12 seldepth 14 multipv 2 nodes 900 nps 1200 score cp 37 pv b2b9 h9h7");
        checkEq("parse-cp-score", 37, cp.score);
        check("parse-cp-not-mate", !cp.mate);
        checkEq("parse-cp-depth", 12, cp.depth);
        checkEq("parse-cp-multipv", 2, cp.multipv);
        checkEq("parse-cp-pv", 2, cp.pv.size());
        check("parse-cp-text", "+0.37".equals(cp.text()));

        hsh.ou.zz.Engine.Line mt = hsh.ou.zz.Engine.parse(
                "info depth 8 score mate -3 pv a0a1");
        checkEq("parse-mate-score", -3, mt.score);
        check("parse-mate-flag", mt.mate);
        check("parse-mate-text", "-3步杀".equals(mt.text()));

        hsh.ou.zz.Engine.Line neg = hsh.ou.zz.Engine.parse("info depth 5 score cp -128 pv c3c4");
        checkEq("parse-neg-score", -128, neg.score);
        check("parse-neg-text", "-1.28".equals(neg.text()));

        // 10) 白吃一马：必须去吃，且分数明显为正
        e.setFen("4k4/9/9/n8/9/R8/9/9/9/3K5 w - - 0 1");
        XqSearch.Result grab = e.searchSync(6, 2000);
        // UCI 坐标：a4 = file a / rank 5（红俥），a6 = file a / rank 3（黑馬）
        check("tactics-takes-free-horse", "a4a6".equals(grab.best()));
        check("tactics-free-horse-score", grab.bestScore() > 250);
        System.out.println("  free-horse best=" + grab.best() + " score=" + grab.bestScore());

        // 11) 双炮必胜：必须算出杀，而不是磨棋
        e.setFen("4k4/9/9/9/9/9/9/4C4/9/3K1C3 w - - 0 1");
        XqSearch.Result mate = e.searchSync(20, 6000);
        check("tactics-finds-mate", Math.abs(mate.bestScore()) > XqSearch.MATE - 200);
        System.out.println("  mate best=" + mate.best() + " score=" + mate.bestScore()
                + " depth=" + mate.depth + " ms=" + mate.millis);

        hsh.ou.zz.Engine.Line large = hsh.ou.zz.Engine.parse(
                "info depth 20 nodes 4294967297 nps 3000000000 score mate 0 pv h2e2");
        check("parse-64-bit-nodes", large.nodes == 4294967297L && large.nps == 3000000000L);
        check("parse-mate-zero", large.mate && large.score == 0);
        check("parse-legacy-score", hsh.ou.zz.Engine.parse("info score -21 pv h2e2").score == -21);

        // 置换命中率：解析 tthit，并且缺省时保持 -1（界面据此决定显示与否）
        hsh.ou.zz.Engine.Line withHit = hsh.ou.zz.Engine.parse(
                "info depth 8 seldepth 9 multipv 1 nodes 1000 nps 50000 tthit 42 score cp 12 pv h2e2");
        checkEq("parse-tthit", 42, withHit.ttPercent);
        hsh.ou.zz.Engine.Line noHit = hsh.ou.zz.Engine.parse(
                "info depth 8 seldepth 9 multipv 1 nodes 1000 nps 50000 score cp 12 pv h2e2");
        checkEq("parse-tthit-absent", -1, noHit.ttPercent);

        // 分阶段文字：没有数据为空、只有主搜索、两段都有
        check("phase-empty", hsh.ou.zz.PhaseText.of(0, 0).isEmpty());
        checkEq("elapsed", "3.2s", hsh.ou.zz.PhaseText.elapsed(3200));
        checkEq("elapsed-zero", "0.0s", hsh.ou.zz.PhaseText.elapsed(-5));
        checkEq("phase-main", "主 1.2s", hsh.ou.zz.PhaseText.of(1200, 0));   // checkEq 收 Object，字符串也行
        check("phase-both", "主 1.2s · 次 0.8s".equals(hsh.ou.zz.PhaseText.of(1200, 800)));
        check("phase-second-only", "次 0.5s".equals(hsh.ou.zz.PhaseText.of(0, 500)));

        check("phase-hint-main", hsh.ou.zz.PhaseText.stageHint(0).contains("主搜索"), hsh.ou.zz.PhaseText.stageHint(0));
        check("phase-hint-done", hsh.ou.zz.PhaseText.stageHint(700).contains("候选已补齐"), hsh.ou.zz.PhaseText.stageHint(700));

        if (fails > 0) {
            System.out.println("XQENGINE_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("XQENGINE_PASS");
    }
}
