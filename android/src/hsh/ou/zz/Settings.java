package hsh.ou.zz;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import hsh.ou.zz.ios.Alert;
import hsh.ou.zz.ios.Haptics;
import hsh.ou.zz.ios.Kit;
import hsh.ou.zz.ios.Sheet;
import hsh.ou.zz.ios.Theme;

/** 设置：核心 / UI / 其他 三组，iOS 分组内嵌列表。全部本地生效。 */
public final class Settings {

    private Settings() {}

    static final String[] RULES = {"亚洲棋规", "中国棋规", "天天棋规"};
    static final String[] BOOK_PICK = {"胜率从高到低", "前三名随机", "完全随机", "分数从高到低"};
    static final String[] ANIM = {"1.0s", "0.8s", "0.6s", "0.4s", "0.3s", "0.1s"};
    static final int[] ANIM_MS = {1000, 800, 600, 400, 300, 100};
    static final String[] INTRO = {"正中心", "左上角", "右上角", "左下角", "右下角"};
    static final int[] INTRO_DIR = {GameView.INTRO_CENTER, GameView.INTRO_TL, GameView.INTRO_TR,
            GameView.INTRO_BL, GameView.INTRO_BR};
    static final String[] LIMIT_MODE = {"时长优先（时长+步数）", "仅按步数", "仅按时长"};
    static final String[] SIZE = {"100%", "95%", "90%", "85%", "80%", "75%", "70%", "65%", "60%"};
    static final float[] SIZE_V = {1f, .95f, .9f, .85f, .8f, .75f, .7f, .65f, .6f};

    private static String version(Context context) {
        try {
            android.content.pm.PackageInfo info =
                    context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            return info.versionName + "（vc" + code + "）";
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "未知";
        }
    }

    public static void open(final MainActivity a) {
        Prefs p = a.prefs;
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(a, 8f);
        body.setPadding(0, pad, 0, pad);

        // 顶部「本机」三行：参考实现的设置页头部也是先把版本/引擎/联网交代清楚，
        // 用户不用往下翻就知道这个包是什么、会不会联网（第 538 轮）
        Kit.Group about = new Kit.Group(a, "本机", null);
        about.add(row(a, "版本", version(a), Kit.Row.NONE, null));
        String buildAbi = android.os.Build.SUPPORTED_ABIS.length > 0 ? android.os.Build.SUPPORTED_ABIS[0] : "?";
        about.add(row(a, "运行架构", buildAbi, Kit.Row.NONE, null));
        about.add(row(a, "联网", "无（未申请 INTERNET 权限）", Kit.Row.NONE, null));
        about.add(row(a, "广告", "无", Kit.Row.NONE, null));
        body.addView(about, lp(-1, -2));

        Kit.Group core = new Kit.Group(a, "核心设置", null);
        String engineNote = a.engine == null ? "启动中" : a.engine.displayName();
        core.add(row(a, "本地引擎", engineNote, Kit.Row.NONE, null));
        core.add(row(a, "引擎版本", p.engineChoice() == 1 ? "内置 Java" : p.pikafishBuild().label(),
                Kit.Row.CHEVRON, a::showEngineMenu));
        // 长文案放进标题（标题有 weight=1，能真正换行）；放 value 里会一直单行被切（第 543 轮）
        core.add(row(a, "分析模式：连续=边下边评（攒报告）· 即时=只算当前一手", "", Kit.Row.NONE, null).wrap());
        core.add(row(a, "本地开局库", a.book == null ? "未加载" : a.book.title(),
                Kit.Row.NONE, null));
        // 自绘开关读不到状态，这里同样改成 picker 行（第 461 轮）
        // 体检行可点：列出薄节点明细（第 656 轮）
        core.add(row(a, "开局库体检", a.bookHealthShort(), Kit.Row.CHEVRON,
                () -> a.showThinNodes()).wrap());
core.add(row(a, "把当前着法加入本地库", null, Kit.Row.CHEVRON, () -> a.addCurrentToUserBook()).wrap());
        core.add(row(a, "把当前 3 条候选补进库", null, Kit.Row.CHEVRON, () -> a.addTop3ToBook()).wrap());
        core.add(row(a, "开局库排序", BOOK_PICK[p.bookOrder()], Kit.Row.CHEVRON,
                () -> pick(a, "开局库排序", java.util.Arrays.asList(BOOK_PICK), p.bookOrder(), i -> {
                    a.setBookOrder(i);
                    a.toast("开局库排序：" + BOOK_PICK[i]);
                })));
        core.add(row(a, "使用开局库", p.bookOn() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "使用开局库", java.util.Arrays.asList("关", "开"), p.bookOn() ? 1 : 0, i -> {
                    p.bookOn(i == 1);
                    a.toast("开局库：" + (i == 1 ? "开" : "关"));
                })));
        // picker 行能显示当前值（SWITCH 行的 value 不渲染，见第 404 轮）
        core.add(row(a, "自动对走", p.autoLoop() ? "开（自对弈）" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "自动对走", java.util.Arrays.asList("关", "开（自对弈）"),
                        p.autoLoop() ? 1 : 0, i -> {
                            p.autoLoop(i == 1);
                            a.setSelfPlay(i == 1);
                            a.toast("自动对走：" + (i == 1 ? "开" : "关"));
                        })));
        // 档位实测说明（第 645 轮）：开局差别小，中局精细更深
        core.add(row(a, "档位实测", "开局 +0.3 · 中局 +1.7 层", Kit.Row.NONE, null).wrap());
        core.add(row(a, "分析质量", QualityPreset.label(QualityPreset.guess(p.thinkMs())), Kit.Row.CHEVRON,
                () -> pick(a, "分析质量", java.util.Arrays.asList(QualityPreset.LABELS),
                        QualityPreset.guess(p.thinkMs()), i -> {
                            p.thinkMs(QualityPreset.stepMs(i));
                            p.quality(i);
                            a.engine.configure(p.threads(), p.hash(), QualityPreset.lines(i));
                            if (a.aPanel != null) a.aPanel.tag("内置引擎 · " + QualityPreset.shortLabel(i));   // 清掉上一档的旧时长
                            a.think();
                        })));
        core.add(row(a, "诊断信息", "排查卡顿/闪退时复制给它", Kit.Row.CHEVRON, () -> a.showDiagnostics()));
        // 引擎日志开关：免 setprop，设置里一开就能抓 logcat -s XQ（第 480 轮）
        core.add(row(a, "引擎日志", p.trace() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "引擎日志", java.util.Arrays.asList("关", "开"), p.trace() ? 1 : 0, i -> {
                    p.trace(i == 1);
                    a.toast(i == 1 ? "引擎日志已开（重启后生效）" : "引擎日志已关（重启后生效）");
                })));
        core.add(row(a, "恢复默认设置", "单项改乱了点这里", Kit.Row.CHEVRON, a::resetSettings));
        core.add(row(a, "开局库筛选", BOOK_PICK[p.bookStrategy()], Kit.Row.CHEVRON,
                () -> pick(a, "开局库筛选", Arrays.asList(BOOK_PICK), p.bookStrategy(), i -> {
                    p.bookStrategy(i);
                    a.refreshPanels();
                })));
        core.add(row(a, "脱谱步数", String.valueOf(p.awaySteps()), Kit.Row.CHEVRON,
                () -> number(a, "脱谱步数", p.awaySteps(), 0, 30, v -> p.awaySteps(v))));
        core.add(row(a, "单步思考", msLabel(p.thinkMs()), Kit.Row.CHEVRON,
                () -> pick(a, "单步思考时长", Arrays.asList(MainActivity.STEP_LABELS),
                        index(MainActivity.STEP_TIMES, p.thinkMs()), i -> {
                            p.thinkMs(MainActivity.STEP_TIMES[i]);
                            a.think();
                        })));
        // 参考实现的 dialog_gameconfig 用 useStep/useTime 两个勾选决定上限口径，
        // 这里合并成一个三选一（时长优先 / 仅步数 / 仅时长）——第 539 轮
        core.add(row(a, "搜索上限", LIMIT_MODE[p.limitMode()], Kit.Row.CHEVRON, () -> {
            int next = (p.limitMode() + 1) % 3;
            p.limitMode(next);
            open(a);   // 重开一次让行文案立即刷新
        }));
        // 上一轮实测的边界：口径只对单次分析生效，连续分析必须有时长兜底（第 541 轮）
        core.add(row(a, "· 口径作用范围", "仅即时分析；连续/自动对走按时长兜底", Kit.Row.NONE, null));
        core.add(row(a, "即时分析深度", SettingsNote.decorate(String.valueOf(p.maxDepth()), "maxDepth", javaMode(a)), Kit.Row.CHEVRON,
                () -> number(a, "即时分析深度", p.maxDepth(), PrefsSpec.of("maxDepth").min, PrefsSpec.of("maxDepth").max, v -> p.maxDepth(v))));
        core.add(row(a, "线程数", SettingsNote.decorate(String.valueOf(p.threads()), "threads", javaMode(a)), Kit.Row.CHEVRON,
                () -> number(a, "线程数", p.threads(), PrefsSpec.of("threads").min, PrefsSpec.of("threads").max, v -> {
                    p.threads(v);
                    a.engine.configure(p.threads(), p.hash(), 3);
                })));
        core.add(row(a, "Hash (MB)", SettingsNote.decorate(String.valueOf(p.hash()), "hash", javaMode(a)), Kit.Row.CHEVRON,
                () -> number(a, "Hash (MB)", p.hash(), PrefsSpec.of("hash").min, PrefsSpec.of("hash").max, v -> {
                    p.hash(v);
                    a.engine.configure(p.threads(), p.hash(), 3);
                })));
        core.add(row(a, "棋规", RULES[p.rule()], Kit.Row.CHEVRON,
                () -> pick(a, "棋规", Arrays.asList(RULES), p.rule(), i -> p.rule(i))));
        // 自绘开关读不到状态：统一改成 picker 行（第 475 轮）
        core.add(row(a, "后台思考", p.backgroundThink() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "后台思考", java.util.Arrays.asList("关", "开"), p.backgroundThink() ? 1 : 0, i -> {
                    p.backgroundThink(i == 1);
                    a.toast("后台思考：" + (i == 1 ? "开" : "关"));
                })));
        body.addView(core, lp(-1, -2));

        Kit.Group ui = new Kit.Group(a, "UI设置", null);
        // 第 1058 轮（用户拍板）：分数单位设置——cp 与 Pro 一致，兵是原来的两位小数口径
        ui.add(row(a, "分数单位", p.scoreCp() ? "cp（与 Pro 一致）" : "兵（两位小数）", Kit.Row.CHEVRON,
                () -> pick(a, "分数单位", java.util.Arrays.asList("cp（与 Pro 一致）", "兵（两位小数）"),
                        p.scoreCp() ? 0 : 1, i -> {
                            p.scoreCp(i == 0);
                            if (a.aPanel != null) {
                                a.aPanel.showCp = p.scoreCp();
                                a.aPanel.show(a.lastLines, a.tree);
                            }
                        })));
        ui.add(row(a, "棋盘棋子", a.skin == null ? "" : a.skin.display, Kit.Row.CHEVRON,
                () -> skins(a, false)));
        ui.add(row(a, "连线识别皮肤", connectSkinDisplay(a), Kit.Row.CHEVRON,
                () -> skins(a, true)));
        ui.add(row(a, "校准位置", null, Kit.Row.CHEVRON, () -> calibrate(a)));
        ui.add(row(a, "棋子动画时间", ANIM[index(ANIM_MS, p.animMs())], Kit.Row.CHEVRON,
                () -> pick(a, "棋子动画时间", Arrays.asList(ANIM), index(ANIM_MS, p.animMs()),
                        i -> {
                            p.animMs(ANIM_MS[i]);
                            a.view.moveDuration(p.animMs());
                        })));
        ui.add(row(a, "开局动画方位", INTRO[index(INTRO_DIR, p.introDir())], Kit.Row.CHEVRON,
                () -> pick(a, "开局动画方位", Arrays.asList(INTRO), index(INTRO_DIR, p.introDir()),
                        i -> {
                            p.introDir(INTRO_DIR[i]);
                            a.view.playIntro(INTRO_DIR[i], 900f);
                        })));
        ui.add(row(a, "游戏大小比例", SIZE[index(SIZE_V, p.sizeRatio())], Kit.Row.CHEVRON,
                () -> pick(a, "游戏大小比例", Arrays.asList(SIZE), index(SIZE_V, p.sizeRatio()),
                        i -> {
                            p.sizeRatio(SIZE_V[i]);
                            a.view.sizeRatio(p.sizeRatio());
                        })));
        // 三个自绘开关统一改成 picker 行：状态可见、脚本可读（第 476 轮）
        ui.add(row(a, "显示光圈", p.ring() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "显示光圈", java.util.Arrays.asList("关", "开"), p.ring() ? 1 : 0, i -> {
                    p.ring(i == 1);
                    a.view.showRing(i == 1);
                })));
        ui.add(row(a, "显示指示线", p.arrows() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "显示指示线", java.util.Arrays.asList("关", "开"), p.arrows() ? 1 : 0, i -> {
                    p.arrows(i == 1);
                    a.view.showArrows(i == 1);
                })));
        ui.add(row(a, "播放声音", p.sound() ? "开" : "关", Kit.Row.CHEVRON,
                () -> pick(a, "播放声音", java.util.Arrays.asList("关", "开"), p.sound() ? 1 : 0, i -> p.sound(i == 1))));
        ui.add(row(a, "试听音效", null, Kit.Row.CHEVRON, () -> a.previewSfx()));
        body.addView(ui, lp(-1, -2));

        Kit.Group files = new Kit.Group(a, "棋谱与图片", "只读写本机，不联网。");
        files.add(row(a, "棋谱文件", null, Kit.Row.CHEVRON, () -> Files.open(a)));
        files.add(row(a, "导入 PGN（ICCS/中文）", null, Kit.Row.CHEVRON, () -> a.importPgn()).wrap());
        files.add(row(a, "导入 games/ 最新 PGN", null, Kit.Row.CHEVRON, () -> a.importPgnFromGames()).wrap());
        files.add(row(a, "导出 PGN（ICCS）", null, Kit.Row.CHEVRON, () -> Files.exportPgn(a)));
        files.add(row(a, "导入图片（识别棋盘）", null, Kit.Row.CHEVRON, () -> a.importImage()));
        files.add(row(a, "导出图片（PNG）", null, Kit.Row.CHEVRON, () -> a.exportImage()));
        files.add(row(a, "保存图片到 games/", null, Kit.Row.CHEVRON, () -> a.exportImageToGames()).wrap());
        body.addView(files, lp(-1, -2));

        Kit.Group other = new Kit.Group(a, "关于与网络",
                "本版不声明 INTERNET 权限：系统层面就没有任何联网能力，也没有广告/账号/统计 SDK。");
        other.add(row(a, "关于", null, Kit.Row.CHEVRON, () -> Alert.ok(a, "象棋分析（离线重构版）",
                "包名 hsh.ou.zz\n引擎：皮卡鱼 NNUE（arm64）／内置 Java 引擎（兜底）"
                        + "\n开局库：本地手写主流变化\n网络：无（未申请 INTERNET 权限）"
                        + "\n广告：无")));
        body.addView(other, lp(-1, -2));

        sv.addView(body, lp(-1, -2));
        sv.setFillViewport(false);
        Sheet sheet = new Sheet(a, sv);
        sheet.title("设置");
        a.showSheetView(sheet);
    }

    /** 系统输入框：地址/口令这类一次性文本，不引入额外控件。 */
    static void input(MainActivity a, String title, String hint, String initial,
                      java.util.function.Consumer<String> cb) {
        EditText et = new EditText(a);
        et.setSingleLine(true);
        et.setHint(hint);
        et.setText(initial == null ? "" : initial);
        et.setSelection(et.getText().length());
        new android.app.AlertDialog.Builder(a)
                .setTitle(title)
                .setView(et)
                .setPositiveButton("保存", (d, w) -> cb.accept(et.getText().toString().trim()))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 桌面分析桥已下线（本版无联网能力），保留入口只为给老用户一句明确解释。 */
    static String msLabel(int ms) {
        for (int i = 0; i < MainActivity.STEP_TIMES.length; i++) {
            if (MainActivity.STEP_TIMES[i] == ms) return MainActivity.STEP_LABELS[i];
        }
        return ms / 1000f + "s";
    }

    static int index(int[] arr, int v) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == v) return i;
        return 0;
    }

    static int index(float[] arr, float v) {
        for (int i = 0; i < arr.length; i++) if (Math.abs(arr[i] - v) < 0.001f) return i;
        return 0;
    }

    /** 当前是不是内置引擎（决定要不要给"不生效"的说明）。 */
    static boolean javaMode(MainActivity a) {
        return a.engine != null && a.engine.isJavaMode();
    }

    static Kit.Row row(Context c, String title, String value, int kind, Runnable tap) {
        Kit.Row r = new Kit.Row(c, title, kind, null);
        r.value(value);
        if (tap != null) r.onClick(tap);
        return r;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    // ---------- 具体页 ----------

    static void pick(final MainActivity a, String title, List<String> items,
                     int current, final Pick onPick) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(a, 14f);
        col.setPadding(pad, pad, pad, pad);
        for (int i = 0; i < items.size(); i++) {
            Kit.Row r = new Kit.Row(a, items.get(i),
                    i == current ? Kit.Row.CHECK : Kit.Row.NONE, null);
            final int idx = i;
            r.onClick(() -> {
                onPick.on(idx);
                a.dismissTop();
                Settings.open(a);
            });
            col.addView(r, lp(-1, (int) Theme.dp(a, Theme.ROW_HEIGHT)));
        }
        Kit.Card card = new Kit.Card(a);
        card.addView(col, new android.widget.FrameLayout.LayoutParams(-1, -2));
        a.showSheet(title, card);
    }

    interface Pick { void on(int index); }

    static void number(final MainActivity a, String title, int from, int lo, int hi,
                       final Set set) {
        final int[] v = {Math.max(lo, Math.min(hi, from))};
        TextView big = new TextView(a);
        big.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_TITLE1);
        big.setTextColor(Theme.label());
        big.setGravity(Gravity.CENTER);
        SeekBar bar = new SeekBar(a);
        bar.setMax(hi - lo);
        bar.setProgress(v[0] - lo);
        bar.setOnSeekBarChangeListener(new Seek(vv -> {
            v[0] = vv;
            big.setText(String.valueOf(v[0]));
        }, v[0]));
        big.setText(String.valueOf(v[0]));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(a, 18f);
        col.setPadding(pad, pad, pad, pad);
        col.addView(big, lp(-1, -2));
        col.addView(bar, lp(-1, (int) Theme.dp(a, 44f)));
        col.addView(a.button("确定", () -> {
            set.on(v[0]);
            a.dismissTop();
            Settings.open(a);
        }), lp(-1, (int) Theme.dp(a, 48f)));
        Kit.Card card = new Kit.Card(a);
        card.addView(col, new android.widget.FrameLayout.LayoutParams(-1, -2));
        a.showSheet(title, card);
    }

    interface Set { void on(int value); }

    static String connectSkinDisplay(MainActivity a) {
        String id = a.prefs.connectSkin();
        if (id == null || id.isEmpty()) {
            return "跟随棋盘（" + (a.skin == null ? "" : a.skin.display) + "）";
        }
        for (Skin s : a.skins) {
            if (s.id.equals(id)) return s.display;
        }
        return "跟随棋盘";
    }

    static void skins(final MainActivity a, final boolean forConnect) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int pad = (int) Theme.dp(a, 14f);
        row.setPadding(pad, pad, pad, pad);
        for (final Skin s : a.skins) {
            if (forConnect ? !s.useInConnect : !s.useInPlay) continue;
            SkinCard card = new SkinCard(a, s, forConnect);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(
                    (int) Theme.dp(a, 130f), (int) Theme.dp(a, 176f));
            cl.rightMargin = (int) Theme.dp(a, 12f);
            row.addView(card, cl);
        }
        hs.addView(row, lp(-1, -2));
        Kit.Card wrap = new Kit.Card(a);
        wrap.addView(hs, new android.widget.FrameLayout.LayoutParams(-1, -2));
        a.showSheet(forConnect ? "连线识别皮肤（点选即换）" : "棋盘棋子（点选即换）", wrap);
    }

    /** 皮肤缩略卡：底图 + 几个代表子 + 名字 + 选中圈。 */
    static final class SkinCard extends View {
        private final Skin skin;
        private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint name = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect src = new Rect();
        private final RectF dst = new RectF();
        private final boolean selected;
        private final Runnable tap;

        SkinCard(Context c, Skin s, final boolean forConnect) {
            super(c);
            skin = s;
            final MainActivity ma = c instanceof MainActivity ? (MainActivity) c : null;
            selected = ma != null && (forConnect
                    ? (ma.prefs.connectSkin().equals(s.id)
                        || (ma.prefs.connectSkin().isEmpty() && ma.skin == s))
                    : ma.skin == s);
            name.setTextSize(Theme.sp(c, Theme.FONT_SUBHEAD));
            name.setColor(Theme.label());
            name.setTextAlign(Paint.Align.CENTER);
            name.setFakeBoldText(true);
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Theme.dp(c, 2.5f));
            edge.setColor(Theme.tint());
            tap = () -> {
                Haptics.selection(c);
                if (ma != null) {
                    if (forConnect) {
                        ma.prefs.connectSkin(s.id);
                        ma.dismissTop();
                        ma.toast("连线识别皮肤：" + s.display);
                        return;
                    }
                    ma.skin = s;
                    ma.prefs.skin(s.id);
                    ma.view.skin(s);
                    ma.ePanel.palette.skin(s);
                    ma.dismissTop();
                    ma.view.playIntro(ma.prefs.introDir(), 700f);
                    ma.refreshStatus();
                }
            };
            setClickable(true);
        }

        @Override public boolean performClick() {
            tap.run();
            return super.performClick();
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float boxH = h - Theme.dp(getContext(), 26f);
            float ar = (float) skin.board.getWidth() / skin.board.getHeight();
            float bw = Math.min(w - Theme.dp(getContext(), 12f), boxH * ar);
            float bh = bw / ar;
            dst.set((w - bw) / 2f, 6f, (w + bw) / 2f, 6f + bh);
            src.set(0, 0, skin.board.getWidth(), skin.board.getHeight());
            canvas.drawBitmap(skin.board, src, dst, bmp);
            Bitmap k = skin.bitmapFor(Board.K);
            if (k != null) {
                float d = bw * 0.2f;
                canvas.drawBitmap(k, null, new RectF(w / 2f - d, dst.bottom - d * 1.6f,
                        w / 2f, dst.bottom - d * 0.6f), bmp);
            }
            canvas.drawText(skin.display, w / 2f, h - Theme.dp(getContext(), 6f), name);
            if (selected) {
                dst.set(1f, 1f, w - 1f, h - 1f);
                canvas.drawRoundRect(dst, Theme.dp(getContext(), 10f),
                        Theme.dp(getContext(), 10f), edge);
            }
        }
    }

    /** 校准：拖动四个数把格点阵对齐到实际底图，结果写进皮肤档案。 */
    static void calibrate(final MainActivity a) {
        final Skin s = a.skin;
        if (s == null) return;
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(a, 14f);
        col.setPadding(pad, pad, pad, pad);
        final GameView preview = new GameView(a);
        preview.skin(s);
        Board probe = new Board();
        preview.board(probe);
        preview.showRing(false);
        col.addView(preview, lp(-1, (int) Theme.dp(a, 230f)));
        slider(a, col, "左边距", s, 0, 0.2f, v -> s.left = v);
        slider(a, col, "格宽", s, 0.08f, 0.14f, v -> s.cellX = v);
        slider(a, col, "上边距", s, 0, 0.2f, v -> s.top = v);
        slider(a, col, "格高", s, 0.07f, 0.12f, v -> s.cellY = v);
        slider(a, col, "棋子大小", s, 0.6f, 1.15f, v -> s.pieceRatio = v);
        col.addView(a.button("确认校准", () -> {
            s.writeCalibration(a);
            a.view.invalidate();
            a.dismissTop();
        }), lp(-1, (int) Theme.dp(a, 48f)));
        Kit.Card card = new Kit.Card(a);
        card.addView(col, new android.widget.FrameLayout.LayoutParams(-1, -2));
        a.showSheet("校准位置 · " + s.display, card);
    }

    interface Put { void set(float v); }

    /** 进度条回调：d8 不接受匿名内部类，统一用这个具名壳。 */
    static final class Seek implements SeekBar.OnSeekBarChangeListener {
        interface On { void on(int progress); }

        private final On on;
        private final int initial;

        Seek(On on, int initial) {
            this.on = on;
            this.initial = initial;
        }

        @Override public void onProgressChanged(SeekBar bar, int p, boolean user) {
            on.on(p);
        }

        @Override public void onStartTrackingTouch(SeekBar bar) { }

        @Override public void onStopTrackingTouch(SeekBar bar) { }
    }

    static void slider(final MainActivity a, LinearLayout parent, final String label,
                       Skin s, final float lo, final float hi, final Put put) {
        TextView t = new TextView(a);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        t.setTextColor(Theme.secondaryLabel());
        final float[] cur = {value(s, label)};
        t.setText(label + " " + String.format("%.4f", cur[0]));
        SeekBar bar = new SeekBar(a);
        bar.setMax(1000);
        bar.setProgress((int) ((cur[0] - lo) / (hi - lo) * 1000f));
        bar.setOnSeekBarChangeListener(new Seek(pp -> {
            cur[0] = lo + (hi - lo) * pp / 1000f;
            put.set(cur[0]);
            t.setText(label + " " + String.format("%.4f", cur[0]));
            a.view.invalidate();
        }, (int) (((cur[0] - lo) / (hi - lo)) * 1000f)));
        parent.addView(t, lp(-1, -2));
        parent.addView(bar, lp(-1, (int) Theme.dp(a, 36f)));
    }

    static float value(Skin s, String label) {
        switch (label) {
            case "左边距": return s.left;
            case "格宽": return s.cellX;
            case "上边距": return s.top;
            case "格高": return s.cellY;
            default: return s.pieceRatio;
        }
    }
}
