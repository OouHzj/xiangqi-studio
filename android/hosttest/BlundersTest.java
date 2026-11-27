import hsh.ou.zz.Blunders;
import hsh.ou.zz.Trend;

import java.util.List;

/**
 * 失误归属闸门。
 *
 * <p>真机上出现过「红方最大失误：第 4 步 砲7进4」——第 4 手是黑方走的。
 * 老逻辑在每一手都同时算红黑两边的掉分，于是黑方的坏棋混进红方榜单。
 * 这里把"第 1/3/5… 手归红、第 2/4/6… 手归黑"钉成断言。
 */
public class BlundersTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        final int M = Trend.MISSING;

        // 红方视角评分：第 1 手红掉 200（0→-200）、第 2 手黑掉 300（-200→+100）、第 3 手红掉 500（+100→-400）
        int[] byPly = {0, -200, 100, -400};
        List<Blunders.Hit> all = Blunders.top(byPly, 40, 3);

        List<Blunders.Hit> red = Blunders.redOf(all);
        List<Blunders.Hit> black = Blunders.blackOf(all);

        check("red-only-odd", red.size() == 2, "n=" + red.size());
        check("black-only-even", black.size() == 1, "n=" + black.size());
        check("red-plies", red.get(0).ply == 3 && red.get(1).ply == 1, red.toString());
        check("black-ply", black.get(0).ply == 2, black.toString());
        checkEq("red-drop-500", 500, red.get(0).dropCp);
        checkEq("red-drop-200", 200, red.get(1).dropCp);
        checkEq("black-drop-300", 300, black.get(0).dropCp);

        // 门槛：掉分等于阈值不算（严格大于）
        check("threshold-strict", Blunders.top(new int[]{0, -40}, 40, 3).isEmpty());

        // 缺失值不参与
        List<Blunders.Hit> sparse = Blunders.top(new int[]{M, -500, M, -900}, 40, 3);
        check("missing-ignored", sparse.isEmpty(), sparse.toString());

        // 不是失误（分数上升）不记录
        check("no-blunder-flat", Blunders.top(new int[]{0, 10, -10}, 40, 3).isEmpty(), Blunders.top(new int[]{0, 10, -10}, 40, 3).toString());

        // limit 生效
        int[] many = {0, -100, 0, -100, 0, -100, 0, -100};
        List<Blunders.Hit> limited = Blunders.top(many, 40, 2);
        checkEq("limit-total", 4, limited.size());          // 每边各 2 条
        checkEq("limit-red", 2, Blunders.redOf(limited).size());
        checkEq("limit-black", 2, Blunders.blackOf(limited).size());

        // 空/ null 安全
        check("empty-safe", Blunders.top(new int[0], 40, 3).isEmpty());
        check("null-safe", Blunders.top(null, 40, 3).isEmpty());
        check("null-list-safe", Blunders.redOf(null).isEmpty());

        // 报告抬头：时间/手数/走子方/引擎，缺项不能出现 "null"
        String h = hsh.ou.zz.ReportHeader.describe("2026-11-03 23:41", 8, false, "内置引擎",
                "4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1");
        check("header-time", h.contains("2026-11-03 23:41"), h);
        check("header-plies", h.contains("共 8 手"), h);
        check("header-side", h.contains("轮到黑方"), h);
        check("header-engine", h.contains("内置引擎"), h);
        check("header-fen", h.contains("局面 4k4/"), h);
        String h2 = hsh.ou.zz.ReportHeader.describe(null, -3, true, null, null);
        check("header-null-safe", !h2.contains("null"), h2);
        check("header-clamps-plies", h2.contains("共 0 手"), h2);

        // 抬头里的搜索诊断：有数据才写，没数据不要出现 "深度 -1"
        String hd = hsh.ou.zz.ReportHeader.describe("2026-11-04 00:05", 12, true, "内置引擎",
                "4k4/9/9/9/9/9/9/9/9/K8 w - - 0 1", 9, 1142);
        check("header-depth", hd.contains("深度 9"), hd);
        check("header-knps", hd.contains("1142 knps"), hd);
        String hn = hsh.ou.zz.ReportHeader.describe("t", 1, false, null, null, -1, 0);
        check("header-no-depth-when-absent", !hn.contains("深度"), hn);
        check("header-no-knps-when-absent", !hn.contains("knps"), hn);

        if (fails > 0) {
            System.out.println("BLUNDERS_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BLUNDERS_PASS");
    }
}
