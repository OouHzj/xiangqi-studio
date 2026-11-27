import hsh.ou.zz.Board;
import hsh.ou.zz.EvalBreakdown;
import hsh.ou.zz.GameTree;
import hsh.ou.zz.NodeReport;
import hsh.ou.zz.Notation;

/**
 * 单手小结闸门。
 *
 * <p>这一屏的数据全部来自节点上已经记好的字段，点开应瞬时可见；测的是"该显示的都有、
 * 没有数据时别装成 0"。
 */
public class NodeReportTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static GameTree.Node node(String san, int flag, int bookCp, int engineCp, int engineDepth) {
        GameTree.Node n = new GameTree().root;
        n.san = san;
        n.flag = flag;
        n.score = bookCp;
        n.engineCp = engineCp;
        n.engineDepth = engineDepth;
        return n;
    }

    public static void main(String[] args) {
        Board before = new Board();
        int m = Notation.uciToPacked("h2e2");
        Board after = new Board();
        after.make(m);
        EvalBreakdown b1 = EvalBreakdown.of(before);
        EvalBreakdown b2 = EvalBreakdown.of(after);

        // 1) 库 + 引擎都有，且分歧明显
        GameTree.Node n = node("炮二平五", GameTree.FLAG_BOOK, 60, 10, 8);
        String t = NodeReport.build(1, n, b1, b2);
        check("has-ply-and-san", t.startsWith("第 1 手 炮二平五"), t);
        check("marks-book", t.contains("来自开局库"), t);
        check("has-book-score", t.contains("库内分 +0.60"), t);
        check("has-engine-score", t.contains("引擎分 +0.10") && t.contains("深 8"), t);
        check("has-gap", t.contains("相差 50cp") && t.contains("分歧明显"), t);
        check("has-static", t.contains("静态：") && t.contains("变化"), t);

        // 2) 引擎还没分析到 → 明确写"—"，不能显示 0
        GameTree.Node n2 = node("馬8进7", 0, 0, 0, -1);
        String t2 = NodeReport.build(2, n2, b1, b2);
        check("engine-absent-dash", t2.contains("引擎分 —"), t2);
        check("no-book-line", !t2.contains("库内分"), t2);
        check("no-gap-line", !t2.contains("相差"), t2);

        // 3) 只有库分（老节点，没有引擎记录）
        GameTree.Node n3 = node("兵七进一", GameTree.FLAG_BOOK, 16, 0, -1);
        String t3 = NodeReport.build(3, n3, null, null);
        check("book-only", t3.contains("库内分 +0.16") && t3.contains("引擎分 —"), t3);
        check("no-static-when-missing", !t3.contains("静态："), t3);

        // 4) 父局面首选：这一手正是/不是引擎那手
        GameTree tree = new GameTree();
        int h2e2 = Notation.uciToPacked("h2e2");
        int b2e2 = Notation.uciToPacked("b2e2");
        tree.play(h2e2);
        GameTree.Node cur = tree.cur;
        String wasBest = NodeReport.build(1, cur, Notation.packedToUci(h2e2), "炮二平五", b1, b2);
        check("parent-best-match", wasBest.contains("引擎首选：炮二平五（这一手正是首选）"), wasBest);
        String notBest = NodeReport.build(1, cur, Notation.packedToUci(b2e2), "炮八平五", b1, b2);
        check("parent-best-mismatch", notBest.contains("（这一手不是首选）"), notBest);
        String noBest = NodeReport.build(1, cur, null, null, b1, b2);
        check("no-parent-best", !noBest.contains("引擎首选"), noBest);

        // 4b) 诊断行：置换命中率与节点数
        GameTree.Node diagNode = node("炮二平五", GameTree.FLAG_BOOK, 28, 12, 8);
        diagNode.engineTt = 32;
        diagNode.engineNodes = 248049;
        String dt = NodeReport.build(1, diagNode, b1, b2);
        check("diag-tt", dt.contains("置换 32%"), dt);
        check("diag-nodes", dt.contains("节点 248k"), dt);
        GameTree.Node noDiag = node("馬8进7", 0, 0, 0, -1);
        check("diag-absent", !NodeReport.build(2, noDiag, b1, b2).contains("分析："), "");

        // 5) 空节点安全
        check("null-safe", NodeReport.build(1, null, b1, b2).isEmpty());

        if (fails > 0) {
            System.out.println("NODEREPORT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("NODEREPORT_PASS");
    }
}
