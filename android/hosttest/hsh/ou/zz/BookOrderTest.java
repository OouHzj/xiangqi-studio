package hsh.ou.zz;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 开局库「按分差排序」的断言。
 *
 * <p>放在 `hsh.ou.zz` 包内，是因为 `OpeningBook.Entry` 的构造器是包内可见——
 * 在默认包里 new 不出来（第 363 轮卡住过）。
 */
public final class BookOrderTest {

    private static int fails = 0;

    private static void check(String name, boolean ok, String detail) {
        if (ok) {
            System.out.println("PASS " + name);
        } else {
            System.out.println("FAIL " + name + "  " + detail);
            fails++;
        }
    }

    private static void checkEq(String name, Object want, Object got) {
        check(name, java.util.Objects.equals(want, got), "want=" + want + " got=" + got);
    }

    public static void main(String[] args) {
        List<OpeningBook.Entry> list = new ArrayList<>();
        list.add(new OpeningBook.Entry(1, 0, "a0a1", "一号", 0f, 0f));
        list.add(new OpeningBook.Entry(2, 0, "b0b1", "二号", 0f, 0f));
        list.add(new OpeningBook.Entry(3, 0, "c0c1", "三号", 0f, 0f));

        Map<String, Integer> scores = new HashMap<>();
        scores.put("a0a1", 10);   // 与库内 0 相差 10
        scores.put("b0b1", 90);   // 相差 90 → 应该排第一
        // c0c1 没有实测分 → 应该排最后

        List<OpeningBook.Entry> ordered = BookCompare.orderByDelta(list, scores);
        checkEq("order-size", 3, ordered.size());
        checkEq("order-first", "b0b1", ordered.get(0).uci);
        checkEq("order-last", "c0c1", ordered.get(2).uci);

        // 原列表不能被改动（返回的是副本）
        checkEq("order-no-mutate", "a0a1", list.get(0).uci);

        // 全部缺实测分时保持原序
        List<OpeningBook.Entry> none = BookCompare.orderByDelta(list, new HashMap<>());
        checkEq("order-empty-scores", "a0a1", none.get(0).uci);

        // 口径说明带上排序状态
        check("note-sorted", BookCompare.scopeNote(false, true).contains("已按分差排序"), BookCompare.scopeNote(false, true));
        check("note-plain", !BookCompare.scopeNote(false, false).contains("已按分差排序"), BookCompare.scopeNote(false, false));

        // 分期统计：≤20 开局、≤60 中局、>60 残局
        java.util.List<Integer> plies = java.util.Arrays.asList(3, 12, 25, 44, 61, 90);
        checkEq("phase-3", 2, hsh.ou.zz.PhaseStats.count(plies)[0]);
        checkEq("phase-25", 2, hsh.ou.zz.PhaseStats.count(plies)[1]);
        checkEq("phase-61", 2, hsh.ou.zz.PhaseStats.count(plies)[2]);
        check("phase-empty", hsh.ou.zz.PhaseStats.line(new int[]{0, 0, 0}).isEmpty(), "");
        check("phase-line", hsh.ou.zz.PhaseStats.line(new int[]{1, 2, 3}).contains("中局 2"),
                hsh.ou.zz.PhaseStats.line(new int[]{1, 2, 3}));

        // PGN 着法体：ICCS + 中文注释，空局只有 `*`
        check("pgn-empty", "*".equals(hsh.ou.zz.PgnBody.of(java.util.Collections.emptyList(), null)), hsh.ou.zz.PgnBody.of(java.util.Collections.emptyList(), null));
        String pgn1 = hsh.ou.zz.PgnBody.of(java.util.Arrays.asList("h2h9", "i9h9"),
                java.util.Arrays.asList("炮二进七", "車9平8"));
        check("pgn-pairs", pgn1.equals("1. h2h9 {炮二进七} i9h9 {車9平8} *"), pgn1);
        String pgn2 = hsh.ou.zz.PgnBody.of(java.util.Arrays.asList("h2h9", "i9h9", "b2b6"), java.util.Arrays.asList("炮二进七"));
        check("pgn-second-pair", pgn2.startsWith("1. h2h9 {炮二进七} i9h9 "), pgn2);
        check("pgn-odd-move", pgn2.contains("2. b2b6 *"), pgn2);

        checkDisplayOrder();
        System.out.println(fails == 0 ? "BOOK_ORDER_OK" : "BOOK_ORDER_FAILED fails=" + fails);
        if (fails > 0) System.exit(1);
    }

    private static void checkDisplayOrder() {
        var highWin = new OpeningBook.Entry(1, 0, "a0a1", "甲", 62f, -0.40f);
        var highBook = new OpeningBook.Entry(2, 0, "b0b1", "乙", 40f, 0.50f);
        var highEngine = new OpeningBook.Entry(3, 0, "c0c1", "丙", 53f, -0.80f);
        var entries = List.of(highBook, highWin, highEngine);
        var raw = new Engine.Line();
        raw.pv = List.of("c0c1");
        raw.score = -350;
        Map<String, Integer> scores = BookCompare.engineScores(List.of(raw), false);
        checkEq("black-engine-is-red-scaled", 350, scores.get("c0c1"));
        checkEq("black-engine-display-score", 0.70f, BookCompare.displayScore(highEngine, scores, 500f));
        checkEq("book-display-fallback", 0.50f, BookCompare.displayScore(highBook, scores, 500f));
        checkEq("score-before-search", List.of(highBook, highWin, highEngine),
                BookCompare.orderForDisplay(entries, Map.of(), 500f, BookCompare.SCORE, false, 1));
        checkEq("score-reorders-after-search", List.of(highEngine, highBook, highWin),
                BookCompare.orderForDisplay(entries, scores, 500f, BookCompare.SCORE, false, 1));
        checkEq("win-rate-order-with-score-present", List.of(highWin, highEngine, highBook),
                BookCompare.orderForDisplay(entries, scores, 500f, BookCompare.WIN_RATE, false, 1));
        var tied = Map.of("c0c1", 250);
        checkEq("score-ties-use-rate", List.of(highEngine, highBook, highWin),
                BookCompare.orderForDisplay(entries, tied, 500f, BookCompare.SCORE, false, 1));
        checkEq("delta-uses-common-units", -150, BookCompare.delta(highEngine, scores, 500f));
    }

}
