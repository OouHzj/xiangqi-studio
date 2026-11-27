import hsh.ou.zz.XqSearch;

/**
 * 搜索效率闸门（第 35 个入口）。
 *
 * <p>`XqBench` 看的是"固定时间能搜多深"，受机器负载影响，不能当断言。这里换成**固定深度**：
 * 到得了目标层数、且节点数不超过上限——前者保证没退化，后者保证没为了深度乱烧节点。
 *
 * <p>上限取的是实测值 +25%，不是拍脑袋：MultiPV=3 会把三条根着法都搜满，节点量本来就大。
 * 将来真有优化（节点明显下降），把上限往下调即可；要是忽然超了，就是搜索退化的信号。
 */
public class BenchTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static final String[][] POSITIONS = {
            {"start", "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1", "1460000"},
            {"mid-open", "r1bakab1r/9/1cn3nc1/p1p1p1p1p/9/9/P1P1P1P1P/1CN3NC1/9/R1BAKAB1R w - - 0 1", "830000"},
            {"cannon-fork", "1nbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1", "540000"},
            {"endgame", "4k4/9/9/9/9/9/9/4C4/9/3K1C3 w - - 0 1", "128000"},
    };

    public static void main(String[] args) {
        int target = 8;
        long total = 0;
        int maxJump = 0;
        for (String[] p : POSITIONS) {
            XqSearch s = new XqSearch(null);
            s.setFen(p[1]);
            s.setMultiPv(3);
            XqSearch.Result r = s.searchSync(target, 120000L);
            long ceiling = Long.parseLong(p[2]);
            check("depth-" + p[0], r.depth >= target, "depth=" + r.depth);
            check("nodes-" + p[0], r.nodes <= ceiling, "nodes=" + r.nodes + " ceiling=" + ceiling);
            check("best-legal-" + p[0], r.best() != null && r.best().length() == 4, "best=" + r.best());
            // 速度兜底：固定深度跑不动说明有退化（真机上加载这条上限留了 3 倍余量）
            check("speed-" + p[0], r.millis < 3000, "ms=" + r.millis);
            // 稳定性观测：相邻两层根分数跳变（只打印，不做断言——不同局面本来就差很多）
            System.out.println("    jump=" + r.maxJump);
            maxJump = Math.max(maxJump, r.maxJump);
            System.out.println("  " + p[0] + ": depth=" + r.depth + " nodes=" + r.nodes
                    + " (" + (r.nodes * 100 / ceiling) + "% of ceiling)"
                    + " ms=" + r.millis);
            total += r.nodes;
        }
        // 总量上限：单局面上限可以被"局面之间挪工作量"糊弄过去，总和不会
        check("nodes-total", total <= 2_650_000L, "total=" + total);
        System.out.println("  total=" + total + " jumpMax=" + maxJump + "cp");

        if (fails > 0) {
            System.out.println("BENCH_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BENCH_PASS");
    }
}
