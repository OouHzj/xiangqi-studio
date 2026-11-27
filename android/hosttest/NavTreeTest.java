import hsh.ou.zz.Board;
import hsh.ou.zz.GameText;
import hsh.ou.zz.TacticGap;
import hsh.ou.zz.Trend;
import hsh.ou.zz.GameTree;
import hsh.ou.zz.Notation;

/**
 * 着法树分支闸门（导航面板"变着可切换"的地基）。
 *
 * <p>界面上的"变着"就是同一父节点下的兄弟节点；点它会走 `gotoNode`（先退到公共祖先再前进）。
 * 这条路径以前只在主变上跑过，所以这里专门造两条分支来钉：
 * 主变 / 变着能互相切、切过去盘面要对、路径长度要对。
 */
public class NavTreeTest {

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
        // 手数语义：path() 只含着法节点（不含根），size() 就是手数——别再减一
        hsh.ou.zz.GameTree pt = new hsh.ou.zz.GameTree();
        check("ply-semantics-empty", pt.path().isEmpty());
        pt.play(hsh.ou.zz.Notation.uciToPacked("h2e2"));
        check("ply-semantics-one", pt.path().size() == 1, "size=" + pt.path().size());
        pt.play(hsh.ou.zz.Notation.uciToPacked("h9g7"));
        check("ply-semantics-two", pt.path().size() == 2, "size=" + pt.path().size());
        check("plies-method-two", pt.plies() == pt.path().size(), "plies=" + pt.plies());
        check("plies-method-root", new hsh.ou.zz.GameTree().plies() == 0, "");
        GameTree tree = new GameTree();
        tree.newGame();

        int main1 = Notation.uciToPacked("h2e2");   // 炮二平五
        int alt1 = Notation.uciToPacked("b2e2");    // 炮八平五（另一条分支）
        int main2 = Notation.uciToPacked("h9g7");   // 马8进7

        check("play-main1", tree.play(main1));
        GameTree.Node mainNode = tree.cur;
        check("play-main2", tree.play(main2));
        GameTree.Node mainNode2 = tree.cur;

        // 退回根节点（两步：main2 → main1 → root），再走另一条第一手
        check("back-to-main1", tree.back() && tree.cur == mainNode);
        check("back-to-root", tree.back() && tree.cur == tree.root);
        check("play-alt1", tree.play(alt1));
        GameTree.Node altNode = tree.cur;
        check("root-has-two-children", tree.root.children.size() == 2, "size=" + tree.root.children.size());

        String fenAfterMain = after(tree, main1);
        String fenAfterAlt = after(tree, alt1);
        check("branches-differ", !fenAfterMain.equals(fenAfterAlt));

        // 切回主变
        check("goto-main1", tree.gotoNode(mainNode));
        checkEq("cur-is-main1", mainNode, tree.cur);
        checkEq("main1-fen", fenAfterMain, tree.board.fen());
        checkEq("main1-path-len", 1, tree.path().size());

        // 再切到变着
        check("goto-alt1", tree.gotoNode(altNode));
        checkEq("alt1-fen", fenAfterAlt, tree.board.fen());
        checkEq("alt1-path-len", 1, tree.path().size());

        // 从变着直接跳到主变的第二手（跨分支跳转要能走通）
        check("goto-main2-from-alt", tree.gotoNode(mainNode2));
        checkEq("main2-path-len", 2, tree.path().size());
        checkEq("main2-san", "马8进7", tree.cur.san);

        // childWith 找到的是同一条边，不会新建节点
        check("child-with-reuses", tree.root.children.size() == 2, "size=" + tree.root.children.size());

        // 删除分支：切到变着后删掉它，根节点应该只剩主变，指针回到根、盘面回开局
        check("delete-goto-alt", tree.gotoNode(altNode));
        check("delete-current", tree.deleteCurrent());
        checkEq("delete-children-left", 1, tree.root.children.size());
        checkEq("delete-cur-is-root", tree.root, tree.cur);
        checkEq("delete-board-back-to-start", new Board().fen(), tree.board.fen());

        // 删中间节点：主变里删掉第二手，连带子树一起没，指针回到第一手
        check("delete-goto-main2", tree.gotoNode(mainNode2));
        GameTree.Node first = tree.root.children.get(0);
        check("delete-mid", tree.deleteCurrent());
        checkEq("delete-mid-cur", first, tree.cur);
        checkEq("delete-mid-children", 0, tree.cur.children.size());
        checkEq("delete-mid-board", fenAfterMain, tree.board.fen());

        // 根节点不能删
        check("delete-root-refused", tree.gotoNode(tree.root) && !tree.deleteCurrent());

        // 棋谱往返：带变着 + 注释导出，再导入到一棵新树，结构与注释都要还原
        tree.gotoNode(tree.root);
        int a1 = Notation.uciToPacked("h2e2");
        int a2 = Notation.uciToPacked("h9g7");
        tree.play(a1);
        tree.cur.comment = "中炮";
        tree.play(a2);
        tree.back();
        tree.back();
        tree.play(Notation.uciToPacked("b0c2"));   // 根节点下的第二条分支
        String dump1 = tree.export();
        check("export-has-fen-header", dump1.startsWith("#fen|"), dump1.length() > 40 ? dump1.substring(0, 20) : dump1);

        GameTree copy = new GameTree();
        int n1 = copy.importText(dump1);
        check("import-count", n1 == 3, "n=" + n1);
        checkEq("import-root-children", tree.root.children.size(), copy.root.children.size());
        checkEq("import-roundtrip-text", dump1.trim(), copy.export().trim());
        check("import-comment-kept", "中炮".equals(copy.root.children.get(0).comment),
                "comment=" + copy.root.children.get(0).comment);

        // 脏数据：坏行/非法着法只丢它那一支，别把整份棋谱废掉
        GameTree dirty = new GameTree();
        int n2 = dirty.importText("#fen|" + new Board().fen() + "\n1|0|h2e2|炮二平五|\n2|1|zzzz|坏棋|\n3|0|b2e2|炮八平五|好");
        check("import-skips-dirty", n2 == 2, "n=" + n2);
        check("import-garbage-safe", new GameTree().importText("乱七八糟") == 0);
        check("import-null-safe", new GameTree().importText(null) == 0);

        // 老格式（FEN|/TURN| 头、无 #fen|）必须还能打开
        String legacy = "FEN|rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR\n"
                + "TURN|w\n"
                + "1|0|h2e2|炮二平五|老注释\n"
                + "2|1|h9g7|马8进7|\n";
        check("legacy-looks-like-record", GameText.looksLikeRecord(legacy));
        String norm = GameText.normalize(legacy);
        check("legacy-normalized-header", norm.startsWith("#fen|"), norm.length() > 30 ? norm.substring(0, 30) : norm);
        GameTree old = new GameTree();
        int nOld = old.importText(norm);
        check("legacy-import-count", nOld == 2, "n=" + nOld);
        checkEq("legacy-note-kept", "老注释", old.root.children.get(0).comment);

        // 新格式原样返回（幂等）
        String modern = old.export();
        checkEq("normalize-idempotent", modern, GameText.normalize(modern));
        check("garbage-not-record", !GameText.looksLikeRecord("随便写点什么"));

        // 节点标记（是否来自开局库）与库内分数要能随棋谱往返
        GameTree marked = new GameTree();
        marked.play(Notation.uciToPacked("h2e2"));
        marked.cur.flag |= GameTree.FLAG_BOOK;
        marked.cur.score = 28;
        String dumpMarked = marked.export();
        GameTree back = new GameTree();
        check("marked-import", back.importText(dumpMarked) == 1);
        check("marked-flag-kept", (back.root.children.get(0).flag & GameTree.FLAG_BOOK) != 0);
        checkEq("marked-score-kept", 28, back.root.children.get(0).score);
        // 老格式（只有 5 列）仍要能读，flag/score 用默认值
        GameTree old5 = new GameTree();
        check("old-five-fields-import", old5.importText("#fen|" + new Board().fen() + "\n1|0|h2e2|炮二平五|注\n") == 1);
        checkEq("old-five-fields-flag", 0, old5.root.children.get(0).flag);
        checkEq("old-five-fields-score", 0, old5.root.children.get(0).score);

        GameTree longGame = new GameTree();
        String[] cycle = {"b0c2", "b9c7", "c2b0", "c7b9"};
        for (int i = 0; i < 4096; i++) {
            if (!longGame.play(Notation.uciToPacked(cycle[i % cycle.length]))) {
                throw new AssertionError("deep game at ply " + i);
            }
        }
        String longRecord = longGame.export();
        GameTree importedLongGame = new GameTree();
        checkEq("deep-game-roundtrip-count", 4096, importedLongGame.importText(longRecord));
        check("deep-game-roundtrip-text", longRecord.equals(importedLongGame.export()));
        checkEq("deep-game-root-ply", 0, importedLongGame.plies());

        // 战术落差：搜索掉得多、静态没怎么变 → 才叫漏算
        int M = Trend.MISSING;
        int[] drop = {M, 600, M, 320, M};
        int[] stat = {M, 50, M, 0, M};
        java.util.List<TacticGap.Hit> hits = TacticGap.worst(drop, stat, 300, 2);
        check("gap-count", hits.size() == 2, "n=" + hits.size());
        check("gap-sorted", hits.get(0).ply == 1, hits.get(0).toString());     // 600-50=550 > 320-0=320
        check("gap-plies", hits.get(0).ply == 1 && hits.get(1).ply == 3,
                hits.get(0) + " / " + hits.get(1));
        check("gap-value", hits.get(0).gapCp == 550 && hits.get(1).gapCp == 320,
                hits.get(0).gapCp + " / " + hits.get(1).gapCp);
        check("gap-min-filter", TacticGap.worst(new int[]{M, 200}, new int[]{M, 0}, 300, 2).isEmpty());
        check("gap-zero-drop-ignored", TacticGap.worst(new int[]{M, 0}, new int[]{M, -500}, 300, 2).isEmpty());
        check("gap-null-safe", TacticGap.worst(null, null, 300, 2).isEmpty());

        if (fails > 0) {
            System.out.println("NAVTREE_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("NAVTREE_PASS");
    }

    static String after(GameTree tree, int packed) {
        Board b = new Board();
        b.make(packed);
        return b.fen();
    }
}
