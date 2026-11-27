import hsh.ou.zz.Board;
import hsh.ou.zz.GameTree;
import hsh.ou.zz.Notation;

/** 宿主端回归：棋规、中文记谱、着法树。直接编 src 下的类用 java 跑，不需要 Android。 */
public class RuleTest {
    static int pass, fail;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("  PASS " + name); }
        else { fail++; System.out.println("  FAIL " + name); }
    }

    static void eq(String name, Object got, Object want) {
        boolean ok = want.equals(got);
        if (ok) { pass++; System.out.println("  PASS " + name + " = " + got); }
        else { fail++; System.out.println("  FAIL " + name + ": got " + got + " want " + want); }
    }

    static int at(int rank, int file) { return rank * 9 + file; }

    static int pack(int fr, int ff, int tr, int tf) { return at(fr, ff) * 90 + at(tr, tf); }

    public static void main(String[] args) {
        System.out.println("== 棋规 ==");
        Board b = new Board();
        eq("开局 FEN", b.fen(),
                "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1");
        eq("开局红方可走法数", b.genMoves(true).size(), 44);
        java.util.List<Integer> legal = b.legalMoves();
        eq("开局合法着法数", legal.size(), 44);
        check("非法编码", !b.legal(-1) && !b.legal(8100));
        for (int i = 1; i < legal.size(); i++) {
            int previous = legal.get(i - 1), next = legal.get(i);
            boolean cap = b.sq[previous % 90] != 0, nextCap = b.sq[next % 90] != 0;
            if ((cap == nextCap && previous >= next) || (!cap && nextCap))
                throw new AssertionError("候选次序 " + previous + "/" + next);
        }
        check("炮二平五合法", b.legal(pack(7, 7, 7, 4)));
        check("车不能瞬移到 e2", !b.legal(pack(9, 0, 7, 4)));
        check("红相 9,2 -> 7,0 合法", b.legal(pack(9, 2, 7, 0)));
        check("红仕 9,3 -> 8,4 合法", b.legal(pack(9, 3, 8, 4)));

        int[] before = b.sq.clone();
        for (int m : b.genMoves(true)) b.legal(m);
        boolean same = true;
        for (int i = 0; i < 90; i++) if (before[i] != b.sq[i]) same = false;
        check("枚举目标后棋盘不变(子力守恒)", same);

        Board f = new Board();
        check("FEN 往返一致", f.fromFen(b.fen()) && f.fen().equals(b.fen()));
        check("FEN 拒绝坏输入", !f.fromFen("9/9/9/9/9/9/9/9/9 w"));

        System.out.println("== 中文记谱 ==");
        Board r = new Board();
        eq("炮二平五", Notation.san(r, at(7, 7), at(7, 4)), "炮二平五");
        eq("炮八平七", Notation.san(r, at(7, 1), at(7, 2)), "炮八平七");
        eq("马二进三", Notation.san(r, at(9, 7), at(7, 6)), "马二进三");
        eq("马八进七", Notation.san(r, at(9, 1), at(7, 2)), "马八进七");
        eq("兵七进一", Notation.san(r, at(6, 2), at(5, 2)), "兵七进一");
        eq("兵三进一", Notation.san(r, at(6, 6), at(5, 6)), "兵三进一");
        eq("相三进五", Notation.san(r, at(9, 6), at(7, 4)), "相三进五");
        eq("仕四进五", Notation.san(r, at(9, 5), at(8, 4)), "仕四进五");
        eq("帅五进一", Notation.san(r, at(9, 4), at(8, 4)), "帅五进一");
        eq("车九平八", Notation.san(r, at(9, 0), at(9, 1)), "车九平八");

        Board blk = new Board();
        blk.make(pack(7, 7, 7, 4));
        eq("黑方 马8进7", Notation.san(blk, at(0, 7), at(2, 6)), "马8进7");
        eq("黑方 卒7进1", Notation.san(blk, at(3, 6), at(4, 6)), "卒7进1");
        eq("黑方 炮8平5", Notation.san(blk, at(2, 7), at(2, 4)), "炮8平5");
        eq("黑方 车9进1", Notation.san(blk, at(0, 8), at(1, 8)), "车9进1");
        eq("黑方 车1进1", Notation.san(blk, at(0, 0), at(1, 0)), "车1进1");

        Board amb = new Board();
        check("双车同列局面可读", amb.fromFen("4k4/9/9/9/9/9/9/4R4/4R4/4K4 w - - 0 1"));
        eq("前车进一", Notation.san(amb, at(7, 4), at(6, 4)), "前车进一");
        eq("后车平六", Notation.san(amb, at(8, 4), at(8, 3)), "后车平六");

        Board three = new Board();
        check("双兵同列带旁兵可读", three.fromFen("4k4/9/9/4P4/9/4P3P/9/9/9/4K4 w - - 0 1"));
        eq("同列取后", Notation.san(three, at(5, 4), at(4, 4)), "后兵进一");
        eq("同列取前", Notation.san(three, at(3, 4), at(2, 4)), "前兵进一");

        System.out.println("== 着法树 ==");
        GameTree t = new GameTree();
        check("走 炮二平五", t.play(pack(7, 7, 7, 4)));
        check("走 马8进7", t.play(pack(0, 7, 2, 6)));
        check("走 马二进三", t.play(pack(9, 7, 7, 6)));
        eq("路径长度", t.path().size(), 3);
        eq("UCI 路径", String.join(" ", t.uciPath()), "h2e2 h9g7 h0g2");
        eq("当前节点 san", t.cur.san, "马二进三");
        t.back();
        check("重走已有变着成功", t.play(pack(9, 7, 7, 6)));
        eq("变着未被复制", t.cur.parent.children.size(), 1);
        t.back();
        eq("回退后 san", t.cur.san, "马8进7");
        check("变着：改走 兵三进一", t.play(pack(6, 6, 5, 6)));
        eq("父节点两个孩子", t.cur.parent.children.size(), 2);
        eq("变着后路径", String.join(" ", t.uciPath()), "h2e2 h9g7 g3g4");
        t.first();
        eq("回到根", t.cur == t.root, true);
        eq("盘面复原", t.board.fen(), new Board().fen());
        t.last();
        eq("沿主变走到底", t.path().size(), 3);
        check("删除当前节点", t.deleteCurrent());
        eq("删除后步数", t.path().size(), 2);
        check("gotoNode 跳回变着", t.gotoNode(t.cur.children.get(0)));
        eq("跳转后轮到黑方", t.board.redToMove, false);
        eq("重复局面计数(开局)", new GameTree().repetitionCount(), 1);

        eq("UCI 解析", Notation.uciToPacked("h2e2"), pack(7, 7, 7, 4));
        eq("UCI 反解", Notation.packedToUci(pack(7, 7, 7, 4)), "h2e2");
        eq("导出首行是根局面", t.export().split("\n")[0].startsWith("#fen|"), true);
        eq("导出的第二步是着法", t.export().split("\n")[1], "1|0|h2e2|炮二平五||0|0");

        System.out.println();
        // 变着不影响"路径重放"：先在根下开一条支线，再在主线里继续走，path 必须是各自那条链
        hsh.ou.zz.GameTree tv = new hsh.ou.zz.GameTree();
        int mv1 = hsh.ou.zz.Notation.uciToPacked("h2e2");
        int mv2 = hsh.ou.zz.Notation.uciToPacked("b2e2");
        tv.play(mv1);                       // 主线第一步
        tv.gotoNode(tv.root);              // 回到根，另开一支
        tv.play(mv2);                       // 变着：炮八平五
        check("variant-path-len", tv.path().size() == 1);
        check("variant-path-uci", hsh.ou.zz.Notation.packedToUci(tv.path().get(0).packed).equals("b2e2"));
        check("variant-no-false-repetition", tv.repetitionVerdict() == null);
        System.out.println(fail == 0 ? "ALL_PASS " + pass + " 条" : "FAILED " + fail + " / " + (pass + fail));
        if (fail > 0) System.exit(1);
    }
}
