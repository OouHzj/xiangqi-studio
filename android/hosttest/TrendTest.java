import hsh.ou.zz.Trend;

/**
 * 走势文字化闸门（纯逻辑）。
 *
 * <p>重点是"没测过"和"均势"必须区分：缺失评分用 {@link Trend#MISSING}，
 * 不能被当成 0 分把曲线拉平，也不能让整段"没测"混进走势里。
 */
public class TrendTest {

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
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        final int M = Trend.MISSING;

        // 1) 空输入 / 全缺失：不产出任何文字
        checkEq("empty-describe", "", Trend.describe(new int[0], 5, 80));
        checkEq("null-describe", "", Trend.describe(null, 5, 80));
        checkEq("all-missing", "", Trend.describe(new int[]{M, M, M, M, M, M}, 5, 80));
        check("empty-buckets", Trend.buckets(new int[0], 5).length == 0);

        // 2) 分段平均：0..4 一手一段
        int[] byPly = {0, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100};
        int[] b = Trend.buckets(byPly, 5);
        check("bucket-count", b.length == 3, "len=" + b.length);
        check("bucket-0", b[0] == 20, "got=" + b[0]);   // (0+10+20+30+40)/5
        check("bucket-1", b[1] == 70, "got=" + b[1]);   // (50..90)/5
        check("bucket-2", b[2] == 100, "got=" + b[2]);  // 只有 100

        // 3) 缺失不参与平均：index 4 的 200 属于第 1 段，第 2 段全缺失
        int[] sparse = {M, M, M, M, 200, M, M, M, M, M};
        int[] sb = Trend.buckets(sparse, 5);
        check("sparse-bucket0-value", sb[0] == 200, "got=" + sb[0]);
        check("sparse-bucket1-missing", sb[1] == M, "got=" + sb[1]);

        // 4) 走势文字：段数与区间标注
        String text = Trend.describe(byPly, 5, 80);
        check("describe-has-走势", text.startsWith("走势："), text);
        check("describe-first-bucket", text.replace(" ", "").contains("1-5手+0.20"), text);   // 标签改成定宽后多了空格，断言忽略空白
        check("describe-second-bucket", text.contains("6-10 手 +0.70"), text);

        // 5) 转折：20 → 300 差 280cp 应当被点名
        int[] jump = {0, 0, 0, 0, 0, 0, 300, 300, 300, 300, 300};
        String jt = Trend.describe(jump, 5, 80);
        check("turn-detected", jt.contains("关键转折"), jt);
        check("turn-plies", jt.contains("第 6 手起"), jt);

        // 6) 阈值以下的波动不算转折
        int[] flat = {0, 0, 0, 0, 0, 0, 30, 30, 30, 30, 30};
        check("small-swing-no-turn", !Trend.describe(flat, 5, 80).contains("关键转折"),
                Trend.describe(flat, 5, 80));

        // 区间标签定宽：1-5 与 11-15 长度相同，报告里才不会错位
        checkEq("trend-label-width", hsh.ou.zz.Trend.label(0, 5).length(), hsh.ou.zz.Trend.label(2, 5).length());
        check("trend-label-text", hsh.ou.zz.Trend.label(0, 5).contains("1"), hsh.ou.zz.Trend.label(0, 5));

        hsh.ou.zz.GameTree tree = new hsh.ou.zz.GameTree();
        tree.play(hsh.ou.zz.Notation.uciToPacked("h2e2"));
        tree.cur.engineCp = 110;
        tree.cur.engineDepth = 17;
        tree.back();
        tree.play(hsh.ou.zz.Notation.uciToPacked("b2e2"));
        tree.cur.engineDepth = 16;
        check("same-ply-distinct-branches", java.util.Arrays.equals(
                Trend.scores(tree.currentLine()), new int[]{M, 0}));
        tree.first();
        check("root-retains-main-continuation", java.util.Arrays.equals(
                Trend.scores(tree.currentLine()), new int[]{M, 110}));
        checkEq("isolated-score-no-drop", -1, Trend.worstDrop(new int[]{100, M, -130}));
        checkEq("zero-is-measured", 2, Trend.worstDrop(new int[]{M, 0, -125}));

        tree.root.engineDepth = 16;
        tree.root.engineCp = 200;
        tree.newGame();
        check("new-game-clears-root-score", Trend.scores(tree.currentLine())[0] == M);

        if (fails > 0) {
            System.out.println("TREND_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("TREND_PASS");
    }
}
