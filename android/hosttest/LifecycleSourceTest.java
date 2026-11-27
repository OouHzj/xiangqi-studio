import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 生命周期自查的**宿主机近似**（真机 `LIFECYCLE_OK` 仍需设备，这里守住源码不变量）。
 *
 * 断言（读 MainActivity.java）：
 *   1. 成对重写 `onStart` / `onStop`，且两者都调 `super`；
 *   2. `onStop` 会把引擎停下来（`engine.stop()`）并置 `visible=false` —— 切后台不许继续烧 CPU；
 *   3. `onStart` 会置 `visible=true` 并在需要时恢复搜索（`resumeSearchIfNeeded()`）—— 回前台能接着算；
 *   4. `onDestroy` 会 `engine.quit()` 且释放音效（`sfx.release()`）；
 *   5. 没有 `static` 的 `Context`/`Activity` 字段（静态持有 Activity 必泄漏）；
 *   6. 偏好写入点足够多（≥20 处 `prefs.`），说明状态是"改了就存"，不是等到 onPause 才存。
 *
 * 末行：LIFECYCLE_SRC_OK 或 FAILURES n
 */
public class LifecycleSourceTest {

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

        String onStart = body(src, "protected void onStart()");
        String onStop = body(src, "protected void onStop()");
        String onDestroy = body(src, "protected void onDestroy()");

        check("onStart-found", onStart != null, "没有 onStart");
        check("onStop-found", onStop != null, "没有 onStop");
        check("onDestroy-found", onDestroy != null, "没有 onDestroy");
        if (onStart == null || onStop == null || onDestroy == null) {
            System.out.println("FAILURES " + fails);
            System.exit(1);
        }

        check("onStart-super", onStart.contains("super.onStart()"), "onStart 没调 super");
        check("onStop-super", onStop.contains("super.onStop()"), "onStop 没调 super");
        check("onDestroy-super", onDestroy.contains("super.onDestroy()"), "onDestroy 没调 super");

        String stop = body(src, "void stopSearch()");
        String resume = body(src, "void resumeSearchIfNeeded()");
        check("onStop-halts-engine", onStop.contains("stopSearch()")
                && stop != null && stop.contains("engine.stop()") && stop.contains("posGen++"),
                "onStop 没有停引擎和作废异步输出");
        check("onStop-clears-visible", onStop.contains("visible = false"), "onStop 没有置 visible=false");
        check("onStart-resumes", onStart.contains("visible = true") && onStart.contains("resumeSearchIfNeeded()")
                && resume != null && resume.contains("shouldSearch()")
                && resume.contains("!engine.isThinking()") && resume.contains("think()"),
                "onStart 没有按状态恢复搜索");
        check("watchdog-paused-in-background", onStop.contains("removeCallbacks(stallMonitor)")
                && onStart.contains("postDelayed(stallMonitor"), "看门狗没有和界面生命周期同步");
        check("onDestroy-quits-engine", onDestroy.contains("engine.quit()"), "onDestroy 没有 engine.quit()");
        check("onDestroy-releases-sfx", onDestroy.contains("sfx.release()"), "onDestroy 没有释放音效");

        boolean staticCtx = src.matches("(?s).*static\\s+[A-Za-z0-9_<>,\\s]*\\b(Context|Activity)\\b\\s+\\w+.*");
        check("no-static-activity-context", !staticCtx, "存在 static 的 Context/Activity 字段（必泄漏）");

        int prefsWrites = count(src, "prefs.");
        check("prefs-written-eagerly", prefsWrites >= 20, "prefs 写入点只有 " + prefsWrites + " 处");

        System.out.println("  统计：prefs 写入点 " + prefsWrites + " 处");
        System.out.println(fails == 0 ? "LIFECYCLE_SRC_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}
