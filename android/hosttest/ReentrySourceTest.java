import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * ⑥「防重入」的宿主机源码不变量。
 *
 * 真机 `REENTRY_OK 线程 29→31（+2）崩溃 0 面板 3 线` 需要设备；这里守的是"为什么不会重入"的结构性前提：
 *   1. `think()` 必须有多重前置守卫：引擎为空 / 未就绪 / 对局已结束 / 局面过于简单；
 *   2. `think()` 内调用 `engine.analyzeMoves(...)` 前必须清空上一轮候选（`byPv.clear()`）；
 *   3. 关闭连续分析后按状态停搜，托管当前走棋方时允许继续；
 *   4. 跳末局、终局和单步走棋应关闭连续分析并更新按钮；
 *   5. 关键入口用 `engine.isThinking()` 判断后再停，避免"停一个没在跑的搜索"。
 *
 * 末行：REENTRY_SRC_OK 或 FAILURES n
 */
public class ReentrySourceTest {

    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static String body(String src, String sig) {
        int i = src.indexOf(sig);
        if (i < 0) return null;
        int open = src.indexOf('{', i);
        if (open < 0) return null;
        int depth = 0;
        for (int k = open; k < src.length(); k++) {
            char c = src.charAt(k);
            if (c == '{') depth++;
            else if (c == '}') { depth--; if (depth == 0) return src.substring(open, k + 1); }
        }
        return null;
    }

    static int count(String hay, String needle) {
        int n = 0, i = 0;
        while ((i = hay.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        Path ma = root.resolve("android/src/hsh/ou/zz/MainActivity.java");
        check("mainactivity-exists", Files.isRegularFile(ma), ma.toString());
        if (!Files.isRegularFile(ma)) { System.out.println("FAILURES " + fails); System.exit(1); }

        String src = new String(Files.readAllBytes(ma), StandardCharsets.UTF_8);
        String think = body(src, "void think()");
        String toggle = body(src, "void toggleAnalyse()");

        check("think-found", think != null, "没有 think()");
        check("toggle-found", toggle != null, "没有 toggleAnalyse()");
        if (think == null || toggle == null) { System.out.println("FAILURES " + fails); System.exit(1); }

        check("guard-engine-null", think.contains("engine == null"), "think() 缺 engine==null 守卫");
        check("guard-engine-ready", think.contains("isReady()"), "think() 缺引擎就绪守卫");
        check("guard-game-over", think.contains("GameState.over("), "think() 缺对局结束守卫");
        check("guard-too-simple", think.contains("PositionGuard.tooSimple("), "think() 缺局面过简守卫");
        check("clears-byPv", think.contains("byPv.clear()"), "think() 没有清空上一轮候选（重入时会残留）");
        check("single-analyze-call", count(think, "analyzeMoves(") >= 1, "think() 里没有 analyzeMoves 调用");

        String update = body(src, "void updateSearch()");
        String stop = body(src, "void stopSearch()");
        String wanted = body(src, "boolean shouldSearch()");
        check("toggle-reconciles-search", toggle.contains("updateSearch()") && update != null
                && update.contains("shouldSearch()") && update.contains("stopSearch()")
                && stop != null && stop.contains("engine.stop()")
                && wanted != null && wanted.contains("analysing") && wanted.contains("engineOwnsTurn()"),
                "切换分析应同时考虑托管走棋状态");
        check("toggle-uses-state", toggle.contains("setAnalysisEnabled(!analysing)"), "toggle 没有翻转状态标志");

        int resets = count(src, "setAnalysisEnabled(false)");
        check("state-reset-points>=3", resets >= 3, "关闭连续分析只有 " + resets + " 处");
        check("new-search-invalidates-old-callbacks", think.contains("stopSearch()")
                && stop != null && stop.contains("posGen++"), "重开搜索时没有作废排队中的结果");

        check("uses-isThinking", src.contains("isThinking()"), "没有用 isThinking() 判断是否在跑");

        System.out.println("  统计：分析模式复位点 " + resets + " 处、analyzeMoves 调用 " + count(src, "analyzeMoves(") + " 处");
        System.out.println(fails == 0 ? "REENTRY_SRC_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}
