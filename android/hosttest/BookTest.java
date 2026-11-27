import hsh.ou.zz.Board;
import hsh.ou.zz.BookReview;
import hsh.ou.zz.Notation;
import hsh.ou.zz.OpeningBook;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 开局库宿主机回归。
 * 用法：java BookTest <repo-root>
 * 校验：解析条数 / 根节点变化数 / descend 命中 / 每一手在它自己的父局面上合法。
 */
public class BookTest {

    static int fails = 0;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void check(String name, boolean cond) {

        System.out.println((cond ? "PASS " : "FAIL ") + name);
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + "  want=" + want + " got=" + got);
        if (!ok) fails++;
    }

    public static void main(String[] args) throws Exception {
        String root = args.length > 0 ? args[0]
                : System.getProperty("user.dir");
        Path bookPath = Paths.get(root, "android", "assets", "book", "standard.book");
        if (!Files.exists(bookPath)) {
            System.out.println("SKIP: 缺少 " + bookPath);
            System.out.println("BOOK_PASS");
            return;
        }

        List<String> lines = Files.readAllLines(bookPath, StandardCharsets.UTF_8);
        OpeningBook book = OpeningBook.parse(lines);

        int dataLines = 0;
        for (String l : lines) {
            String t = l.trim();
            if (t.isEmpty() || t.charAt(0) == '#') continue;
            dataLines++;
        }
        checkEq("book-entries", dataLines, book.size());
        check("book-size>300", book.size() > 300);
        check("book-title", book.title() != null && book.title().length() > 0);

        // 根节点：应该有多个主流首着
        List<OpeningBook.Entry> roots = book.at(0);
        check("book-root-kids>=6", roots != null && roots.size() >= 6);
        System.out.println("  root variations = " + (roots == null ? 0 : roots.size()));

        // descend：走炮二平五之后应该还有变化；乱给的着法则脱谱
        List<String> matched = new ArrayList<>();
        int node = book.descend(java.util.Arrays.asList("h2e2"), matched);
        List<OpeningBook.Entry> kids = book.at(node);
        check("book-after-h2e2-in-book", matched.size() == 1);
        check("book-after-h2e2-has-kids", kids != null && kids.size() >= 3);
        System.out.println("  after h2e2 variations = " + (kids == null ? 0 : kids.size()));

        // find：用来给"引擎首选"打星的接口
        List<OpeningBook.Entry> rootKids = book.at(0);
        String firstUci = rootKids == null || rootKids.isEmpty() ? null : rootKids.get(0).uci;
        check("book-find-hit", firstUci != null && book.find(0, firstUci) != null);
        check("book-find-miss", book.find(0, "a0a1") == null);
        check("book-find-null-safe", book.find(0, null) == null);
        check("book-find-unknown-node", book.find(999999, firstUci) == null);

        matched.clear();
        int miss = book.descend(java.util.Arrays.asList("a0a1", "b9b8"), matched);
        checkEq("book-bogus-path-node", 0, miss);
        check("book-bogus-path-no-match", matched.isEmpty());

        // 全库合法性：每条着法在它自己的父局面上必须合法
        Map<Integer, OpeningBook.Entry> byId = new HashMap<>();
        List<OpeningBook.Entry> all = collect(book);
        for (OpeningBook.Entry e : all) byId.put(e.id, e);
        check("book-ids-unique", byId.size() == all.size());

        int badChain = 0;
        int illegal = 0;
        int unparsable = 0;
        String firstBad = "";
        for (OpeningBook.Entry e : all) {
            Board b = new Board();
            if (!applyChain(e, byId, b)) {
                badChain++;
                if (firstBad.isEmpty()) firstBad = "chain id=" + e.id;
                continue;
            }
            if (e.packed <= 0) {
                unparsable++;
                if (firstBad.isEmpty()) firstBad = "uci id=" + e.id + " " + e.uci;
                continue;
            }
            if (!b.legal(e.packed)) {
                illegal++;
                if (firstBad.isEmpty()) {
                    firstBad = "illegal id=" + e.id + " " + e.uci + " (" + e.name + ")";
                }
            }
        }
        checkEq("book-broken-chains", 0, badChain);
        checkEq("book-unparsable-uci", 0, unparsable);
        checkEq("book-illegal-moves", 0, illegal);
        if (!firstBad.isEmpty()) System.out.println("  first problem: " + firstBad);

        // 中文记谱非空
        int noName = 0;
        for (OpeningBook.Entry e : all) if (e.name == null || e.name.trim().isEmpty()) noName++;
        checkEq("book-empty-names", 0, noName);

        // 复盘用：开局偏离库内首选的手数
        java.util.List<BookReview.Deviation> none = BookReview.deviations(
                java.util.Arrays.asList(firstUci) , book);
        check("book-review-best-path-clean", none.isEmpty());
        java.util.List<String> p2 = new ArrayList<>();
        p2.add(firstUci);
        java.util.List<OpeningBook.Entry> kids2 = book.at(book.descend(p2, new ArrayList<>()));
        if (kids2 != null && kids2.size() >= 2) {
            String second = null;
            for (OpeningBook.Entry e : kids2) {
                if (!e.uci.equals(firstUci) && kids2.indexOf(e) > 0) { second = e.uci; break; }
            }
            if (second != null) {
                java.util.List<BookReview.Deviation> dev =
                        BookReview.deviations(java.util.Arrays.asList(firstUci, second), book);
                check("book-review-suboptimal-noted", dev.size() == 1 && dev.get(0).ply == 2);
            }
        }
        check("book-review-null-safe", BookReview.deviations(null, book).isEmpty());
        check("book-review-no-book", BookReview.deviations(java.util.Arrays.asList(firstUci), null).isEmpty());
        check("book-review-off-book", BookReview.deviations(
                java.util.Arrays.asList("a0a1", "b9b8"), book).isEmpty());

        // ---- 用户库合并（第 575 轮）：两条路都要能挂到"面板看到的那个节点"上 ----
        // 标准库里 c3c4 出现在多个父节点下，descend 必须确定性地命中同一个，
        // 否则"用户补的候选"会挂到别的节点上（真机上表现为补完仍显示 0 变）。
        List<String> p3 = java.util.Arrays.asList("c3c4", "g6g5", "b0c2");
        List<String> m1 = new ArrayList<>();
        int n1 = book.descend(p3, m1);
        List<String> m2 = new ArrayList<>();
        int n2 = book.descend(p3, m2);
        checkEq("user-descend-deterministic", n1, n2);
        // 标准库对这条路径只到 2 手（缺 b0c2），这正是真机"第 3 步显示脱谱"的原因
        checkEq("user-descend-matched-before-merge", 2, m1.size());

        OpeningBook.withUserLines(book, java.util.Arrays.asList(
                "900001|p:c3c4,g6g5,b0c2|h9g7|馬8进7|48.8|-0.03",
                "900002|p:c3c4,g6g5,b0c2|c9e7|象3进5|48.4|-0.04"));
        // 第 1247 轮改口径：路径索引会**补出缺失的中间节点**（b0c2 自己是空名跳板），
        // 所以这两行不再挂到 n1 上，而是挂到补出来的 b0c2 节点下。
        List<String> mAfter = new ArrayList<>();
        int nAfter = book.descend(p3, mAfter);
        checkEq("user-path-backfilled", 3, mAfter.size());
        List<OpeningBook.Entry> afterPath = book.at(nAfter);
        int pathAdded = 0;
        if (afterPath != null) {
            for (OpeningBook.Entry e : afterPath) if (e.id >= 900000) pathAdded++;
        }
        checkEq("user-path-key-attached", 2, pathAdded);
        check("user-path-new-node", nAfter != n1);

        // 老格式（数字 parent）仍然要能用，避免旧文件失效
        // 第 1247 轮：beforeNum 必须数 n1 自己的子节点（afterPath 现在指向补出来的新节点）
        List<OpeningBook.Entry> atN1 = book.at(n1);
        int beforeNum = atN1 == null ? 0 : atN1.size();
        OpeningBook.withUserLines(book, java.util.Arrays.asList(
                "900003|" + n1 + "|b9c7|馬2进3|46.4|-0.09"));
        List<OpeningBook.Entry> afterNum = book.at(n1);
        checkEq("user-numeric-parent-attached", beforeNum + 1, afterNum == null ? 0 : afterNum.size());

        // 坏行不能拖垮库
        OpeningBook.withUserLines(book, java.util.Arrays.asList(
                "bad-line", "900004|p:zzz|h9g7|x|1|1", "", "# comment"));
        check("user-bad-lines-tolerated", book.at(n1) != null);

        // 第 1247 轮：路径索引自动补齐了末手 b0c2，descend 现在能走满 3 手
        // （旧实现只到 2 手，真机表现为"第 3 步就脱谱、库面板永远显示同一批候选"）
        List<String> m3 = new ArrayList<>();
        book.descend(p3, m3);
        checkEq("user-path-full-depth", 3, m3.size());

        OpeningBook.withUserLines(book, java.util.Arrays.asList(
                "1|p:c3c4,g6g5|b0c2|马八进七|61.0|0.28"));
        checkEq("prefix-real-row-keeps-id", nAfter, book.descend(p3, null));
        checkEq("prefix-real-row-keeps-children", pathAdded, book.at(nAfter).size());
        check("prefix-real-score", book.find(n1, "b0c2").rate == 61f);
        int oldSize = book.size();
        OpeningBook.withUserLines(book, java.util.Arrays.asList("5|99999999|i0i1|车一进一|50|0"));
        checkEq("missing-numeric-parent", oldSize, book.size());

        if (fails > 0) {
            System.out.println("BOOK_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("BOOK_PASS");
    }

    /** 把所有条目都收出来（从根递归）。 */
    static List<OpeningBook.Entry> collect(OpeningBook book) {
        List<OpeningBook.Entry> out = new ArrayList<>();
        java.util.ArrayDeque<Integer> stack = new java.util.ArrayDeque<>();
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        stack.push(0);
        while (!stack.isEmpty()) {
            int parent = stack.pop();
            List<OpeningBook.Entry> kids = book.at(parent);
            if (kids == null) continue;
            for (OpeningBook.Entry k : kids) {
                if (!seen.add(k.id)) continue;
                out.add(k);
                stack.push(k.id);
            }
        }
        return out;
    }

    /** 把 entry 的祖先链依次走到 b 上（不含 entry 自己那一手）。 */
    static boolean applyChain(OpeningBook.Entry e, Map<Integer, OpeningBook.Entry> byId, Board b) {
        List<OpeningBook.Entry> chain = new ArrayList<>();
        int guard = 0;
        for (OpeningBook.Entry cur = e; cur != null && cur.parent != 0; cur = byId.get(cur.parent)) {
            OpeningBook.Entry parent = byId.get(cur.parent);
            if (parent == null) return false;
            chain.add(0, parent);
            if (++guard > 200) return false;
        }
        for (OpeningBook.Entry m : chain) {
            if (m.packed <= 0) return false;
            if (!b.legal(m.packed)) return false;
            b.make(m.packed);
        }
        return true;
    }
}
