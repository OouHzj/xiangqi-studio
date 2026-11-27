import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.XqSearch;

/**
 * 中局搜索护栏（第 41 个入口）。
 *
 * <p>开局四个局面的节点数（`BenchTest`）已经压得很死，但**中局才是真实成本**：
 * 第 229 轮实测 depth 8 要 0.58~0.91 s、1.16~1.83M 节点，比开局贵 1.5~2 倍。
 *
 * <p>这组局面来自自对弈（`SelfPlayProbe 20 5`）第 10/15/20 手，是真正的中局。
 * 断言三件事：到得了深度 8、节点不超上限（实测 ×1.3）、PV 每步合法。
 */
public class MidgameBenchTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static final String[][] POSITIONS = {
            {"ply10", "r1bakab1r/9/n3c1nc1/p1p1p1pC1/8p/2P6/P3P1P1P/N1C3N2/9/R1BAKAB1R w - - 0 1", "1510000"},
            {"ply15", "r1bakab2/9/n3c1nc1/2p1p1p1r/p6Cp/2P3P2/P3P3P/N1C3N2/9/1RBAKAB1R b - - 0 1", "1960000"},
            {"ply20", "r1bakab2/2n1n4/4c2c1/2p1p1p1r/8p/p1P3P2/P3P3P/N3C1N2/7C1/1RBAKAB1R w - - 0 1", "2380000"},
            {"ply25", "r1bakab2/2n1n4/4N3r/2p1p2c1/8p/p1P3P2/P3P3P/N3C4/7C1/1RBAKAB1R b - - 0 1", "571000"},
            {"ply30", "2bakab2/2n6/4r1n2/2p1p2c1/8p/r1P3P2/4P3P/N3C4/4C4/1RBAKAB1R w - - 0 1", "2132000"},
    };

    public static void main(String[] args) {
        for (String[] p : POSITIONS) {
            XqSearch s = new XqSearch(null);
            s.setFen(p[1]);
            s.setMultiPv(1);
            XqSearch.Result r = s.searchSync(8, 60000L);
            long ceiling = Long.parseLong(p[2]);
            check("depth-" + p[0], r.depth >= 8, "depth=" + r.depth);
            check("nodes-" + p[0], r.nodes <= ceiling, "nodes=" + r.nodes + " ceiling=" + ceiling);
            check("speed-" + p[0], r.millis < 5000, "ms=" + r.millis);

            Board pb = new Board();
            pb.fromFen(p[1]);
            boolean legal = true;
            int applied = 0;
            for (String u : s.principalVariation(0)) {
                int packed = Notation.uciToPacked(u);
                if (!pb.legal(packed)) { legal = false; break; }
                pb.make(packed);
                applied++;
            }
            check("pv-legal-" + p[0], legal, "第 " + (applied + 1) + " 步不合法");
            System.out.println("  " + p[0] + ": depth=" + r.depth + " nodes=" + r.nodes
                    + " (" + (r.nodes * 100 / ceiling) + "% of ceiling) ms=" + r.millis
                    + " best=" + r.best() + " score=" + r.bestScore());
        }

        if (fails > 0) {
            System.out.println("MIDGAME_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("MIDGAME_PASS");
    }
}
