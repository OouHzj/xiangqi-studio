import hsh.ou.zz.XqSearch;

/**
 * 引擎基准：固定时间，看能搜到多少层、多少节点/秒。
 * 用法（宿主机）：java -cp <classes> XqBench [毫秒]
 * 输出每行：name | depth | nodes | knps | best | score
 */
public class XqBench {

    static final String[][] POSITIONS = {
            {"start", "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1"},
            {"mid-open", "r1bakab1r/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1CN3NC1/9/R1BAKAB1R w - - 0 1"},
            {"cannon-fork", "1nbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1"},
            {"endgame", "4k4/9/9/9/9/9/9/4C4/9/3K1C3 w - - 0 1"},
    };

    public static void main(String[] args) {
        long ms = args.length > 0 ? Long.parseLong(args[0]) : 1000L;
        if (args.length > 1) hsh.ou.zz.XqSearch.ASPIRATION_HALF = Integer.parseInt(args[1]);   // 第 2 参数：期望窗口半宽
        XqSearch e = new XqSearch(null);
        long totalNodes = 0;
        int totalDepth = 0;
        for (String[] p : POSITIONS) {
            e.setFen(p[1]);
            XqSearch.Result r = e.searchSync(64, ms);
            totalNodes += r.nodes;
            totalDepth += r.depth;
            System.out.printf("%-12s depth=%2d nodes=%8d knps=%6d best=%-5s score=%d%n",
                    p[0], r.depth, r.nodes, (r.nodes * 1000L / Math.max(1, ms)) / 1000L,
                    r.best(), r.bestScore());
        }
        System.out.println("TOTAL depth=" + totalDepth + " nodes=" + totalNodes
                + " avgDepth=" + String.format("%.2f", totalDepth / (double) POSITIONS.length));

    }
}
