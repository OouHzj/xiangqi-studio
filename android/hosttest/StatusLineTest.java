import hsh.ou.zz.Board;
import hsh.ou.zz.StatusLine;

/**
 * 状态栏文案闸门。
 *
 * <p>真机上发现：载入自定义 FEN 之后状态栏还写着「开局库（可续 10 手）」——
 * 开局库只按着法路径匹配，路径为空就被当成在谱。文案散在 Activity 里没人拦得住，
 * 收进 `StatusLine` 之后就能像下面这样写断言。
 */
public class StatusLineTest {

    static int fails = 0;

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    static void checkEq(String name, Object want, Object got) {
        boolean ok = java.util.Objects.equals(want, got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    public static void main(String[] args) {
        // 1) 基本形态
        checkEq("basic", "第 3 步 · 红方走 · 已脱谱",
                StatusLine.describe(3, true, false, 1, " · 已脱谱", ""));
        // 2) 被将军
        checkEq("in-check", "第 7 步 · 黑方走 · 被将军 · 已脱谱",
                StatusLine.describe(7, false, true, 1, " · 已脱谱", ""));
        // 3) 三次重复
        checkEq("repetition", "第 9 步 · 红方走 · 三次重复 · 已脱谱",
                StatusLine.describe(9, true, false, 3, " · 已脱谱", ""));
        // 4) 无吃子提示接在后面
        checkEq("progress", "第 12 步 · 黑方走 · 已脱谱 · 6 回合无吃子",
                StatusLine.describe(12, false, false, 1, " · 已脱谱", " · 6 回合无吃子"));
        // 5) 标签/提示为空时不留空档
        checkEq("empty-extras", "第 0 步 · 红方走",
                StatusLine.describe(0, true, false, 0, "", null));
        // 6) 负数手数夹到 0
        checkEq("clamp-ply", "第 0 步 · 红方走",
                StatusLine.describe(-5, true, false, 0, "", ""));

        // 7) 自定义局面：开局库不适用
        checkEq("custom-tag", " · 自定义局面", StatusLine.customPositionTag());
        check("standard-book-applicable", StatusLine.bookApplicable(new Board().fen()));
        check("custom-book-not-applicable", !StatusLine.bookApplicable(
                "4k4/1R7/R8/9/9/9/9/9/9/3K5 w - - 0 1"));
        check("null-fen-not-applicable", !StatusLine.bookApplicable(null));

        // 引擎"哑了"的判定：未开始不判、提示过不再判、到点才判
        long now = 1_000_000L;
        check("stall-not-started", !hsh.ou.zz.StallWatcher.shouldWarn(now, 0, false));
        check("stall-too-soon", !hsh.ou.zz.StallWatcher.shouldWarn(now, now - 5000, false));
        check("stall-warns", hsh.ou.zz.StallWatcher.shouldWarn(now, now - 16000, false));
        check("stall-warned-once", !hsh.ou.zz.StallWatcher.shouldWarn(now, now - 16000, true));
        check("stall-text", hsh.ou.zz.StallWatcher.warnText().contains("即时分析"),
                hsh.ou.zz.StallWatcher.warnText());

        // 重复分析提示：节点骤降到 40% 以下才提示，没有可比数据时不提示
        check("repeat-hint-yes", hsh.ou.zz.RepeatHint.shouldHint(100_000, 39_000));
        check("repeat-hint-no", !hsh.ou.zz.RepeatHint.shouldHint(100_000, 41_000));
        check("repeat-hint-first", !hsh.ou.zz.RepeatHint.shouldHint(0, 39_000));
        check("repeat-hint-zero-cur", !hsh.ou.zz.RepeatHint.shouldHint(100_000, 0));
        check("repeat-hint-text", hsh.ou.zz.RepeatHint.text().contains("缓存"),
                hsh.ou.zz.RepeatHint.text());

        // 子数门槛：两个帅不分析，正常开局/中局照常
        int[] bare = new int[90];
        bare[4] = hsh.ou.zz.Board.K;
        bare[85] = -hsh.ou.zz.Board.K;
        check("guard-too-simple", hsh.ou.zz.PositionGuard.tooSimple(bare), "pieces=" + hsh.ou.zz.PositionGuard.pieces(bare));
        int[] four = bare.clone();
        four[0] = hsh.ou.zz.Board.R;
        four[89] = -hsh.ou.zz.Board.R;
        check("guard-four-ok", !hsh.ou.zz.PositionGuard.tooSimple(four), "pieces=" + hsh.ou.zz.PositionGuard.pieces(four));
        check("guard-start-ok", !hsh.ou.zz.PositionGuard.tooSimple(new hsh.ou.zz.Board().sq), "");
        check("guard-null", hsh.ou.zz.PositionGuard.tooSimple(null), "");
        check("guard-hint", hsh.ou.zz.PositionGuard.hint().contains("4 子"), hsh.ou.zz.PositionGuard.hint());

        // 设置项规格：默认值在区间内、越界被夹紧、未知键不受影响
        // 开局库标签：关掉要说"已关闭"，不能还写"可续 N 手"（第 462 轮修的真 bug）
        check("booktag-off", hsh.ou.zz.StatusLine.bookTagFor(false, true, true, 10).contains("已关闭"),
                hsh.ou.zz.StatusLine.bookTagFor(false, true, true, 10));
        check("booktag-in", hsh.ou.zz.StatusLine.bookTagFor(true, true, true, 10).contains("可续 10 手"),
                hsh.ou.zz.StatusLine.bookTagFor(true, true, true, 10));
        check("booktag-out", hsh.ou.zz.StatusLine.bookTagFor(true, true, false, 0).contains("已脱谱"),
                hsh.ou.zz.StatusLine.bookTagFor(true, true, false, 0));
        check("booktag-custom", hsh.ou.zz.StatusLine.bookTagFor(true, false, false, 0)
                .equals(hsh.ou.zz.StatusLine.customPositionTag()), "");

        check("spec-count", hsh.ou.zz.PrefsSpec.size() >= 8, "size=" + hsh.ou.zz.PrefsSpec.size());
        boolean defaultsOk = true;
        for (hsh.ou.zz.PrefsSpec.Spec s : hsh.ou.zz.PrefsSpec.all()) {
            if (!s.inRange(s.def)) defaultsOk = false;
        }
        check("spec-defaults-in-range", defaultsOk, "");
        check("spec-clamp-low", hsh.ou.zz.PrefsSpec.clamp("thinkMs", 10) == 500, "");
        check("spec-clamp-high", hsh.ou.zz.PrefsSpec.clamp("thinkMs", 999999) == 60000, "");
        check("spec-clamp-ok", hsh.ou.zz.PrefsSpec.clamp("thinkMs", 5000) == 5000, "");
        check("spec-unknown-key", hsh.ou.zz.PrefsSpec.clamp("nope", 12345) == 12345, "");
        check("spec-default-lookup", hsh.ou.zz.PrefsSpec.defaultOf("thinkMs") == 5000, "");
        // 默认值只允许存在一处（Prefs 的 getter 全部读 PrefsSpec.defaultOf），这里钉住关键值
        check("spec-def-rule", hsh.ou.zz.PrefsSpec.defaultOf("rule") == 1, "规则默认中规");
        check("spec-def-depth", hsh.ou.zz.PrefsSpec.defaultOf("maxDepth") == 22, "");
        check("spec-def-anim", hsh.ou.zz.PrefsSpec.defaultOf("animMs") == 300, "");

        // 这三个键的区间就是设置弹层的滑杆边界（UI 直接读 spec，别再手写一份）
        check("spec-depth-range", hsh.ou.zz.PrefsSpec.of("maxDepth").min == 4
                && hsh.ou.zz.PrefsSpec.of("maxDepth").max == 64, "");
        check("spec-threads-range", hsh.ou.zz.PrefsSpec.of("threads").min == 1
                && hsh.ou.zz.PrefsSpec.of("threads").max == 8, "");
        check("spec-hash-range", hsh.ou.zz.PrefsSpec.of("hash").min == 16
                && hsh.ou.zz.PrefsSpec.of("hash").max == 1024, "");

        // 设置项"在内置引擎下不生效"的说明
        check("note-threads", hsh.ou.zz.SettingsNote.decorate("2", "threads", true).contains("内置引擎不用"),
                hsh.ou.zz.SettingsNote.decorate("2", "threads", true));
        check("note-depth", hsh.ou.zz.SettingsNote.decorate("16", "maxDepth", true).contains("按时长"),
                hsh.ou.zz.SettingsNote.decorate("16", "maxDepth", true));
        check("note-pikafish", "2".equals(hsh.ou.zz.SettingsNote.decorate("2", "threads", false)),
                hsh.ou.zz.SettingsNote.decorate("2", "threads", false));
        check("note-irrelevant-key", "".equals(hsh.ou.zz.SettingsNote.note("rule", true)), "");

        // 新局确认：空局不问、有走子或变着才问
        check("newgame-empty-no-confirm", !hsh.ou.zz.NewGameGuard.shouldConfirm(0, 1), "");
        check("newgame-plies-confirm", hsh.ou.zz.NewGameGuard.shouldConfirm(3, 1), "");
        check("newgame-variants-confirm", hsh.ou.zz.NewGameGuard.shouldConfirm(0, 2), "");
        check("newgame-text-plies", hsh.ou.zz.NewGameGuard.text(3, 1).contains("3 手"),
                hsh.ou.zz.NewGameGuard.text(3, 1));
        check("newgame-text-variants", hsh.ou.zz.NewGameGuard.text(3, 2).contains("2 条分支"),
                hsh.ou.zz.NewGameGuard.text(3, 2));

        // 恢复默认：规格表里每一项的默认值都能取到，且落在区间内
        boolean allDefaultOk = true;
        int nSpec = 0;
        for (hsh.ou.zz.PrefsSpec.Spec s : hsh.ou.zz.PrefsSpec.all()) {
            nSpec++;
            int d = hsh.ou.zz.PrefsSpec.defaultOf(s.key);
            if (d != s.def || !s.inRange(d)) allDefaultOk = false;
        }
        check("reset-defaults-ok", allDefaultOk, "count=" + nSpec);
        check("reset-default-think", hsh.ou.zz.PrefsSpec.defaultOf("thinkMs") == 5000, "");
        check("reset-clamp-default", hsh.ou.zz.PrefsSpec.clamp("thinkMs", 999999) == 60000, "");

        // 分析质量三档：时长/线数递增，且能被反推
        check("quality-step-fast", hsh.ou.zz.QualityPreset.stepMs(0) == 2000, "");
        check("quality-step-standard", hsh.ou.zz.QualityPreset.stepMs(1) == 5000, "");
        check("quality-step-fine", hsh.ou.zz.QualityPreset.stepMs(2) == 12000, "");
        check("quality-lines", hsh.ou.zz.QualityPreset.lines(0) == 2 && hsh.ou.zz.QualityPreset.lines(2) == 3, "");
        check("quality-guess", hsh.ou.zz.QualityPreset.guess(5000) == 1
                && hsh.ou.zz.QualityPreset.guess(12000) == 2
                && hsh.ou.zz.QualityPreset.guess(1500) == 0, "");
        check("quality-label", hsh.ou.zz.QualityPreset.label(1).contains("5 秒"), hsh.ou.zz.QualityPreset.label(1));

        // 完整档位串（报告头 / 分享文本用）
        check("quality-fulltag-fast", hsh.ou.zz.QualityPreset.fullTag(0).contains("2 秒"), hsh.ou.zz.QualityPreset.fullTag(0));
        check("quality-fulltag-fine", hsh.ou.zz.QualityPreset.fullTag(2).contains("12 秒"), hsh.ou.zz.QualityPreset.fullTag(2));
        check("quality-fulltag-clamped", hsh.ou.zz.QualityPreset.fullTag(9).equals(hsh.ou.zz.QualityPreset.fullTag(2)), "");

        // 窗口宽度随档位：40 / 80 / 120
        check("quality-aspiration-fast", hsh.ou.zz.QualityPreset.aspiration(0) == 40, "");
        check("quality-aspiration-standard", hsh.ou.zz.QualityPreset.aspiration(1) == 80, "");
        check("quality-aspiration-fine", hsh.ou.zz.QualityPreset.aspiration(2) == 120, "");

        // ABI 闸门：x86 一律不跑外部引擎；纯 arm 才允许
        check("abi-x86-deny", !hsh.ou.zz.AbiGate.nativeAllowed(new String[]{"x86_64", "x86"}), "");
        check("abi-arm-allow", hsh.ou.zz.AbiGate.nativeAllowed(new String[]{"arm64-v8a", "armeabi-v7a"}), "");
        check("abi-mixed-deny", !hsh.ou.zz.AbiGate.nativeAllowed(new String[]{"arm64-v8a", "x86_64"}), "");
        check("abi-empty-deny", !hsh.ou.zz.AbiGate.nativeAllowed(new String[]{}), "");
        check("abi-null-deny", !hsh.ou.zz.AbiGate.nativeAllowed(null), "");

        // 诊断文本：关键事实都在，x86 上要写明"外部引擎禁用"
        String diag = hsh.ou.zz.Diagnostics.report(new String[]{"x86_64", "x86"}, true, "内置引擎", 5000, 2, 64, "2.9");
        check("diag-version", diag.contains("2.9"), diag);
        check("diag-abi", diag.contains("x86_64, x86"), diag);
        check("diag-gate-deny", diag.contains("禁用"), diag);
        check("diag-engine", diag.contains("内置 Java"), diag);
        String arm = hsh.ou.zz.Diagnostics.report(new String[]{"arm64-v8a"}, false, "皮卡鱼", 5000, 2, 64, "2.9");
        check("diag-gate-allow", arm.contains("允许"), arm);

        // 崩溃摘要：类型 + 首处本应用帧；无记录时显示"无记录"
        RuntimeException boom = new RuntimeException("The specified child already has a parent");
        boom.setStackTrace(new StackTraceElement[]{
                new StackTraceElement("android.view.ViewGroup", "addView", "ViewGroup.java", 5287),
                new StackTraceElement("hsh.ou.zz.Panels$Analyse", "paint", "Panels.java", 121)});
        String note = hsh.ou.zz.CrashNote.summarize(boom);
        check("crash-type", note.startsWith("java.lang.RuntimeException"), note);
        check("crash-frame", note.contains("Panels.java:121"), note);
        check("crash-empty-line", hsh.ou.zz.CrashNote.line("").contains("无记录"), hsh.ou.zz.CrashNote.line(""));
        check("crash-null-safe", hsh.ou.zz.CrashNote.summarize(null).isEmpty(), "");

        // 环形缓冲：最多留 3 条，超了丢最老
        String buf = "";
        for (int i = 1; i <= 5; i++) buf = hsh.ou.zz.CrashNote.push(buf, "e" + i, 3);
        String[] parts = buf.split("\n");
        checkEq("crash-ring-count", 3, parts.length);
        checkEq("crash-ring-last", "e5", parts[parts.length - 1]);
        check("crash-line-multi", hsh.ou.zz.CrashNote.line(buf).contains("共 3 条"), hsh.ou.zz.CrashNote.line(buf));

        // 单手掉分：小于 30cp 不显示；缺数据不显示；正常显示两位小数
        check("drop-small", hsh.ou.zz.ScoreDrop.text(100, 80).isEmpty(), hsh.ou.zz.ScoreDrop.text(100, 80));
        check("drop-normal", hsh.ou.zz.ScoreDrop.text(120, 0).contains("1.20"), hsh.ou.zz.ScoreDrop.text(120, 0));
        check("drop-missing", hsh.ou.zz.ScoreDrop.text(hsh.ou.zz.Trend.MISSING, 0).isEmpty(), "");
        check("drop-gain", hsh.ou.zz.ScoreDrop.text(0, 120).isEmpty(), "得分不该算掉分");

        // 无候选时的说明：终局要先说"结束了"，而不是"点连续分析"
        check("idle-over", hsh.ou.zz.StatusLine.idleText("红方胜").contains("对局已结束"), hsh.ou.zz.StatusLine.idleText("红方胜"));
        check("idle-normal", hsh.ou.zz.StatusLine.idleText("").contains("连续分析"), hsh.ou.zz.StatusLine.idleText(""));
        check("idle-hint-fen", hsh.ou.zz.StatusLine.idleText("").contains("复制 FEN"), hsh.ou.zz.StatusLine.idleText(""));
        check("idle-null", hsh.ou.zz.StatusLine.idleText(null).contains("连续分析"), "");

        // 失误行排版：手数与着法定宽，掉分列对齐（长度相同即视为对齐）
        String l3 = hsh.ou.zz.BlunderLine.format(3, "炮二平五", 610);
        String l12 = hsh.ou.zz.BlunderLine.format(12, "前傌进三", 1234);
        check("blunder-format", l3.contains("6.10"), l3);
        checkEq("blunder-align-len", l3.length(), l12.length());
        check("blunder-pad", l3.contains("  第 3  步"), l3);
        check("blunder-empty", hsh.ou.zz.BlunderLine.empty().contains("没发现明显失误"), hsh.ou.zz.BlunderLine.empty());

        // 诊断里要能看出"外部引擎文件到底有没有随包带进来"
        String d1 = hsh.ou.zz.Diagnostics.report(new String[]{"arm64-v8a"}, false, "皮卡鱼", 5000, 2, 128, "3.0", true);
        check("diag-native-present", d1.contains("已打包"), d1);
        String d2 = hsh.ou.zz.Diagnostics.report(new String[]{"x86_64"}, true, "内置引擎", 2000, 2, 128, "3.0", false);
        check("diag-native-missing", d2.contains("缺失"), d2);

        if (fails > 0) {
            System.out.println("STATUSLINE_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("STATUSLINE_PASS");
    }
}
