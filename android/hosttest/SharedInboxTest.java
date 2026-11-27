import hsh.ou.zz.SharedInbox;

/** 分享接收闸门：能从闲聊里挑出 FEN / 棋谱，挑不出就老实返回 null。 */
public class SharedInboxTest {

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
        String fen = "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR";

        // 1) 正常人发来的样子
        checkEq("fen-plain", fen, SharedInbox.extractFen(fen));
        checkEq("fen-in-sentence", fen + " w - - 0 1",
                SharedInbox.extractFen("帮忙看看这个局面 " + fen + " w - - 0 1 谢谢"));
        checkEq("fen-black-to-move", fen + " b - - 4 17",
                SharedInbox.extractFen("黑先：" + fen + " b - - 4 17"));
        checkEq("fen-short-black-to-move", fen + " b", SharedInbox.extractFen(fen + " b"));
        checkEq("fen-different-line", fen, SharedInbox.extractFen(fen + "\nb 页变例"));
        checkEq("fen-with-comma", fen,
                SharedInbox.extractFen("局面：" + fen + "，轮到红走"));

        // 2) 不是 FEN 的东西不能被误判
        checkEq("no-fen", null, SharedInbox.extractFen("今天天气不错"));
        checkEq("shallow-slash", null, SharedInbox.extractFen("a/b/c/d"));
        checkEq("null", null, SharedInbox.extractFen(null));

        // 3) 棋谱：#fen| 之后原样取出
        String rec = "#fen|" + fen + " w - - 0 1\n1|0|h2e2|炮二平五||0|0";
        check("record-found", rec.equals(SharedInbox.extractRecord(rec)), SharedInbox.extractRecord(rec));
        check("record-in-text", SharedInbox.extractRecord("给你 " + rec + " 看看吧").startsWith("#fen|"),
                SharedInbox.extractRecord("给你 " + rec + " 看看吧"));
        checkEq("record-absent", null, SharedInbox.extractRecord("没有棋谱"));

        // 4) looksLikeFen 边界
        check("looks-ok", SharedInbox.looksLikeFen(fen), fen);
        check("looks-bad-chars", !SharedInbox.looksLikeFen("rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNX"), "");
        check("looks-short", !SharedInbox.looksLikeFen("9/9/9"), "");

        // 5) 棋谱文件名：只认纯名字，越界一律拒绝
        checkEq("file-plain", "回放-1104-015238.hsh", SharedInbox.extractFileName("回放-1104-015238.hsh"));
        checkEq("file-in-sentence", "棋谱3148.hsh",
                SharedInbox.extractFileName("你打开 棋谱3148.hsh 看看"));
        checkEq("file-uppercase", "A.HSH", SharedInbox.extractFileName("A.HSH"));
        checkEq("file-traversal", null, SharedInbox.extractFileName("../../etc/passwd.hsh"));
        checkEq("file-abs", null, SharedInbox.extractFileName("/data/data/hsh.ou.zz/x.hsh"));
        checkEq("file-none", null, SharedInbox.extractFileName("没有文件"));

        // 认不出时的提示要能指导操作，不是光说"失败"
        check("failure-hint", hsh.ou.zz.SharedInbox.failureText().contains("单独放一行"),
                hsh.ou.zz.SharedInbox.failureText());

        if (fails > 0) {
            System.out.println("SHAREDINBOX_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("SHAREDINBOX_PASS");
    }
}
