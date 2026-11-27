import hsh.ou.zz.EngineAgreement;
import hsh.ou.zz.GameTree;
import hsh.ou.zz.Notation;

import java.util.ArrayList;
import java.util.List;

/**
 * 「引擎首选吻合率」闸门。
 *
 * <p>关键在**分母**：只算父局面确实被分析过的手。把"没测"当"没走对"，指标就假了。
 */
public class EngineAgreementTest {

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

    public static void main(String[] args) {
        // 造一条主变：1) h2e2（父首选就是它）2) h9g7（父首选不是它）3) b0c2（父没测）
        GameTree tree = new GameTree();
        int h2e2 = Notation.uciToPacked("h2e2");
        int h9g7 = Notation.uciToPacked("h9g7");
        int b0c2 = Notation.uciToPacked("b0c2");

        tree.play(h2e2);
        tree.root.engineBest = Notation.packedToUci(h2e2);       // 根局面首选 = h2e2 → 命中
        tree.play(h9g7);
        tree.cur.parent.engineBest = Notation.packedToUci(b0c2); // 第 1 手局面首选 = b0c2 → 不命中
        tree.play(b0c2);
        // 第 2 手局面没测过（engineBest 为 null）

        List<GameTree.Node> path = tree.path();
        EngineAgreement.Stat st = EngineAgreement.of(path);
        checkEq("measured-count", 2, st.measured);
        checkEq("hits-count", 1, st.hits);
        checkEq("percent", 50, st.percent());
        checkEq("text", "1/2 手（50%）", st.text());

        // 一条都没测过：分母 0，不能算 0%
        GameTree fresh = new GameTree();
        fresh.play(h2e2);
        EngineAgreement.Stat none = EngineAgreement.of(fresh.path());
        checkEq("none-measured", 0, none.measured);
        checkEq("none-percent", 0, none.percent());
        checkEq("none-text", "—（还没有分析数据）", none.text());

        // null / 空
        checkEq("null-safe", 0, EngineAgreement.of(null).measured);
        checkEq("empty-safe", 0, EngineAgreement.of(new ArrayList<GameTree.Node>()).measured);

        if (fails > 0) {
            System.out.println("AGREEMENT_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("AGREEMENT_PASS");
    }
}
