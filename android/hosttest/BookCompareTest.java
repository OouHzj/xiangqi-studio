import hsh.ou.zz.BookCompare;
import hsh.ou.zz.Engine;
import hsh.ou.zz.OpeningBook;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 开局库与引擎分数对照闸门。
 *
 * <p>两个要点：① 引擎没给这一手时必须返回 null（界面显示"—"），不能拿 0 顶上去冒充"无分歧"；
 * ② 差值方向是"库 − 引擎"，别写反。
 */
public class BookCompareTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    static Engine.Line line(String uci, int cp) {
        Engine.Line l = new Engine.Line();
        l.score = cp;
        l.depth = 8;
        l.pv = new ArrayList<>();
        l.pv.add(uci);
        return l;
    }

    static OpeningBook.Entry entry(String uci, float score) {
        // OpeningBook.Entry 的构造由 parse 负责；这里用反射前先看它的构造签名
        try {
            java.lang.reflect.Constructor<OpeningBook.Entry> c =
                    OpeningBook.Entry.class.getDeclaredConstructor(int.class, int.class, String.class,
                            String.class, float.class, float.class);
            c.setAccessible(true);
            return c.newInstance(1, 0, uci, uci, 0.5f, score);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    static hsh.ou.zz.GameTree.Node node(String san, int flag, int bookCp, int engineCp, int engineDepth) {
        hsh.ou.zz.GameTree.Node n = new hsh.ou.zz.GameTree().root;   // 借一个节点对象（root 可复用为普通节点）
        n.san = san;
        n.flag = flag;
        n.score = bookCp;
        n.engineCp = engineCp;
        n.engineDepth = engineDepth;
        return n;
    }

    public static void main(String[] args) {
        List<Engine.Line> lines = new ArrayList<>();
        lines.add(line("h2e2", 14));
        lines.add(line("b2e2", 8));
        Map<String, Integer> map = BookCompare.engineScores(lines);

        checkEq("map-size", 2, map.size());
        checkEq("map-value", 14, map.get("h2e2"));

        // 库 +0.28 vs 引擎 +0.14 → 差 +14cp
        Integer d1 = BookCompare.delta(entry("h2e2", 0.28f), map);
        checkEq("delta-value", 14, d1);
        checkEq("delta-text", "Δ+0.14", BookCompare.deltaText(d1));

        // 引擎没给这一手 → null，文本是"—"
        Integer d2 = BookCompare.delta(entry("a0a1", 0.30f), map);
        checkEq("delta-missing-null", null, d2);
        checkEq("delta-missing-text", "—", BookCompare.deltaText(d2));

        // 明显分歧：库 +0.60 vs 引擎 +0.10 → 50cp，超过 30cp 门槛
        Integer d3 = BookCompare.delta(entry("b2e2", 0.60f), map);
        checkEq("delta-notable-value", 52, d3);
        check("delta-notable", BookCompare.notable(d3), "d3=" + d3);
        check("delta-small-not-notable", !BookCompare.notable(d1), "d1=" + d1);

        // null 安全
        checkEq("null-entry", null, BookCompare.delta(null, map));
        checkEq("null-map", null, BookCompare.delta(entry("h2e2", 0.2f), null));
        check("empty-lines-map", BookCompare.engineScores(null).isEmpty());

        // 节点级分歧：只有"引擎测过 + 差值够大"才算
        check("diverges-no-engine", !BookCompare.diverges(28, 0, -1));
        check("diverges-small", !BookCompare.diverges(28, 14, 8));
        check("diverges-big", BookCompare.diverges(28, -40, 8));
        check("diverges-exactly-threshold", BookCompare.diverges(60, 30, 8));
        check("diverges-just-under", !BookCompare.diverges(59, 30, 8));

        // 复盘用：从主变里挑分歧最大的几手
        java.util.List<hsh.ou.zz.GameTree.Node> path = new java.util.ArrayList<>();
        path.add(node("炮二平五", hsh.ou.zz.GameTree.FLAG_BOOK, 28, 12, 8));   // 差 16 → 不算
        path.add(node("馬8进7", 0, 0, 0, 8));                                  // 不是库着法
        path.add(node("炮八平七", hsh.ou.zz.GameTree.FLAG_BOOK, 40, -20, 8));  // 差 60 → 算
        path.add(node("兵七进一", hsh.ou.zz.GameTree.FLAG_BOOK, 16, 10, -1));  // 引擎没测 → 不算
        path.add(node("相三进五", hsh.ou.zz.GameTree.FLAG_BOOK, -10, 40, 7));  // 差 50 → 算
        java.util.List<hsh.ou.zz.BookCompare.Gap> gaps =
                hsh.ou.zz.BookCompare.disagreements(path, 3);
        checkEq("gaps-count", 2, gaps.size());
        checkEq("gaps-first-ply", 3, gaps.get(0).ply);
        checkEq("gaps-second-ply", 5, gaps.get(1).ply);
        checkEq("gaps-limit", 1, hsh.ou.zz.BookCompare.disagreements(path, 1).size());
        checkEq("gaps-null-safe", 0, hsh.ou.zz.BookCompare.disagreements(null, 3).size());

        // 报告口径说明：勾了「只看推荐」就必须写明，不能让用户拿两个基准对照
        check("scope-all", hsh.ou.zz.BookCompare.scopeNote(false).contains("全部库"),
                hsh.ou.zz.BookCompare.scopeNote(false));
        check("scope-strong", hsh.ou.zz.BookCompare.scopeNote(true).contains("30%"),
                hsh.ou.zz.BookCompare.scopeNote(true));

        if (fails > 0) {
            System.out.println("BOOKCOMPARE_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BOOKCOMPARE_PASS");
    }
}
