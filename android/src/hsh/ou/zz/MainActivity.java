package hsh.ou.zz;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

import hsh.ou.zz.ios.Haptics;
import hsh.ou.zz.ios.Kit;
import hsh.ou.zz.ios.Segmented;
import hsh.ou.zz.ios.Sheet;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import hsh.ou.zz.ios.Theme;

/**
 * 主界面。
 *
 * <p>布局照 Pro象棋（真机截图 {@code out/ref-real-game.png}）复刻：
 * <pre>
 *   topBar     白底：线性图标 + 右侧「引擎胶囊」
 *   boardRow   左侧 12dp 评分条 + 棋盘（权重）
 *   navRow     六键：开局 / 上一步 / 下一步 / 末局 / 翻转 / 指示线
 *   status     一步状态行
 *   contentRow 左 56dp 竖排导轨 + 右面板
 *   bottomBar  编辑局面 / 复制棋谱 / 复盘报告
 * </pre>
 */
public final class MainActivity extends Activity implements Panels.Connect.Act {

    /** 第 726 轮：本 Activity 是否在前台，落子前用它避免点到自己身上。 */
    public static volatile boolean visible;

    static final int TAB_ANALYSE = 0;
    static final int TAB_BOOK = 1;
    static final int TAB_NAV = 2;
    static final int TAB_EDIT = 3;
    static final int TAB_CONNECT = 4;
    static final int TAB_CHAOS = 5;
    static final int TAB_TREND = 6;

    final Handler ui = new Handler(Looper.getMainLooper());

    Prefs prefs;
    GameTree tree;
    volatile Engine engine;
    GameView view;
    Skin skin;
    List<Skin> skins = new ArrayList<>();
    /** 候选行（Files/面板共用）。 */
    List<Engine.Line> lastLines = new ArrayList<>();
    /** 训练模式临时 MultiPV（0/3 = 常规）；由 --ei trainpv 设置（第 573 轮）。 */
    int trainPv = 0;
    /** 局面代数：判断"这一帧是不是新局面的"用。 */
    private volatile int posGen;
    ChaosConfig chaosConfig;
    Panels.Analyse aSimple;
    Panels.Book bSimple;
    Panels.Edit ePanel;
    Panels.Nav nSimple;
    Panels.Connect cPanel;
    Panels.Chaos cPanelChaos;
    int editPiece = -1;
    long variantClearAt;
    Panels.Book bPanel;
    /** 优劣图面板（第 512 轮）：曲线 + 提示，点击曲线跳到该步。 */
    View trendPanel;
    Bars.Curve trendCurve;
    TextView trendTip;
    Sfx sfx;
    View simplePane;
    static final int REQ_PGN = 11;
    static final int REQ_PROJ_CALIB = 12;
    static final int REQ_PROJ_START = 13;
    static final int REQ_IMAGE = 14;
    static final int REQ_IMAGE_SAVE = 15;
    OpeningBook book;
    Bars.Analyse evalBar;

    LinearLayout contentRow, railBox, expandRow;
    final List<TextView> railItems = new ArrayList<>();
    FrameLayout panelHost;
    Segmented tabs;
    TextView status, engineChip;
    Icons.Button redBtn, blackBtn, analyseBtn, arrowsBtn;

    Panels.Analyse aPanel;
    Panels.Nav nPanel;
    final Map<Integer, View> panelViews = new HashMap<>();


    int tab = TAB_ANALYSE;

    boolean analysing, autoRed, autoBlack, expanded;
    /** 只走一步：引擎出 bestmove 后走子并停下（第 516 轮）。 */
    boolean oneMove;
    /** 第 1252 轮：变招时"刚被收回的那一手"，下次选点跳过它。 */
    String excludedOnce;
    /** 点击"走一步"的时刻：用来丢掉点击瞬间由旧搜索吐出的 bestmove。 */

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        autoRed = autoBlack = prefs.autoLoop();
        tree = new GameTree();
        sfx = new Sfx(this);   // 重建时漏了这句：走子 → playSound → sfx.play 直接 NPE（第 515 轮真机抓到）
        ChaosConfig chaos = buildChaosConfig();

        // 皮肤：空目录也要能开机，所以全部失败时给一张兜底底图
        skins.clear();
        skins.addAll(Skin.loadAll(this));
        for (Skin s : skins) {
            if (s.id.equals(prefs.skin())) skin = s;
        }
        if (skin == null && !skins.isEmpty()) skin = skins.get(0);

        view = new GameView(this);
        view.board(tree.board);
        view.flipped(prefs.flipped());
        view.sizeRatio(prefs.sizeRatio());
        view.moveDuration(prefs.animMs());
        view.showRing(prefs.ring());
        view.showArrows(prefs.arrows());
        view.tap(this::onPoint);
        view.onLongPress(idx -> sharePosition());
        if (skin != null) view.skin(skin);

        buildChrome();
        ensurePanels();

        reloadBook();

        startEngine();
        refreshCurve();
        refreshStatus();
        refreshEngineChip();
        refreshRail();

        if (getIntent() != null && getIntent().getBooleanExtra("auto_once", false)) {
            autoRed = true;
            autoBlack = true;
            refreshAutoControls();
            analysing = true;
            ui.postDelayed(this::think, 600);
        }
        showTab(TAB_ANALYSE);   // 首屏挂面板（第 503 轮：之前漏了这句，面板区一直空）

        // 批量补库入口：am start --es train "h2e2,h9g7" [--ei trainms 7000]
        // 载入着法路径 → 即时分析 → 到时把前 3 条候选写进 trained.book（第 562 轮）
        trainPv = getIntent() == null ? 0 : getIntent().getIntExtra("trainpv", 0);   // 训练时临时提高 MultiPV
        String train = getIntent() == null ? null : getIntent().getStringExtra("train");
        if (train != null && !train.trim().isEmpty()) {
            final int trainMs = getIntent().getIntExtra("trainms", 7000);
            tree.newGame();
            for (String u : train.split(",")) {
                int pk = Notation.uciToPacked(u.trim());
                if (pk > 0) tree.play(pk);
            }
            afterNavigate();
            refreshPanels();
            refreshStatus();
            // 等引擎就绪再跑：600ms 时皮卡鱼往往还没起来，instanceRun 会直接 return（第 562 轮踩过）
            Runnable go = new Runnable() {
                @Override public void run() {
                    if (engine == null || !engine.isReady()) { ui.postDelayed(this, 500); return; }
                    if (trainPv > 3) engine.configure(prefs.threads(), prefs.hash(), trainPv);   // 就绪后再设 MultiPV（第 577 轮）
                    if (trainPv > 3 && engine != null && !engine.isJavaMode()) {
                        engine.analyzeTop(tree.board.fen(), prefs.thinkMs(), 0, trainPv);   // 直搜 topK（第 578 轮）
                    } else {
                        instanceRun();
                    }
                    ui.postDelayed(() -> {
                        // 第 1185 轮：写库前**再搜一次**。实测（R1184）写库时 lastLines 只有 1 条、
                        // 且那一条已在库（added=0），于是补薄永远不降。这里在写之前补一次
                        // analyzeTop(pv=trainPv)，等 1.6s 让 info 回齐，再写。
                        if (trainPv > 3 && engine != null && !engine.isJavaMode()) {
                            engine.analyzeTop(tree.board.fen(), 1200, 0, trainPv);
                        }
                        ui.postDelayed(() -> {
                            android.util.Log.i("XQdiag", "train refill lines=" + lastLines.size());
                            addTop3ToBook();
                            toast("训练完成：" + train);
                        }, 1600);
                    }, trainMs);
                }
            };
            ui.postDelayed(go, 800);
        }
        // 第 984 轮：显式写一行到 trained.book，专供"引擎分歧"补库。
        //   am start --es addmove "h2e2,h9g7|h0g2|0.3"        （路径|着法|分数[兵]，分数可省）
        // 为什么要它：train 只会补"到 3~6 条候选为止"，对"已有 3 条但引擎首选不在库内"的局面无产能；
        // 而这类局面正是 EngineTopInBookTest 报出来的分歧点。
        String addMove = getIntent() == null ? null : getIntent().getStringExtra("addmove");
        if (addMove != null && !addMove.trim().isEmpty()) {
            String[] parts = addMove.split("\\|");
            if (parts.length >= 2) {
                String pathTxt = parts[0].trim();
                String mv = parts[1].trim();
                float score = 0f;
                if (parts.length >= 3) {
                    try { score = Float.parseFloat(parts[2].trim()); } catch (NumberFormatException ignore) { }
                }
                java.util.List<String> uciPath = new java.util.ArrayList<>();
                if (!pathTxt.isEmpty()) {
                    for (String u : pathTxt.split(",")) uciPath.add(u.trim());
                }
                String spec = pathSpec(uciPath);
                String name = spec == null ? null : nameAt(uciPath, mv);
                if (spec == null || name == null) {
                    toast("addmove 失败：路径/中文名算不出来");
                } else {
                    int base = book == null ? 0 : book.size();
                    java.io.File f = new java.io.File(Files.dir(this), "trained.book");
                    float rate = Math.max(5f, Math.min(95f, 50f + score * 40f));
                    // 第 986 轮：直写入口必须自己查重 —— train 走的是 addTop3ToBook 的 have 集合，
                    // addmove 绕过了它，第 985 轮就写出过重复键（book_consistency 立刻红）。
                    if (bookHas(f, spec + ":" + mv)) {
                        toast("库里已有这一手，跳过：" + mv);
                    } else {
                        boolean ok = appendBookLine(f, 400000 + base, spec, mv, name, rate, score);
                        toast(ok ? ("已写入：" + mv + "（" + score + " 兵）") : "addmove 写文件失败");
                    }
                }
            } else {
                toast("addmove 格式应为 路径|着法[|分数]");
            }
        }

        applyDebugSkinIfAny();
        // 第 1212 轮（用户反馈）：原来隐藏状态栏后，那条区域是**纯黑**，跟米白界面割裂。
        // 改成"保留状态栏、把它刷成界面底色 + 深色图标"，视觉上连成一片。
        try {
            getWindow().setStatusBarColor(Theme.systemGroupedBackground());
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController c = getWindow().getInsetsController();
                if (c != null) {
                    c.setSystemBarsAppearance(
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                }
            } else {
                getWindow().getDecorView().setSystemUiVisibility(
                        android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                                | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            }
        } catch (Throwable ignore) {
            // 任何机型异常都不能影响启动
        }

        // 第 1222 轮：调试深链——`am start --ez opensettings true` 直接打开设置页
        if (getIntent() != null && getIntent().getBooleanExtra("opensettings", false)) {
            ui.postDelayed(this::openSettings, 700);
        }
        applyDebugFenIfAny();
        applyDebugPlayPathIfAny();
    }

    /** 第 1215 轮：库排序三档名字（与 Prefs.bookOrder 对应）。 */

    /** 布局骨架：照参考实现的上下顺序搭，具体控件各自在子方法里建。 */
    private void buildChrome() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.systemGroupedBackground());

        root.addView(topBar(), lp(-1, (int) Theme.dp(this, 52f)));
        // 第 1134 轮（用户要求）：引擎切换放进"展开的抽屉"，默认收起；点顶栏胶囊展开/再点收回
        root.addView(enginePanel(), lp(-1, -2));

        // 棋盘区用 FrameLayout：评分条叠在左边缘（不占宽），棋盘就能通栏（第 506 轮）
        FrameLayout boardRow = new FrameLayout(this);
        boardRow.addView(view, new FrameLayout.LayoutParams(-1, -1));
        evalBar = new Bars.Analyse(this);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams((int) Theme.dp(this, 4f), -1);
        elp.gravity = Gravity.START | Gravity.TOP;
        boardRow.addView(evalBar, elp);
        root.addView(boardRow, lpw(-1, 1.50f));

        // 棋盘下导航行（第 497 轮）：图标 + 文字，六个键，与参考实现同序
        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setPadding((int) Theme.dp(this, 4f), (int) Theme.dp(this, 2f),
                (int) Theme.dp(this, 4f), (int) Theme.dp(this, 2f));
        navRow.addView(navKey("lefttofirst", "开局", () -> {
            tree.first();
            afterNavigate();
            refreshPanels();   // 回到根要重读开局库，否则还显示中途的候选（第 518 轮）
        }), navLp());
        navRow.addView(navKey("left1", "上一步", () -> { if (tree.back()) afterNavigate(); }), navLp());
        navRow.addView(navKey("right1", "下一步", () -> { if (tree.forward()) afterNavigate(); }), navLp());
        navRow.addView(navKey("righttolast", "末局", () -> {
            setAnalysisEnabled(false);
            tree.last();
            afterNavigate();
        }), navLp());
        navRow.addView(navKey("rotate1", "翻转", () -> {
            Haptics.impact(this);
            view.flipped(!view.isFlipped());
            prefs.flipped(view.isFlipped());
        }), navLp());
        // 顶栏那颗在窄屏上会被挤出可视区（bounds 跑到 1080 之外），
        // 所以状态也写到下方这颗导航键的 contentDesc 上，读屏与自动化都能拿到（第 533 轮）
        View arrowKey = navKey("hide", "指示线", () -> {
            prefs.arrows(!prefs.arrows());
            view.showArrows(prefs.arrows());
            if (arrowsBtn != null) arrowsBtn.setContentDescription(arrowDesc());
            arrowKey().setContentDescription(arrowDesc());
        });
        arrowKeyView = arrowKey;
        arrowKey.setContentDescription(arrowDesc());
        navRow.addView(arrowKey, navLp());
        root.addView(navRow, lp(-1, (int) Theme.dp(this, 52f)));

        status = new TextView(this);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        status.setTextColor(Theme.secondaryLabel());
        status.setSingleLine(true);
        status.setEllipsize(null);
        status.setPadding((int) Theme.dp(this, 14f), (int) Theme.dp(this, 6f),
                (int) Theme.dp(this, 14f), 0);
        status.setText("每一步都值得推演");
        root.addView(status, lp(-1, -2));

        // 左侧竖排导轨（第 501 轮）：照参考实现，标签从顶部横排挪到左边
        contentRow = new LinearLayout(this);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        railBox = new LinearLayout(this);
        railBox.setOrientation(LinearLayout.VERTICAL);
        railBox.setBackgroundColor(Theme.card());
        // 第 812 轮：对齐 Pro 的左栏起点，顶部不再留 6dp
        railBox.setPadding(0, 0, 0, 0);
        // 第 810 轮：对齐 Pro 实测版式——左栏只有 4 项（分析/开局库/导航/优劣图），
        // 编辑/连线/乱走 收进左上角「菜单」，导轨间距也按 Pro 的 203px 折算成 77dp。
        final String[] railNames = {"分析", "开局库", "导航", "优劣图"};
        final String[] railIcons = {"analyse1", "book", "tree1", "course"};
        // 视觉顺序 ≠ TAB 常量顺序：优劣图排在第 4 位，但常量为 6（第 512 轮踩过）
        final int[] RAIL_TABS = {TAB_ANALYSE, TAB_BOOK, TAB_NAV, TAB_TREND};
        for (int ri = 0; ri < railNames.length; ri++) {
            final int idx = ri;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(0, (int) Theme.dp(this, 4f), 0, (int) Theme.dp(this, 4f));
            Icons.Button ic = new Icons.Button(this, railIcons[ri], Theme.secondaryLabel()).size(20f);
            ic.setClickable(false);
            cell.addView(ic, new LinearLayout.LayoutParams(
                    (int) Theme.dp(this, 20f), (int) Theme.dp(this, 20f)));
            TextView item = new TextView(this);
            item.setText(railNames[ri]);
            item.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
            item.setGravity(Gravity.CENTER);
            cell.addView(item, new LinearLayout.LayoutParams(-1, -2));
            cell.setOnClickListener(v -> {
                int tabId = RAIL_TABS[idx];
                showTab(tabId);
                tabs.select(tabId, true);
                refreshRail();
            });
            // 第 1060 轮：Pro 的选中项左侧有一条主色竖条；用 FrameLayout 叠一条 3dp 的 View
            FrameLayout railWrap = new FrameLayout(this);
            railWrap.addView(cell, new FrameLayout.LayoutParams(-1, -1));
            View railBar = new View(this);
            railBar.setBackgroundColor(0x00000000);
            FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                    (int) Theme.dp(this, 3f), -1);
            barLp.gravity = Gravity.START;
            railWrap.addView(railBar, barLp);
            railBar.setClickable(false);
            railBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.setClickable(false);   // 让点击冒泡到 railWrap（否则点标签没反应）
            railWrap.setClickable(true);
            railWrap.setOnClickListener(v -> {
                int tabId = RAIL_TABS[idx];
                showTab(tabId);
                tabs.select(tabId, true);
                refreshRail();
            });
            railBox.addView(railWrap, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 68f)));
            railBars.add(railBar);
            railItems.add(item);
        }
        // 精简/标准切换：横排标签撤掉后放到导轨底部
        TextView simpleToggle = new TextView(this);
        simpleToggle.setText("精简");
        simpleToggle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        simpleToggle.setGravity(Gravity.CENTER);
        simpleToggle.setPadding(0, (int) Theme.dp(this, 10f), 0, (int) Theme.dp(this, 10f));
        simpleToggle.setOnClickListener(v2 -> {
            prefs.simpleMode(!prefs.simpleMode());
            showTab(tab);
            refreshPanels();
        });
        railBox.addView(simpleToggle, new LinearLayout.LayoutParams(-1, -2));

        // 导轨放进 ScrollView：条目再多也不会被裁掉（第 513 轮：第 7 项「乱走」曾被挤出屏幕）
        ScrollView railScroll = new ScrollView(this);
        railScroll.setVerticalScrollBarEnabled(false);
        railScroll.addView(railBox, new LinearLayout.LayoutParams(-1, -2));
        contentRow.addView(railScroll, new LinearLayout.LayoutParams((int) Theme.dp(this, 56f), -1));

        tabs = new Segmented(this);
        tabs.items(java.util.Arrays.asList(railNames));
        tabs.listener(i -> showTab(i));

        panelHost = new FrameLayout(this);
        panelHost.setBackgroundColor(Theme.card());
        contentRow.addView(panelHost, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(-1, 0, 1.00f);
        crLp.topMargin = (int) Theme.dp(this, -17f);   // 第 812 轮：与 Pro 左栏起点对齐（上提 ~44px）
        root.addView(contentRow, crLp);
        expandRow = new LinearLayout(this);
        expandRow.setOrientation(LinearLayout.HORIZONTAL);
        expandRow.setGravity(Gravity.CENTER);
        expandRow.setVisibility(View.GONE);
        expandRow.addView(icon("input", "输入FEN", () -> inputFen()), lpw(-2, 0f));
        expandRow.addView(icon("copy2", "复制FEN", () -> copyFen()), lpw(-2, 0f));
        expandRow.addView(icon("delete1", "删除节点", () -> deleteNode()), lpw(-2, 0f));
        expandRow.addView(icon("openfile", "粘贴棋谱", () -> loadGame()), lpw(-2, 0f));
        expandRow.addView(icon("pullchess", "注释", () -> editComment()), lpw(-2, 0f));
        expandRow.addView(icon("scan", "识别棋盘", () -> toast("识局在连线面板里启用")), lpw(-2, 0f));
        expandRow.addView(icon("qipu2", "棋谱文件", () -> openFiles()), lpw(-2, 0f));
        expandRow.addView(icon("func", "引擎设置", () -> openSettings()), lpw(-2, 0f));
        expandRow.addView(icon("course", "复盘报告", this::reviewReport), lpw(-2, 0f));
        expandRow.addView(icon("tree1", "复盘历史", this::showReportHistory), lpw(-2, 0f));
        root.addView(expandRow, lp(-1, -2));

        setContentView(root);
        installDrawer();   // 抽屉要挂在 setContentView 之后
    }

    // ---------- 左侧抽屉（第 508 轮，照参考实现的 NavigationView） ----------

    View drawerLayer;
    LinearLayout drawerPanel;
    boolean drawerOpen;

    /** 在 setContentView 之后调用：把抽屉挂到 android.R.id.content 上，盖住整个界面。 */
    void installDrawer() {
        ViewGroup content = findViewById(android.R.id.content);
        if (content == null) return;

        FrameLayout layer = new FrameLayout(this);
        layer.setVisibility(View.GONE);

        View scrim = new View(this);
        scrim.setBackgroundColor(0x66000000);
        scrim.setOnClickListener(v -> closeDrawer());
        layer.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(Theme.card());
        drawerPanel.setPadding(0, (int) Theme.dp(this, 18f), 0, 0);
        // 第 1251 轮（用户反馈"抽屉里的行被挤出屏幕、翻页也找不到"）：
        // 抽屉以前是一个不可滚动的 LinearLayout，行一多就超屏。改成 ScrollView 包一层，
        // 白底铺在 ScrollView 上（panel 自身透明），滑动范围跟着内容走。
        android.widget.ScrollView drawerScroll = new android.widget.ScrollView(this);
        drawerScroll.setBackgroundColor(Theme.card());
        drawerScroll.setFillViewport(true);
        drawerScroll.setVerticalScrollBarEnabled(true);
        drawerScroll.addView(drawerPanel, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                (int) Theme.dp(this, 280f), -1);
        plp.gravity = Gravity.START;
        layer.addView(drawerScroll, plp);

        // 第 1133 轮：照 Pro 实机首页骨架——标题 / 权限与连线 / 快捷功能（登录、会员等无服务端项不假装）
        drawerPanel.addView(drawerHeader(), new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerSection("权限与连线"), new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerPerm("悬浮窗权限", canOverlay()), new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerPerm("无障碍权限", canA11y()), new LinearLayout.LayoutParams(-1, -2));
        TextView connectBtn = drawerPrimary("连线", () -> {
            closeDrawer();
            showTab(TAB_CONNECT);
            tabs.select(TAB_CONNECT, true);
            refreshRail();
        });
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 44f));
        cbp.topMargin = (int) Theme.dp(this, 6f);
        cbp.bottomMargin = (int) Theme.dp(this, 8f);
        cbp.leftMargin = (int) Theme.dp(this, 14f);
        cbp.rightMargin = (int) Theme.dp(this, 14f);
        drawerPanel.addView(connectBtn, cbp);

        drawerPanel.addView(drawerSection("快捷功能"), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout drawerQuick = new LinearLayout(this);
        drawerQuick.setOrientation(LinearLayout.HORIZONTAL);
        drawerQuick.setPadding((int) Theme.dp(this, 6f), 0, (int) Theme.dp(this, 6f), 0);
        drawerQuick.addView(navKey("setting", "设置", () -> { closeDrawer(); openSettings(); }), navLp());
        drawerQuick.addView(navKey("book", "棋谱", () -> { closeDrawer(); openFiles(); }), navLp());
        drawerQuick.addView(navKey("course", "复盘", () -> { closeDrawer(); reviewReport(); }), navLp());
        drawerQuick.addView(navKey("lianxian", "连线", () -> { closeDrawer(); showTab(TAB_CONNECT); }), navLp());
        drawerPanel.addView(drawerQuick,
                new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 56f)));

        View sep0 = new View(this);
        sep0.setBackgroundColor(Theme.separator());
        drawerPanel.addView(sep0, new LinearLayout.LayoutParams(-1, 1));

        String[] names = {"分析", "开局库", "导航", "优劣图", "编辑", "连线", "乱走"};
        final int[] DRAWER_TABS = {TAB_ANALYSE, TAB_BOOK, TAB_NAV, TAB_TREND,
                TAB_EDIT, TAB_CONNECT, TAB_CHAOS};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            drawerPanel.addView(drawerRow(names[i], () -> {
                closeDrawer();
                int tabId = DRAWER_TABS[idx];
                showTab(tabId);
                tabs.select(tabId, true);
                refreshRail();
            }), new LinearLayout.LayoutParams(-1, -2));
        }
        View sep = new View(this);
        sep.setBackgroundColor(Theme.separator());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 1);
        slp.topMargin = (int) Theme.dp(this, 8f);
        sep.setLayoutParams(slp);
        drawerPanel.addView(sep);
        drawerPanel.addView(drawerRow("复制棋谱", () -> { closeDrawer(); saveGame(); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("棋谱研习", () -> { closeDrawer(); StudyDialog.open(this); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("复盘报告", () -> { closeDrawer(); reviewReport(); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow(expanded ? "收起工具行" : "更多工具", () -> {
            closeDrawer();
            expanded = !expanded;
            expandRow.setVisibility(expanded ? View.VISIBLE : View.GONE);
            if (expanded) expandRow.bringToFront();
        }), new LinearLayout.LayoutParams(-1, -2));
        // 第 1059 轮：从顶栏挪下来的四项（顶栏只留 7 颗，与 Pro 数量一致）
        drawerPanel.addView(drawerRow("新局", () -> { closeDrawer(); newGame(); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("红方走一步", () -> { closeDrawer(); playOne(true); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("黑方走一步", () -> { closeDrawer(); playOne(false); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("变招（收回上一手重算）", () -> { closeDrawer(); retractLastAiMove(); }),
                new LinearLayout.LayoutParams(-1, -2));
        // 第 1253 轮（照参考站的「保存/分享」）：分享入口以前只有长按棋盘，抽屉里没有，用户找不到
        drawerPanel.addView(drawerRow("分享当前局面", () -> { closeDrawer(); sharePosition(); }),
                new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("连续分析", () -> { closeDrawer(); toggleAnalyse(); }),
                new LinearLayout.LayoutParams(-1, -2));
        // 第 818 轮：库表的两个开关搬进抽屉（面板里不再占一整行）
        drawerPanel.addView(drawerRow("只看推荐：" + (prefs.bookOnlyStrong() ? "开" : "关"), () -> {
            prefs.bookOnlyStrong(!prefs.bookOnlyStrong());
            closeDrawer();
            showTab(tab);
            refreshPanels();
        }), new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("按分差排序：" + (prefs.bookSortByDelta() ? "开" : "关"), () -> {
            prefs.bookSortByDelta(!prefs.bookSortByDelta());
            closeDrawer();
            showTab(tab);
            refreshPanels();
        }), new LinearLayout.LayoutParams(-1, -2));
        drawerPanel.addView(drawerRow("设置", () -> { closeDrawer(); openSettings(); }),
                new LinearLayout.LayoutParams(-1, -2));

        content.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        drawerLayer = layer;
    }

    private TextView drawerRow(String text, Runnable tap) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CALLOUT);
        t.setTextColor(Theme.label());
        t.setPadding((int) Theme.dp(this, 22f), (int) Theme.dp(this, 14f),
                (int) Theme.dp(this, 22f), (int) Theme.dp(this, 14f));
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    /** 第 1140 轮：使用说明弹窗（自带白底卡片——公共 Alert 的 Panel 背景在这版主题下没画出来）。 */
    private void showHelpDialog() {
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(this, 18f);
        box.setPadding(pad, pad, pad, (int) Theme.dp(this, 10f));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Theme.card());
        bg.setCornerRadius(Theme.dp(this, 16f));
        box.setBackground(bg);

        TextView title = new TextView(this);
        title.setText("使用说明");
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_TITLE3);
        title.getPaint().setFakeBoldText(true);
        title.setTextColor(Theme.label());
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        ScrollView sv = new ScrollView(this);
        TextView body = new TextView(this);
        body.setText("1) 顶栏 7 个图标：菜单 / 复制棋谱 / 编辑局面 / 连线 / 搜索 / 即时分析 / 筛选\n\n"
                + "2) 右上角「皮卡鱼标准」胶囊：点一下展开引擎与快捷动作，再点收回\n\n"
                + "3) 棋盘下方六键：开局 / 上一步 / 下一步 / 末局 / 翻转 / 指示线\n\n"
                + "4) 分析面板：点候选行看整条主变；开局库表点某行直接走那一步\n\n"
                + "5) 连线：先给「悬浮窗」与「无障碍」权限，再点抽屉里的「连线」");
        body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        body.setTextColor(Theme.secondaryLabel());
        body.setLineSpacing(Theme.dp(this, 3f), 1f);
        body.setPadding(0, (int) Theme.dp(this, 10f), 0, (int) Theme.dp(this, 6f));
        sv.addView(body);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1f);
        box.addView(sv, slp);

        TextView ok = new TextView(this);
        ok.setText("好");
        ok.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CALLOUT);
        ok.setTextColor(Theme.tint());
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(0, (int) Theme.dp(this, 10f), 0, (int) Theme.dp(this, 6f));
        ok.setOnClickListener(v -> d.dismiss());
        box.addView(ok);

        d.setContentView(box);
        d.show();
        if (d.getWindow() != null) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            d.getWindow().setLayout((int) (dm.widthPixels * 0.86f),
                    (int) Math.min(dm.heightPixels * 0.68f, Theme.dp(this, 560f)));
        }
    }

    /** 第 1133 轮：抽屉标题（图标 + 名称 + 副标题），照 Pro 实机首页。 */
    private View drawerHeader() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding((int) Theme.dp(this, 14f), (int) Theme.dp(this, 4f),
                (int) Theme.dp(this, 14f), (int) Theme.dp(this, 10f));
        TextView logo = new TextView(this);
        logo.setText("象");
        logo.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f);
        logo.setTextColor(0xFFFFFFFF);
        logo.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable lg = new android.graphics.drawable.GradientDrawable();
        lg.setColor(Theme.tint());
        lg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        logo.setBackground(lg);
        box.addView(logo, new LinearLayout.LayoutParams(
                (int) Theme.dp(this, 44f), (int) Theme.dp(this, 44f)));

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.leftMargin = (int) Theme.dp(this, 10f);
        TextView name = new TextView(this);
        name.setText("象棋分析");
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_TITLE3);
        name.setTextColor(Theme.label());
        TextView sub = new TextView(this);
        sub.setText("打谱 · 分析 · 连线");
        sub.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        sub.setTextColor(Theme.secondaryLabel());
        txt.addView(name);
        txt.addView(sub);
        box.addView(txt, tlp);
        return box;
    }

    /** 分组小标题（灰色，照 Pro 的「权限与连线」样式）。 */
    private View drawerSection(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        t.setTextColor(Theme.secondaryLabel());
        t.setPadding((int) Theme.dp(this, 16f), (int) Theme.dp(this, 10f),
                (int) Theme.dp(this, 16f), (int) Theme.dp(this, 2f));
        return t;
    }

    /** 权限行：✓/○ + 名称。 */
    private View drawerPerm(String label, boolean ok) {
        TextView t = new TextView(this);
        t.setText((ok ? "✓  " : "○  ") + label);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CALLOUT);
        t.setTextColor(ok ? Theme.tint() : Theme.secondaryLabel());
        t.setPadding((int) Theme.dp(this, 20f), (int) Theme.dp(this, 6f),
                (int) Theme.dp(this, 20f), (int) Theme.dp(this, 6f));
        return t;
    }

    /** 主按钮（青底白字圆角）。 */
    private TextView drawerPrimary(String text, Runnable tap) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CALLOUT);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(Theme.tint());
        g.setCornerRadius(Theme.dp(this, 10f));
        t.setBackground(g);
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    private boolean canOverlay() {
        try {
            return android.os.Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(this);
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean canA11y() {
        try {
            String on = android.provider.Settings.Secure.getString(getContentResolver(),
                    android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return on != null && on.contains(getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    void openDrawer() {
        if (drawerLayer == null || drawerOpen) return;
        drawerOpen = true;
        drawerLayer.setVisibility(View.VISIBLE);
        drawerPanel.setTranslationX(-Theme.dp(this, 300f));
        drawerPanel.animate().translationX(0f).setDuration(220).start();
    }

    void closeDrawer() {
        if (drawerLayer == null || !drawerOpen) return;
        drawerOpen = false;
        drawerPanel.animate().translationX(-Theme.dp(this, 300f)).setDuration(180)
                .withEndAction(() -> drawerLayer.setVisibility(View.GONE)).start();
    }

    /** 第 1132 轮：引擎行（Pro 实机是「引擎 [皮卡鱼925] [Pro官方云引擎]」两个胶囊）。 */
    private LinearLayout engineRowBox;
    private TextView engLocal, engJava;

    private View engineRow() {
        engineRowBox = new LinearLayout(this);
        engineRowBox.setOrientation(LinearLayout.HORIZONTAL);
        engineRowBox.setGravity(Gravity.CENTER_VERTICAL);
        engineRowBox.setBackgroundColor(Theme.card());
        engineRowBox.setPadding((int) Theme.dp(this, 12f), 0,
                (int) Theme.dp(this, 12f), 0);

        TextView label = new TextView(this);
        label.setText("引擎");
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        label.setTextColor(Theme.secondaryLabel());
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-2, -2);
        llp.rightMargin = (int) Theme.dp(this, 8f);
        engineRowBox.addView(label, llp);

        engLocal = enginePill(prefs.pikafishBuild().label());
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(-2, (int) Theme.dp(this, 28f));
        lp1.rightMargin = (int) Theme.dp(this, 8f);
        engineRowBox.addView(engLocal, lp1);

        engJava = enginePill("Java 内置");
        engineRowBox.addView(engJava, new LinearLayout.LayoutParams(-2, (int) Theme.dp(this, 28f)));

        engLocal.setOnClickListener(v -> showEngineMenu());
        engJava.setOnClickListener(v -> selectEngine(null));
        refreshEngineRow();
        // 收起由外层 enginePanelBox 控制（第 1134 轮修正：这里不能把行本身隐藏）
        return engineRowBox;
    }

    /** 第 1134 轮：展开抽屉 = 引擎行 + 快捷动作行（照着 Pro 实机截图的两段式面板）。 */
    private LinearLayout enginePanelBox;

    private View enginePanel() {
        enginePanelBox = new LinearLayout(this);
        enginePanelBox.setOrientation(LinearLayout.VERTICAL);
        enginePanelBox.setBackgroundColor(Theme.card());
        enginePanelBox.addView(engineRow(),
                new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 40f)));

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setGravity(Gravity.CENTER_VERTICAL);
        quick.setPadding((int) Theme.dp(this, 6f), 0, (int) Theme.dp(this, 6f),
                (int) Theme.dp(this, 4f));
        quick.addView(navKey("newfile", "新局", () -> newGame()), navLp());
        quick.addView(navKey("copy1", "记谱", () -> saveGame()), navLp());
        quick.addView(navKey("analyse1", "推演", () -> toggleAnalyse()), navLp());
        quick.addView(navKey("course", "复盘", () -> reviewReport()), navLp());
        quick.addView(navKey("tree1", "分支图", () -> {
            showTab(TAB_NAV);
            tabs.select(TAB_NAV, true);
            refreshRail();
        }), navLp());
        quick.addView(navKey("gear", "设置", () -> openSettings()), navLp());
        enginePanelBox.addView(quick,
                new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));

        // 第 1132 轮：第二行快捷动作（对齐 Pro 实机截图的第二排）
        LinearLayout quick2 = new LinearLayout(this);
        quick2.setOrientation(LinearLayout.HORIZONTAL);
        quick2.setGravity(Gravity.CENTER_VERTICAL);
        quick2.setPadding((int) Theme.dp(this, 6f), 0, (int) Theme.dp(this, 6f),
                (int) Theme.dp(this, 4f));
        quick2.addView(navKey("input", "输入Fen", () -> inputFen()), navLp());
        quick2.addView(navKey("copy2", "复制Fen", () -> copyFen()), navLp());
        quick2.addView(navKey("openfile", "打开棋谱", () -> openFiles()), navLp());
        quick2.addView(navKey("edit", "编辑", () -> {
            showTab(TAB_EDIT);
            tabs.select(TAB_EDIT, true);
            refreshRail();
        }), navLp());
        quick2.addView(navKey("save", "保存棋谱", () -> saveGame()), navLp());
        quick2.addView(navKey("scan", "图片识别", () -> importImage()), navLp());
        quick2.addView(navKey("help", "使用说明", () -> {
            closeDrawer();
            showHelpDialog();
        }), navLp());
        enginePanelBox.addView(quick2,
                new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));

        enginePanelBox.setVisibility(View.GONE);
        return enginePanelBox;
    }

    private TextView enginePill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        t.setGravity(Gravity.CENTER);
        t.setPadding((int) Theme.dp(this, 12f), 0, (int) Theme.dp(this, 12f), 0);
        return t;
    }

    private void refreshEngineRow() {
        if (engLocal == null || engJava == null) return;
        boolean java = prefs.engineChoice() == 1;
        engLocal.setText(prefs.pikafishBuild().label());
        styleEnginePill(engLocal, !java);
        styleEnginePill(engJava, java);
    }

    private void styleEnginePill(TextView t, boolean active) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(active ? Theme.tint() : hsh.ou.zz.ios.Theme.proPillFill());
        g.setCornerRadius(Theme.dp(this, 14f));
        t.setBackground(g);
        t.setTextColor(active ? 0xFFFFFFFF : Theme.label());
    }

    private View topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        // 顶栏对齐参考：白底 + 左右 12dp、上下 4dp（第 499 轮）
        bar.setBackgroundColor(Theme.card());
        int widthDp = getResources().getConfiguration().screenWidthDp;
        float iconSize = widthDp > 0 ? Math.min(30f, Math.max(24f, (widthDp - 110f) / 8f)) : 30f;
        bar.setPadding((int) Theme.dp(this, 12f), (int) Theme.dp(this, 4f),
                (int) Theme.dp(this, 12f), (int) Theme.dp(this, 4f));
        // 第 1058 轮：顶栏按 Pro 的顺序重排——
        bar.addView(iconVec(0, "菜单", this::openDrawer).size(iconSize), lpw(-2, 0f));
        bar.addView(iconVec(11, "复制棋谱", this::saveGame).size(iconSize), lpw(-2, 0f));
        redBtn = iconVec(10, "红方引擎控制（关）", () -> toggleAuto(true))
                .tint(Theme.red()).sideIndicator().size(iconSize);
        blackBtn = iconVec(10, "黑方引擎控制（关）", () -> toggleAuto(false))
                .tint(Theme.label()).sideIndicator().size(iconSize);
        bar.addView(redBtn, lpw(-2, 0f));
        bar.addView(blackBtn, lpw(-2, 0f));
        refreshAutoControls();
        analyseBtn = iconVec(4, "连续分析当前局面", this::toggleAnalyse).size(iconSize);
        bar.addView(analyseBtn, lpw(-2, 0f));
        bar.addView(iconVec(5, "即时分析", this::instanceRun).size(iconSize), lpw(-2, 0f));
        bar.addView(iconVec(13, "编辑局面", () -> {
            showTab(TAB_EDIT);
            tabs.select(TAB_EDIT, true);
            refreshRail();
        }).size(iconSize), lpw(-2, 0f));
        // 弹性空白：把胶囊与设置推到最右（Pro 的胶囊是右对齐的）
        View spacer = new View(this);
        bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        // 引擎胶囊（对齐参考实现右上角的「皮卡鱼925 ▾」）：显示引擎名 + 档位，点一下切档
        engineChip = new TextView(this);
        engineChip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        engineChip.setTextColor(Theme.tint());
        engineChip.setGravity(Gravity.CENTER);
        engineChip.setSingleLine(true);
        engineChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (widthDp > 0) engineChip.setMaxWidth((int) Theme.dp(this, Math.max(64f, widthDp - 8 * iconSize - 8f)));
        // 第 1055 轮：对齐 Pro 右上角「🛡 皮卡鱼925 ▾」——灰底圆角药丸 + 盾牌前缀
        android.graphics.drawable.GradientDrawable chipBg = new android.graphics.drawable.GradientDrawable();
        chipBg.setColor(hsh.ou.zz.ios.Theme.proPillFill());
        chipBg.setCornerRadius(Theme.dp(this, 14f));
        engineChip.setBackground(chipBg);
        engineChip.setPadding((int) Theme.dp(this, 12f), (int) Theme.dp(this, 6f),
                (int) Theme.dp(this, 12f), (int) Theme.dp(this, 6f));
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
        chipLp.leftMargin = (int) Theme.dp(this, 4f);
        engineChip.setOnClickListener(v -> toggleEngineRow());
        bar.addView(engineChip, chipLp);
        refreshEngineChip();
        // 顶栏右侧对齐参考：搜索（跳步）+ 设置。
        // 翻转/指示线只留在下方六键里——原来这里与六键功能重复（第 536 轮）
        bar.addView(iconVec(12, "筛选", () -> {
            prefs.bookOnlyStrong(!prefs.bookOnlyStrong());
            refreshPanels();
            toast(prefs.bookOnlyStrong() ? "只看推荐：开" : "只看推荐：关");
        }).size(iconSize), lpw(-2, 0f));   // 12 = 漏斗，对齐 Pro 第 7 颗
        bar.setPadding((int) Theme.dp(this, 2f), 0, (int) Theme.dp(this, 2f), 0);
        return bar;
    }

    /**
     * 棋盘下方的「图标 + 文字」导航键（对齐参考实现：开局/上一步/下一步/末局/翻转/指示线）。
     *
     * @param name 图标资源名（assets/ui/*.png）
     */
    /** 导航行子项布局：宽度 0 + 权重 1，高度按内容（注意不能用 lpw——它的 height 是 0）。 */
    private LinearLayout.LayoutParams navLp() {
        return new LinearLayout.LayoutParams(0, -2, 1f);
    }

    private View navKey(String name, String label, Runnable tap) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        // 第 1052 轮：图标按钮自己会吃掉点击（b.onClick 内部 setOnClickListener），
        // 所以下划线更新必须挂在**同一个** Runnable 上，否则点图标时下划线不亮。
        final View[] lineRef = new View[1];
        Runnable act = () -> {
            tap.run();
            View ln = lineRef[0];
            if (ln != null) {
                for (View other : navLines) if (other != ln) other.setBackgroundColor(0x00000000);
                ln.setBackgroundColor(hsh.ou.zz.ios.Theme.proUnderline());
                lastNavLine = ln;
            }
        };
        Icons.Button b = new Icons.Button(this, name, Theme.label());
        b.setContentDescription(label);
        b.onClick(act);
        box.addView(b, new LinearLayout.LayoutParams(
                (int) Theme.dp(this, 24f), (int) Theme.dp(this, 24f)));
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_CAPTION);
        tv.setTextColor(Theme.secondaryLabel());
        tv.setGravity(Gravity.CENTER);
        box.addView(tv, new LinearLayout.LayoutParams(-2, -2));
        // 第 1052 轮：Pro 的导航行给"刚点过的项"加一条粉色下划线（#EC7A9D）。
        View line = new View(this);
        line.setBackgroundColor(0x00000000);
        box.addView(line, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 2f)));
        lineRef[0] = line;
        box.setClickable(true);
        box.setOnClickListener(v -> act.run());
        navLines.add(line);
        return box;
    }
    private View bottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        // 底部手势条会盖住文字：留出 10dp 安全区（第 498 轮真机实测被裁）
        bar.setPadding(0, (int) Theme.dp(this, 2f), 0, (int) Theme.dp(this, 10f));
        bar.addView(icon("updown", "更多", () -> {
            expanded = !expanded;
            expandRow.setVisibility(expanded ? View.VISIBLE : View.GONE);
            if (expanded) expandRow.bringToFront();   // 开局库/连线页会盖住它，提到最前才点得到
        }), lpw(-2, 0f));
        // 底栏只留「导航行没有的功能」：上一步/下一步/首着/末着已挪到棋盘下那一行（第 498 轮）
        bar.addView(navKey("edit", "编辑局面", () -> {
            showTab(TAB_EDIT);
            tabs.select(TAB_EDIT, true);
        }), navLp());
        bar.addView(navKey("copy1", "复制棋谱", () -> saveGame()), navLp());
        bar.addView(navKey("course", "复盘报告", this::reviewReport), navLp());
        return bar;
    }

    /** 顶栏矢量图标（第 495 轮）：线性描边，风格对齐参考实现。 */
    private Icons.Button iconVec(int kind, String desc, Runnable r) {
        Icons.Button b = new Icons.Button(this, kind, Theme.label());
        b.setContentDescription(desc);
        b.onClick(r);
        return b;
    }

    private Icons.Button icon(String name, String desc, Runnable r) {
        Icons.Button b = new Icons.Button(this, name, Theme.label());
        b.setContentDescription(desc);
        b.onClick(r);
        return b;
    }

    // ---------- 资源 ----------

    private void reloadBook() {
        book = OpeningBook.loadInstalled(this, Files.dir(this));
        book.title("标准开局库 " + book.size() + " 着");
        rateNode = null;
    }

    private void loadAssets() {
        skins = Skin.loadAll(this);
        skin = skins.isEmpty() ? null : skins.get(0);
        for (Skin s : skins) {
            if (s.id.equals(prefs.skin())) skin = s;
        }
        if (skin != null) {
            view.skin(skin);
            if (ePanel != null) ePanel.palette.skin(skin);
        }
        reloadBook();
        refreshStatus();
        refreshEngineChip();
        // 调试开关：`am start -n hsh.ou.zz/.MainActivity --ez auto_once true`
        // 只影响本次进程（不写偏好），给冒烟脚本用，避免脚本去改用户的「自动对走」设置
        if (getIntent() != null && getIntent().getBooleanExtra("auto_once", false)) {
            autoRed = true;
            autoBlack = true;
            refreshAutoControls();
            analysing = true;
            ui.postDelayed(this::think, 600);
        }
        applyDebugSkinIfAny();   // 调试：--es skin flat（真机换肤对比用）
        applyDebugFenIfAny();
        applyDebugPlayPathIfAny();
    }

    /**
     * 调试开关：`am start -n hsh.ou.zz/.MainActivity --es fen "<FEN>"`。
     *
     * <p>真机 A/B 需要"喂指定局面"，而 `adb shell input text` 会被中文输入法改成候选词
     * （实测 FEN 变成「人把卡包人…」），所以走 intent 比模拟键盘可靠。
     */
    private void applyDebugFenIfAny() {
        if (getIntent() == null) return;
        String fen = getIntent().getStringExtra("fen");
        if (fen == null || fen.trim().isEmpty()) return;
        Board probe = new Board();
        if (!probe.fromFen(fen)) {
            toast("调试 FEN 无法解析，忽略");
            return;
        }
        tree.newGame();
        System.arraycopy(probe.sq, 0, tree.board.sq, 0, 90);
        tree.board.redToMove = probe.redToMove;
        tree.syncRoot();
        afterNavigate();
        toast("已载入调试局面");
    }

    /**
     * 调试开关：`am start -n hsh.ou.zz/.MainActivity --es playpath "u1,u2,..."`。
     *
     * <p>为什么需要它（第 1033 轮）：开局库是**按路径键**的（`trained.book` 的 parent 字段是 `p:a,b,c`），
     * 用 `--es fen` 载入的局面没有路径，面板不会查库 —— 实测 `hit=0/3`。要验证"深库在真机上真的能用"，
     * 必须让 App 自己按正常流程把这些着法走出来，这样路径才存在。
     */
    private void applyDebugPlayPathIfAny() {
        if (getIntent() == null) return;
        String raw = getIntent().getStringExtra("playpath");
        if (raw == null || raw.trim().isEmpty()) return;
        tree.newGame();
        int ok = 0, bad = 0;
        for (String u : raw.split(",")) {
            String uci = u.trim();
            if (uci.isEmpty()) continue;
            int mv = Notation.uciToPacked(uci);
            if (mv <= 0 || !tree.board.legal(mv)) { bad++; continue; }
            tree.play(mv);
            ok++;
        }
        afterNavigate();
        toast("回放 " + ok + " 步" + (bad > 0 ? "（" + bad + " 步非法）" : ""));
    }

    /**
     * 调试开关：`am start -n hsh.ou.zz/.MainActivity --es skin flat`。
     *
     * <p>设置页的换肤是横向预览卡（dump 里没有文字），自动化点不准；走 intent 既能换肤，
     * 也方便"同一局面两套皮肤"并排截图对比。
     */
    private void applyDebugSkinIfAny() {
        if (getIntent() == null) return;
        String id = getIntent().getStringExtra("skin");
        if (id == null || id.trim().isEmpty()) return;
        Skin want = null;
        for (Skin s : skins) if (s.id.equals(id)) want = s;
        if (want == null) { toast("没有皮肤 " + id); return; }
        prefs.skin(id);
        skin = want;
        view.skin(want);
        if (ePanel != null) ePanel.palette.skin(want);
        toast("皮肤：" + want.display);
    }

    private void startEngine() {
        XqSearch.ASPIRATION_HALF = QualityPreset.aspiration(prefs.quality());   // 窗口随档位走
        chaosConfig = buildChaosConfig();
        engine = new Engine(this);
        engine.configure(prefs.threads(), prefs.hash(), 3);
        engine.setChaos(chaosConfig);
        engine.start(this, new EngineUi(this, engine));

        status.setOnClickListener(v -> retryFromStatus());
    }

    private final Runnable stallMonitor = new Runnable() {
        @Override public void run() {
            if (!visible || isFinishing() || isDestroyed()) return;
            if (engine != null && engine.isThinking()
                    && StallWatcher.shouldWarn(System.currentTimeMillis(), lastInfoAt, stallWarned)) {
                stallWarned = true;
                stallHintShown = true;
                toast(StallWatcher.warnText());
            }
            ui.postDelayed(this, 2000);
        }
    };

    ChaosConfig buildChaosConfig() {
        return prefs.chaosConfig();
    }

    void saveChaosPrefs(ChaosConfig c) {
        prefs.saveChaos(c);
    }

    ChaosContext buildChaosContext() {
        Set<String> legal = new HashSet<>();
        for (int m : tree.board.genMoves(tree.board.redToMove)) {
            if (tree.board.legal(m)) {
                legal.add(Notation.packedToUci(m));
            }
        }
        return ChaosContext.builder()
                .evalCp(0)
                .ply(tree.plies())
                .legalMoves(legal)
                .build();
    }

    // ---------- 交互 ----------

    void onPoint(int idx) {
        if (view.editMode()) {
            onEditPoint(idx);
            return;
        }
        if (engineOwnsTurn()) {
            toast(tree.board.redToMove ? "红方由引擎走棋" : "黑方由引擎走棋");
            return;
        }
        // 选中/落子/取消的判定在 TapFlow（宿主机有断言）；这里只负责把结果落到界面与树上
        TapFlow.Step step = TapFlow.decide(view.selected(), idx, tree.board);
        if (step.action == TapFlow.Action.MOVE) {
            int packed = step.from * 90 + step.to;
            view.select(-1);
            if (tree.play(packed)) afterMove(packed);
        } else if (step.action == TapFlow.Action.CLEAR) {
            view.select(-1);
        } else {
            view.select(step.from);
        }
    }

    void onEditPoint(int idx) {
        if (editPiece == Integer.MIN_VALUE) {
            tree.board.sq[idx] = 0;
            view.select(-1);
            view.invalidate();
            return;
        }
        tree.board.sq[idx] = editPiece;
        view.invalidate();
    }

    void afterNavigate() {
        // Stop dispatch from the old position before invalidating its queued UI callbacks.
        stopSearch();
        oneMove = false;
        view.setLastMove(tree.cur.isRoot() ? -1 : tree.cur.packed / 90,
                tree.cur.isRoot() ? -1 : tree.cur.packed % 90);
        view.select(-1);
        byPv.clear();
        lastLines.clear();
        view.setPvArrows(new ArrayList<>());
        refreshStatus();
        refreshEngineChip();
        refreshPanels();
        refreshCurve();
        resumeSearchIfNeeded();
    }

    /** 终局结论；未终局返回 null。逻辑在 GameState（纯函数，宿主机有测试）。 */
    String gameOverText() {
        // 先判将死/困毙（与重复无关）；再看重复：长将判负，普通重复判和
        String decisive = GameState.over(tree.board, 1);
        if (decisive != null) return decisive;
        String repetition = tree.repetitionVerdict(prefs.rule());   // 棋规三选项真正生效（第 691 轮）
        if (repetition != null) return repetition;
        return GameState.noCaptureVerdict(tree.pliesSinceCapture());
    }

    /** 终局时关掉自动走子；同一局面只提示一次。 */
    void handleGameOver(String over) {
        if (over == null) {
            lastOverNode = null;
            return;
        }
        if (tree.cur == lastOverNode) return;
        lastOverNode = tree.cur;
        autoRed = false;
        autoBlack = false;
        oneMove = false;
        setAnalysisEnabled(false);
        refreshAutoControls();
        toast("终局：" + over);
    }

    GameTree.Node lastOverNode;

    void refreshStatus() {
        if (tree.board.kingSq(true) < 0 || tree.board.kingSq(false) < 0) {
            status.setText("局面已被编辑，点「完成」前引擎可能判不出胜负");
            return;
        }
        List<String> matched = new ArrayList<>();
        int node = 0;
        boolean inBook = false;
        int bookKids = 0;
        if (book != null) {
            List<String> path = tree.uciPath();
            node = book.descend(path, matched);
            // 整条着法路径都在库里才算“在谱”；深度 0（开局）也算
            inBook = matched.size() == path.size();
            java.util.List<OpeningBook.Entry> kids = book.at(node);
            bookKids = kids == null ? 0 : kids.size();
        }
        int depth = tree.plies();
        boolean inCheck = tree.board.attacked(tree.board.kingSq(tree.board.redToMove),
                !tree.board.redToMove);
        String over = gameOverText();
        if (over != null) {
            status.setText(over);
            handleGameOver(over);
            return;
        }
        lastOverNode = null;
        // 自定义局面不能拿开局库说事：库里只认标准开局起手的着法路径
        String bookTag = StatusLine.bookTagFor(prefs.bookOn(),
                StatusLine.bookApplicable(tree.rootFen()), inBook, bookKids);
        status.setText(StatusLine.describe(depth, tree.board.redToMove, inCheck,
                tree.repetitionCount(), bookTag, GameState.progressNote(tree.pliesSinceCapture())));
        // 评分口径：库内前 5 步不计分，一旦脱库立刻恢复（第 560 轮，对齐 Pro 的观感）
        boolean scoreInBook = prefs.bookOn() && StatusLine.bookApplicable(tree.rootFen()) && inBook;
        if (aPanel != null) aPanel.bookState(scoreInBook, depth);
        if (aSimple != null) aSimple.bookState(scoreInBook, depth);
    }

    /** 长按分析标题：把当前局面的静态评估拆开看（不依赖搜索深度，引擎在算的时候也能看）。 */
    void showEvalBreakdown() {
        Board probe = new Board();
        if (!probe.fromFen(tree.board.fen())) return;
        EvalBreakdown now = EvalBreakdown.of(probe);

        // 引擎首选那一手走下去会变成什么样（同一视角，能直接比）
        String bestUci = lastLines.isEmpty() || lastLines.get(0).pv.isEmpty()
                ? null : lastLines.get(0).pv.get(0);
        EvalBreakdown after = null;
        String bestName = null;
        if (bestUci != null) {
            int m = Notation.uciToPacked(bestUci);
            if (m > 0 && probe.legal(m)) {
                bestName = Notation.san(probe, m / 90, m % 90);
                Board next = new Board();
                if (next.fromFen(probe.fen())) {
                    next.make(m);
                    after = EvalBreakdown.of(next);
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("现在：").append(now.line());
        if (after != null) {
            sb.append("\n\n走「").append(bestName).append("」后：").append(after.line());
            sb.append("\n变化：物质 ").append(diff(after.material - now.material))
                    .append(" · 位置 ").append(diff(after.positional - now.positional))
                    .append(" · 合计 ").append(diff(after.total - now.total));
        } else {
            sb.append("\n\n（还没有引擎首选，等分析出结果后再长按可看对比）");
        }
        sb.append("\n\n物质按 俥9 馬4 炮4.5 仕相2 兵1 计（将帅不计分）；")
                .append("位置分来自各子位置表；两者都换算成红方视角。");

        TextView body = new TextView(this);
        body.setText(sb.toString());
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        body.setTextColor(Theme.label());
        int pad = (int) Theme.dp(this, 16f);
        body.setPadding(pad, pad, pad, pad);
        showSheet("评估拆解", body);
    }

    /** 带符号的差值文字。 */
    static String diff(int cp) {
        return (cp >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", cp / 100f);
    }

    /** 点分析面板里的候选：把这条主变按中文着法排出来（走不下去就停，不硬凑）。 */
    void showPv(Engine.Line line) {
        if (line == null || line.pv == null || line.pv.isEmpty()) {
            toast("这一条没有后续着法");
            return;
        }
        Board probe = new Board();
        if (!probe.fromFen(tree.board.fen())) return;
        List<Integer> pvMoves = new ArrayList<>();
        List<String> sans = new ArrayList<>();
        for (String u : line.pv) {
            int packed = Notation.uciToPacked(u);
            if (packed <= 0 || !probe.legal(packed)) break;
            sans.add(Notation.san(probe, packed / 90, packed % 90));
            pvMoves.add(packed);
            probe.make(packed);
            if (pvMoves.size() >= 10) break;
        }
        int n = pvMoves.size();
        if (n == 0) {
            toast("这条主变的着法在当前局面不合法");
            return;
        }
        final List<Integer> seq = pvMoves;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(this, 12f);
        TextView head = new TextView(this);
        head.setText("点任意一步就走到那个局面（会作为变着挂在当前节点下）");
        head.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        head.setTextColor(Theme.secondaryLabel());
        head.setPadding(pad, pad, pad, pad / 2);
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));
        for (int i = 0; i < seq.size(); i++) {
            final int upTo = i + 1;
            final String san = sans.get(i);
            TextView row = new TextView(this);
            row.setText((i + 1) + ".  " + san);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            row.setTextColor(Theme.tint());
            row.setPadding(pad, pad / 2 + (int) Theme.dp(this, 6f), pad,
                    pad / 2 + (int) Theme.dp(this, 6f));
            row.setOnClickListener(v -> jumpPv(seq, upTo));
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        showSheet("主变 · " + n + " 步（" + line.text() + "）", sc);
    }

    /** 把主变前 upTo 步落到树上（挂变着），并跳过去。 */
    void jumpPv(List<Integer> seq, int upTo) {
        int applied = tree.playAll(new ArrayList<>(seq.subList(0, Math.min(upTo, seq.size()))));
        dismissTop();
        if (applied == 0) {
            toast("这步在当前局面走不通");
            return;
        }
        afterNavigate();
        toast("已走到主变第 " + applied + " 步");
    }

    /** 导航面板右侧输入框直接写回当前节点的注释（空内容就不留垃圾）。 */
    void saveComment(String text) {
        if (tree.cur.isRoot()) return;
        String t = text == null ? "" : text.trim();
        if (t.equals(tree.cur.comment)) return;
        tree.cur.comment = t;
    }

    private void refreshAnalysisRows() {
        boolean simple = prefs.simpleMode() && tab <= TAB_NAV;
        Panels.Analyse panel = simple ? aSimple : aPanel;
        if (panel == null || (!simple && tab != TAB_ANALYSE)) return;
        if (engine != null) panel.cpPerPt = engine.cpPerPoint();
        panel.showCp = prefs.scoreCp();
        panel.rates = bookRatesForCurrent();
        panel.show(lastLines, tree);
    }

    void refreshPanels() {
        if (prefs.simpleMode() && tab <= TAB_NAV) {
            refreshAnalysisRows();
            showBookPanelInto(bSimple);
            nSimple.show(tree);
            nSimple.setComment(tree.cur.isRoot() ? "" : tree.cur.comment);
            return;
        }
        refreshAnalysisRows();
        if (tab == TAB_BOOK) showBookPanel();
        if (tab == TAB_NAV) {
            nPanel.show(tree);
            nPanel.setComment(tree.cur.isRoot() ? "" : tree.cur.comment);
        }
        if (tab == TAB_CONNECT) refreshConnect();
        if (tab == TAB_CHAOS) {
            cPanelChaos.show(chaosConfig,
                    engine == null ? null : engine.getChaosPicker().stats(),
                    engine == null ? null : engine.getChaosPicker().lastDecision());
        }
    }

    void refreshConnect() {
        if (cPanel == null) return;
        cPanel.status(android.provider.Settings.canDrawOverlays(this),
                hsh.ou.zz.connect.AutoMoveService.isOn());
        cPanel.side(prefs.connectSide());
        cPanel.gesture(prefs.connectGesture());
        hsh.ou.zz.connect.ConnectService cs = hsh.ou.zz.connect.ConnectService.instance;
        int n;
        if (cs != null) {
            n = cs.variantCount();
        } else {
            String sid = prefs.connectSkin();
            if (sid == null || sid.isEmpty()) sid = prefs.skin();
            n = hsh.ou.zz.connect.VariantStore.count(this, sid);
        }
        cPanel.variants(n);
    }

    @Override
    public void side() {
        prefs.connectSide("red".equals(prefs.connectSide()) ? "black" : "red");
        refreshConnect();
    }

    @Override
    public void gesture() {
        prefs.connectGesture("tap".equals(prefs.connectGesture()) ? "swipe" : "tap");
        refreshConnect();
    }

    @Override
    public void variants() {
        hsh.ou.zz.connect.ConnectService cs = hsh.ou.zz.connect.ConnectService.instance;
        String sid = prefs.connectSkin();
        if (sid == null || sid.isEmpty()) sid = prefs.skin();
        int n = cs == null ? hsh.ou.zz.connect.VariantStore.count(this, sid) : cs.variantCount();
        if (n <= 0) {
            toast("还没有学到高亮模板；连线走几步后会自动学");
            return;
        }
        if (System.currentTimeMillis() - variantClearAt > 4000) {
            variantClearAt = System.currentTimeMillis();
            toast("再点一次「已学高亮模板」清除这 " + n + " 个模板");
            return;
        }
        variantClearAt = 0;
        if (cs != null) {
            cs.clearVariants();
        } else {
            hsh.ou.zz.connect.VariantStore.clear(this, sid);
        }
        refreshConnect();
        toast("已清除高亮模板，之后会重新学习");
    }

    @Override
    public void testTarget() {
        toast("切到目标 App，点悬浮条上的「试走」");
    }


    void showBookPanel() {
        showBookPanelInto(bPanel);
    }

    void setBookOrder(int mode) {
        prefs.bookOrder(mode);
        prefs.bookSortByDelta(false);
        refreshVisibleBookPanel();
    }

    private void refreshVisibleBookPanel() {
        if (prefs.simpleMode() && tab <= TAB_NAV && bSimple != null) {
            showBookPanelInto(bSimple);
        } else if (tab == TAB_BOOK && bPanel != null) {
            showBookPanel();
        }
    }

    void showBookPanelInto(Panels.Book target) {
        target.setOrder(prefs.bookOrder(), prefs.bookSortByDelta());
        target.sideHint = tree.board.redToMove ? "红方" : "黑方";
        float cpPerPoint = engine == null ? Units.perPoint : engine.cpPerPoint();
        if (!prefs.bookOn() || book == null) {
            target.show(java.util.Collections.emptyList(), 0, null, null, true, 0, 0, cpPerPoint);
            return;
        }
        List<String> path = tree.uciPath();
        List<String> matched = new ArrayList<>();
        boolean applicable = StatusLine.bookApplicable(tree.rootFen());
        int node = applicable ? book.descend(path, matched) : 0;
        String engineBest = lastLines.isEmpty() || lastLines.get(0).pv.isEmpty()
                ? null : lastLines.get(0).pv.get(0);
        boolean inBook = applicable && matched.size() == path.size();
        int offBookPly = applicable && !inBook ? matched.size() + 1 : 0;
        List<OpeningBook.Entry> entries = inBook ? book.at(node) : java.util.Collections.emptyList();
        if (prefs.bookOnlyStrong()) entries = BookFilter.onlyStrong(entries);
        target.show(entries, matched.size(), engineBest, BookCompare.engineScores(lastLines, tree.board.redToMove),
                inBook, offBookPly, lastLines.size(), cpPerPoint);
    }

    final Cand.Frames byPv = new Cand.Frames();

    /** 当前步的红方视角分数：引擎给的是「走子方视角」，黑方走时要取反。 */
    void noteEval(Engine.Line l) {
        if (l.multipv != 1) return;
        int cp = l.mate ? (l.score > 0 ? 900 : -900) : l.score;
        // 浅搜索不覆盖深搜索：否则两段式里的短搜索会把主搜索的分冲掉（曲线出现孤峰）
        int redCp = tree.board.redToMove ? cp : -cp;
        if (l.depth < tree.cur.engineDepth) return;
        // 顺手记在当前节点上：导航里能直接看到"这个局面引擎怎么看"
        tree.cur.engineCp = redCp;
        tree.cur.engineDepth = l.depth;
        // 从这个局面出发的首选：子节点据此判断"自己是不是引擎那手"
        tree.cur.engineBest = l.pv.isEmpty() ? null : l.pv.get(0);
        tree.cur.engineTt = l.ttPercent;
        tree.cur.engineNodes = l.nodes;
        refreshCurve();
    }

    void refreshCurve() {
        int[] arr = Trend.scores(tree.currentLine());
        int worst = Trend.worstDrop(arr);
        int cur = tree.plies();
        if (aPanel != null) aPanel.setCurve(arr, cur, worst);
        if (aSimple != null) aSimple.setCurve(arr, cur, worst);
        if (trendCurve != null) {
            trendCurve.setSeries(arr, cur, worst);
            if (trendTip != null) trendTip.setText("共 " + (arr.length - 1) + " 步 · "
                    + (worst > 0 ? "红方掉分最多在第 " + worst + " 步" : "点曲线可跳到对应步"));
        }
    }

    /** 从根到叶的主变节点（index 0 = 根），用于曲线跳步。 */
    List<GameTree.Node> fullLine() {
        List<GameTree.Node> out = new ArrayList<>();
        out.add(tree.root);
        GameTree.Node n = tree.root;
        while (!n.children.isEmpty()) {
            n = n.children.get(0);
            out.add(n);
        }
        return out;
    }

    /** 点曲线跳到第 ply 步。 */
    /**
     * 复盘报告：总步数 / 开局库命中 / 评估覆盖 / 双方最大失误。
     *
     * <p>分数都是「红方视角」，所以红方掉分 = arr[i] - arr[i+1]，黑方掉分相反。
     */
    void reviewReport() {
        List<GameTree.Node> line = fullLine();
        int plies = line.size() - 1;   // fullLine() **含根**，所以这里要减一（与 path() 的约定相反）
        if (plies <= 0) {
            toast("还没走棋，先走几步再来复盘");
            return;
        }
        List<String> reportPath = new ArrayList<>(plies);
        for (int i = 1; i < line.size(); i++) reportPath.add(Notation.packedToUci(line.get(i).packed));
        int[] evalCurve = Trend.scores(line);
        int evaluated = 0;
        for (int i = 1; i <= plies; i++) {   // 步数口径：不含根节点
            if (evalCurve[i] != Trend.MISSING) evaluated++;
        }
        int bookPlies = 0;
        if (book != null && StatusLine.bookApplicable(tree.rootFen())) {
            List<String> matched = new ArrayList<>();
            book.descend(reportPath, matched);
            bookPlies = matched.size();
        }

        StringBuilder sb = new StringBuilder();
        String when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(new java.util.Date());
        String engineTag = engine == null ? null
                : engine.displayName() + " · " + QualityPreset.fullTag(prefs.quality());
        int searchDepth = lastLines.isEmpty() ? -1 : lastLines.get(0).depth;
        long knps = lastLines.isEmpty() || lastLines.get(0).nps <= 0 ? 0
                : lastLines.get(0).nps / 1000L;
        sb.append(ReportHeader.describe(when, plies, tree.board.redToMove, engineTag,
                tree.board.fen(), tree.rootFen(), searchDepth, knps));   // 第 841 轮：局面=当前，起局=根
        sb.append("\n\n总步数 ").append(plies).append(" 手");
        sb.append(" · 开局库命中 ").append(ReportGaps.hitRate(bookPlies, plies));
        sb.append(" · 有引擎评分 ").append(ReportGaps.hitRate(evaluated, plies));
        if (evaluated < 3) {
            sb.append("\n\n提示：开「连续分析」走棋，评分越多，报告越准。");
        }

        // 数据不足时说明原因，别让"没发现失误"被误读成"下得干净"
        String gap = ReportGaps.note(plies, evaluated, prefs.quality());
        if (!gap.isEmpty()) sb.append("\n\n").append(gap);

        // 与上一盘比（放在最前面几节里，折叠时也看得见）
        int totalLoss = 0;
        int lossHits = 0;
        for (int i = 1; i <= plies; i++) {
            int a = evalCurve[i - 1];
            int b = evalCurve[i];
            if (a == Trend.MISSING || b == Trend.MISSING) continue;
            int drop = (i % 2 == 1) ? (a - b) : (b - a);
            if (drop > 0) {
                totalLoss += drop;
                lossHits++;
            }
        }
        int avgLoss = lossHits == 0 ? 0 : totalLoss / lossHits;
        ReportHistory.Entry cur = new ReportHistory.Entry(plies, bookPlies,
                EngineAgreement.of(line).percent(), avgLoss,
                prefs.thinkMs(), tree.board.redToMove ? "w" : "b", tree.export());
        String historyText = prefs.reportHistory();
        String cmp = ReportHistory.compare(ReportHistory.last(historyText), cur);
        if (!cmp.isEmpty()) sb.append("\n").append(cmp);
        prefs.reportHistory(ReportHistory.push(historyText, cur, 20));

        // 双方最大失误（归属逻辑在 Blunders 里，谁走的记谁）
        List<Blunders.Hit> hits = Blunders.top(evalCurve, 40, 3);
        List<Blunders.Hit> redHits = Blunders.redOf(hits);
        List<Blunders.Hit> blackHits = Blunders.blackOf(hits);
        int[] idxRed = new int[]{redHits.size() > 0 ? redHits.get(0).ply : -1};
        int[] idxBlack = new int[]{blackHits.size() > 0 ? blackHits.get(0).ply : -1};
        List<EvalBreakdown> bd = breakdownByPly(reportPath);

        // 战术落差：按"走子方视角"把每手的搜索掉分和静态变化对齐，找出漏算的手
        int[] dropMover = new int[plies + 1];
        int[] staticMover = new int[plies + 1];
        java.util.Arrays.fill(dropMover, Trend.MISSING);
        java.util.Arrays.fill(staticMover, Trend.MISSING);
        for (int i = 1; i <= plies; i++) {
            boolean redMoved = i % 2 == 1;
            int a = evalCurve[i - 1];
            int b = evalCurve[i];
            if (a == Trend.MISSING || b == Trend.MISSING) continue;
            dropMover[i] = redMoved ? (a - b) : (b - a);
            if (i < bd.size()) {
                int delta = bd.get(i).total - bd.get(i - 1).total;
                staticMover[i] = redMoved ? delta : -delta;
            }
        }
        List<TacticGap.Hit> gaps = TacticGap.worst(dropMover, staticMover, 300, 2);
        // 分期：开局/中局/残局各多少处失误，红黑分开——合并统计看不出是谁崩的
        java.util.List<Integer> redPlies = new java.util.ArrayList<>();
        java.util.List<Integer> blackPlies = new java.util.ArrayList<>();
        if (redHits != null) for (Blunders.Hit h : redHits) redPlies.add(h.ply);
        if (blackHits != null) for (Blunders.Hit h : blackHits) blackPlies.add(h.ply);
        String redPhase = PhaseStats.line(PhaseStats.count(redPlies));
        String blackPhase = PhaseStats.line(PhaseStats.count(blackPlies));
        if (!redPhase.isEmpty() || !blackPhase.isEmpty()) {
            sb.append("\n\n分期失误：");
            if (!redPhase.isEmpty()) sb.append("红 ").append(redPhase);
            if (!redPhase.isEmpty() && !blackPhase.isEmpty()) sb.append(" ｜ ");
            if (!blackPhase.isEmpty()) sb.append("黑 ").append(blackPhase);
        }
        if (!gaps.isEmpty()) {
            sb.append("\n\n战术落差最大：");
            for (TacticGap.Hit h : gaps) {
                sb.append("\n  · 第 ").append(h.ply).append(" 手 ")
                        .append(h.ply < line.size() ? line.get(h.ply).san : "")
                        .append("（搜索掉 ").append(TacticGap.fmt(h.dropCp))
                        .append("，静态 ").append(TacticGap.sign(h.staticCp)).append("）");
            }
        }
        // 走的是不是引擎首选（分母只算父局面被分析过的手）
        EngineAgreement.Stat agree = EngineAgreement.of(line);
        sb.append("\n\n引擎首选吻合：").append(agree.text());

        // 库内推荐 vs 引擎实测：分歧最大的几手
        java.util.List<BookCompare.Gap> bookGaps = BookCompare.disagreements(line, 3);
        if (!bookGaps.isEmpty()) {
            sb.append("\n\n库内推荐 vs 引擎实测：");
            for (BookCompare.Gap g : bookGaps) {
                sb.append("\n  · ").append(g.toString());
            }
        }

        // 开局阶段：有没有按库内首选走（口径与界面开关一致）
        if (book != null && StatusLine.bookApplicable(tree.rootFen())) {
            java.util.List<BookReview.Deviation> dev = BookReview.deviations(reportPath, book);
            String scope = BookCompare.scopeNote(prefs.bookOnlyStrong(), prefs.bookSortByDelta());
            if (bookPlies == 0) {
                sb.append("\n\n开局：这几手不在库里（已脱谱），不做偏离评判");
            } else if (dev.isEmpty()) {
                sb.append("\n\n开局：全部按库内首选走").append(scope);
            } else {
                sb.append("\n\n开局偏离库内首选 ").append(dev.size()).append(" 手").append(scope).append("：");
                for (int i = 0; i < dev.size() && i < 3; i++) {
                    BookReview.Deviation d = dev.get(i);
                    sb.append("\n  · 第 ").append(d.ply).append(" 手 ")
                            .append(sanForPly(reportPath, d.ply, d.played))
                            .append("（库内首选 ").append(sanForPly(reportPath, d.ply, d.best)).append("，胜率差 ")
                            .append(String.format(java.util.Locale.US, "%.1f", d.rateGap)).append("%）");
                }
                if (dev.size() > 3) sb.append("\n  · 还有 ").append(dev.size() - 3).append(" 手");
            }
        }

        sb.append("\n\n红方最大失误：\n").append(hitsText(line, redHits, bd));
        // 红/黑分成两节：中间必须留空行，否则 ReportSections 会把它俩当成同一节，
        // "只看红方"就筛不掉黑方内容（第 248 轮踩过）
        sb.append("\n\n黑方最大失误：\n").append(hitsText(line, blackHits, bd));

        // 走势：把曲线折成人话（缺失评分跳过，不当 0 分）
        String trend = Trend.describe(evalCurve, 5, 80);
        if (!trend.isEmpty()) sb.append("\n\n").append(trend);

        if (plies > 0 && evalCurve[plies] != Trend.MISSING) {
            int last = evalCurve[plies];
            sb.append("\n当前评估：").append(Units.text(last));   // 第 838 轮：同尺
        }
        toast("复盘报告已生成");
        showReviewDialog(sb.toString(), idxRed[0], idxBlack[0]);
    }

    /** 把某一手的 UCI 转成中文着法（按第 ply 手之前的局面）；转不出来就退回 UCI。 */
    String sanForPly(List<String> path, int ply, String uci) {
        int m = Notation.uciToPacked(uci);
        if (m <= 0) return uci;
        Board probe = new Board();
        if (!probe.fromFen(tree.rootFen())) return uci;
        for (int i = 0; i < ply - 1 && i < path.size(); i++) {
            int prev = Notation.uciToPacked(path.get(i));
            if (prev <= 0 || !probe.legal(prev)) return uci;
            probe.make(prev);
        }
        return probe.legal(m) ? Notation.san(probe, m / 90, m % 90) : uci;
    }

    /**
     * 报告弹窗：除了小结文本，还给两个「跳到失误」按钮——看到问题能立刻回看局面。
     * 没有对应失误的按钮就不加，别做点了没反应的按钮。
     */
    /** 报告弹窗里的小链接行（普通 TextView + click，自绘按钮在自动化下点不动）。 */
    android.widget.TextView linkRow(String text, Runnable tap) {
        android.widget.TextView v = new android.widget.TextView(this);
        v.setText(text);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        v.setTextColor(Theme.tint());
        v.setGravity(Gravity.CENTER);
        int pad = (int) Theme.dp(this, 12f);
        v.setPadding(pad, 0, pad, 0);
        v.setOnClickListener(x -> {
            Engine.tr("report link tap: " + text);
            tap.run();
        });
        return v;
    }

    void showReviewDialog(String msg, int redPly, int blackPly) {
        showReviewDialog(msg, redPly, blackPly, false);
    }

    /**
     * @param expanded 已经点过「展开全部」：不再折叠
     */
    void showReviewDialog(String msg, int redPly, int blackPly, boolean expanded) {
        // 一屏放不下：首屏只给前 4 节，其余靠「展开全部」；复制始终是完整文本
        ReportSections rs = ReportSections.fromText(msg);
        boolean canCollapse = !expanded && rs.size() > 4;
        String shown = canCollapse
                ? rs.briefText("", 4) + "\n\n" + ReportSections.gapHint(rs.size(), 4)
                : msg;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(this, 12f);

        TextView body = new TextView(this);
        body.setText(shown);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        body.setTextColor(Theme.label());
        body.setPadding(pad, pad, pad, pad);
        body.setTextIsSelectable(true);
        ScrollView sc = new ScrollView(this);
        sc.addView(body, new LinearLayout.LayoutParams(-1, -2));
        box.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("复制报告", () -> copyReport(msg)), lpw(-2, 0f));
        row.addView(button("导出 .md", () -> exportReport(msg)), lpw(-2, 0f));
        row.addView(button("复制 FEN", () -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            String fen = tree.board.fen();
            cm.setPrimaryClip(ClipData.newPlainText("xiangqi-fen", fen));
            toast("已复制 FEN：" + fen);
        }), lpw(-2, 0f));
        // 只看本方：按小节标题里的"红/黑"筛选，报告长的时候能少看一半
        final android.widget.TextView fbody = body;
        final String ffull = msg;
        // 用普通 TextView 行做筛选入口：Kit.Button 是自绘控件，自动化与部分手势点不动（第 246 轮踩过）
        LinearLayout filterRow = new LinearLayout(this);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        filterRow.addView(linkRow("只看红方", () -> {
            hsh.ou.zz.ReportSections r1 = ReportSections.fromText(ffull).only("红");
            fbody.setText(r1.size() == 0 ? "报告里没有红方相关小节" : r1.fullText(""));
        }), lpw(-2, 0f));
        filterRow.addView(linkRow("只看黑方", () -> {
            hsh.ou.zz.ReportSections r2 = ReportSections.fromText(ffull).only("黑");
            fbody.setText(r2.size() == 0 ? "报告里没有黑方相关小节" : r2.fullText(""));
        }), lpw(-2, 0f));
        filterRow.addView(linkRow("显示全部", () -> fbody.setText(ffull)), lpw(-2, 0f));
        // 筛选条放在正文上方：既符合惯例，也避开"被 ScrollView 盖住收不到点击"的坑
        box.addView(filterRow, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 40f)));
        if (canCollapse) {
            // 原地展开/收起：不 dismissTop 重开弹窗（会闪一下、丢滚动位置）
            final String fullText = msg;
            final String briefText = shown;
            final boolean[] open = {false};
            final android.widget.TextView target = body;
            final hsh.ou.zz.ios.Kit.Button[] btn = new hsh.ou.zz.ios.Kit.Button[1];
            btn[0] = button("展开全部", () -> {
                open[0] = !open[0];
                target.setText(open[0] ? fullText : briefText);
                btn[0].setText(open[0] ? "收起" : "展开全部");
            });
            row.addView(btn[0], lpw(-2, 0f));
        }
        // 旧的「红方失误 第N步 / 黑方失误 第N步」两颗按钮已移除：
        // 下面那排「跳到第 N 手（掉 X）」功能相同且信息更多，留着重复占位反而挤掉其他按钮。
        row.addView(button("关闭", this::dismissTop), lpw(-2, 0f));
        box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 48f)));

        // 失误清单：把已算出的失误手数做成可点行，点了直接跳过去
        java.util.List<Integer> jumpPlies = new ArrayList<>();
        if (redPly >= 1) jumpPlies.add(redPly);
        if (blackPly >= 1 && !jumpPlies.contains(blackPly)) jumpPlies.add(blackPly);
        if (!jumpPlies.isEmpty()) {
            LinearLayout jumps = new LinearLayout(this);
            jumps.setOrientation(LinearLayout.HORIZONTAL);
            jumps.setGravity(Gravity.CENTER);
            int[] reportScores = Trend.scores(fullLine());
            for (final int ply : jumpPlies.subList(0, Math.min(3, jumpPlies.size()))) {
                // 按钮上带掉分：一眼看出"哪步最亏"，点一下就能跳过去看
                String drop = "";
                if (ply >= 1 && ply < reportScores.length && reportScores[ply - 1] != Trend.MISSING
                        && reportScores[ply] != Trend.MISSING) {
                    drop = ScoreDrop.text(reportScores[ply - 1], reportScores[ply]);
                }
                jumps.addView(button("跳到第 " + ply + " 手" + drop, () -> {
                    dismissTop();
                    jumpToPly(ply);
                }), lpw(-2, 0f));
            }
            box.addView(jumps, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 48f)));
        }

        showSheet("复盘报告", box);
    }

    /** 报告太长，弹窗里只能看个大概；给个入口把全文复制走，方便存到笔记里。 */
    void copyReport(String msg) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("xiangqi-review", msg));
        toast("复盘报告已复制（" + msg.split("\n").length + " 行）");
    }

    /** 维护「掉分最大的 3 个」小顶堆（数组实现，n=3）。 */
    /** 逐手重放，算出每一手的评估拆解（下标 = 手数，含 0 = 根局面）。 */
    List<EvalBreakdown> breakdownByPly(List<String> path) {
        List<EvalBreakdown> out = new ArrayList<>();
        Board probe = new Board();
        if (!probe.fromFen(tree.rootFen())) return out;
        out.add(EvalBreakdown.of(probe));
        for (String u : path) {
            int m = Notation.uciToPacked(u);
            if (m <= 0 || !probe.legal(m)) break;
            probe.make(m);
            out.add(EvalBreakdown.of(probe));
        }
        return out;
    }

    /**
     * 失误列表文字：`第 3 步 炮二平五  掉 1.10（静态 物质 +0.00 · 位置 +0.08）`。
     *
     * @param bd 逐手评估拆解（可空）
     */
    static String hitsText(List<GameTree.Node> line, List<Blunders.Hit> hits, List<EvalBreakdown> bd) {
        StringBuilder sb = new StringBuilder();
        if (hits == null || hits.isEmpty()) {
            return BlunderLine.empty();
        }
        int n = 0;
        for (Blunders.Hit h : hits) {
            if (n > 0) sb.append("\n");
            String san = h.ply < line.size() ? line.get(h.ply).san : "";
            // 着法名按 6 字宽补齐：掉分那一列才能上下对齐（中文 4/5 字混排时最明显）
            sb.append(BlunderLine.format(h.ply, san, h.dropCp));
            if (bd != null && h.ply - 1 >= 0 && h.ply < bd.size()) {
                String d = EvalBreakdown.delta(bd.get(h.ply - 1), bd.get(h.ply));
                if (!d.isEmpty()) sb.append("（静态 ").append(d).append("）");
            }
            n++;
        }
        return sb.toString();
    }
    void jumpToPly(int ply) {
        jumpToPly(fullLine(), ply);
    }

    void jumpToCurvePly(int ply) {
        jumpToPly(tree.currentLine(), ply);
    }

    private void jumpToPly(List<GameTree.Node> line, int ply) {
        if (ply < 0 || ply >= line.size()) return;
        if (tree.gotoNode(line.get(ply))) {
            view.playIntro(0, 0f);
            afterNavigate();
            toast("已跳到第 " + ply + " 步");
        }
    }

    void onInfo(Engine.Line l) {
        final long gen = posGen;
        ui.post(() -> {
            if (!visible || gen != posGen) return;   // 上一个局面的迟到输出，丢弃
            lastInfoAt = System.currentTimeMillis();
            // 首帧 info 到了：收起一次性引导。**必须在主线程做**——onInfo 本身跑在搜索线程，
            // 直接碰 View 会抛 CalledFromWrongThreadException（真机上就是在这里崩的）。
            if (prefs != null && !prefs.firstRunDone()) {
                prefs.firstRunDone(true);
                if (aPanel != null) aPanel.hideIntro();
                if (aSimple != null) aSimple.hideIntro();
            }
            noteEval(l);
            // 搜索进行中：标题上给出"计算中 Xs"，长考时不再只有 knps 在跳
            if (engine != null && engine.isThinking() && aPanel != null) {
                aPanel.tag(engineTag() + " · 计算中 " + PhaseText.elapsed(engine.elapsedMs()));   // 不再拼 stageHint，标题太长（第 609 轮）
            }
            lastLines = byPv.accept(l);
            Engine.Line top = lastLines.isEmpty() ? null : lastLines.get(0);
            if (top != null) {
                evalBar.setScore(tree.board.redToMove ? top.score : -top.score, top.mate, Math.abs(top.score));
                if (prefs.arrows() && !top.pv.isEmpty()) {
                    // 第 1250 轮：首选着法 + 对手应手各画一支（照 xiangqiai：推荐一色、对手应一色），
                    // 之前只画第一手，用户看不出"对方会怎么应"。
                    List<int[]> arrows = new ArrayList<>();
                    int p0 = Notation.uciToPacked(top.pv.get(0));
                    if (p0 > 0) arrows.add(new int[]{p0 / 90, p0 % 90, 0});
                    if (top.pv.size() > 1) {
                        int p1 = Notation.uciToPacked(top.pv.get(1));
                        if (p1 > 0) arrows.add(new int[]{p1 / 90, p1 % 90, 1});
                    }
                    view.setPvArrows(arrows);
                }
            }
            refreshAnalysisRows();
        });
    }

    /** 上一轮分析的节点数 + 对应局面，用来判断"这次是不是大半命中缓存"。 */
    long prevSearchNodes;
    String prevSearchFen;

    void onBest(String move) {
        // 分阶段耗时随 bestmove 一起更新到面板标题。
        // 注意：onBest 跑在 xq-search 线程，碰 View 必须 post——
        // 这里曾直接 tag(...) 触发 CalledFromWrongThreadException（第 278 轮）
        if (engine != null && aPanel != null) {
            final String pt = engine.phaseText();
            final long secondMs = engine.secondPhaseMs();
            if (!pt.isEmpty()) {
                // 只有"还在算"时才提示「候选稍后补」；算完就不要再挂这句，
                // 否则第二阶段没跑（或已结束）时会永远显示"稍后补"，与事实不符。
                final String hint = engine.isThinking() ? PhaseText.stageHint(secondMs) : "";
                final int phasePosition = posGen;
                ui.post(() -> {
                    if (visible && phasePosition == posGen) aPanel.tag(engineTag() + " · " + pt + hint);
                });
            }
        }
        final long gen = posGen;
        ui.post(() -> {
            if (!visible || gen != posGen) return;   // 换局面之前发出的 bestmove，别拿去走新局面
            // 同一局面连续分析：节点骤降说明大半命中缓存，提示一句免得用户以为引擎没算
            if (engine != null) {
                String fen = tree.board.fen();
                long nodes = engine.lastNodes();
                if (fen.equals(prevSearchFen) && RepeatHint.shouldHint(prevSearchNodes, nodes)) {
                    toast(RepeatHint.text());
                }
                if (!fen.equals(prevSearchFen)) {
                    prevSearchFen = fen;
                    prevSearchNodes = nodes;
                } else {
                    prevSearchNodes = nodes;
                }
            }
            byPv.clear();
            int packed = Notation.uciToPacked(move);
            if (packed <= 0 || !tree.board.legal(packed)) return;
            // 第 1252 轮（变招）：刚被收回的那一手不要重走，直接再算一次让引擎换一手。
            if (excludedOnce != null && excludedOnce.equals(move)) {
                excludedOnce = null;
                ui.post(() -> think());
                return;
            }
            excludedOnce = null;
            if (tab == TAB_EDIT) return;
            if (oneMove) {
                oneMove = false;
                play(packed);
                return;
            }
            if (engineOwnsTurn()) play(packed);
            else refreshVisibleBookPanel();
        });
    }

    /**
     * 走子之后的统一收尾：动画、最后一步高亮、音效、刷新界面与重开分析。
     *
     * <p>以前这三件事在"点棋盘 / 点开局库 / 自动走子"三处各写一份，写法还不一致
     * （点开局库那处漏了 `setLastMove`，所以从库里走棋时棋盘上看不到上一步箭头）。
     */
    void afterMove(int packed) {
        view.animateMove(packed / 90, packed % 90);
        view.setLastMove(packed / 90, packed % 90);
        playSound(packed);
        if (autoRed && autoBlack && tree.plies() >= 200) {
            autoRed = autoBlack = false;
            refreshAutoControls();
            toast("本局自对弈已走满 200 手");
        }
        afterNavigate();
    }

    /** 点开局库里的某一手：合法就直接走。 */
    void playBookMove(OpeningBook.Entry e) {
        if (engineOwnsTurn()) {
            toast(tree.board.redToMove ? "红方由引擎走棋" : "黑方由引擎走棋");
            return;
        }
        if (e == null || e.packed <= 0) {
            toast("这一手在库里有，但记法没解出来");
            return;
        }
        if (!tree.board.legal(e.packed)) {
            toast("「" + e.name + "」在当前局面不合法");
            return;
        }
        Haptics.impact(this);
        play(e.packed);
        // 记下"这手来自开局库"，并在节点上存库内分数（cp），导航/复盘都能看见
        if (tree.cur != null && !tree.cur.isRoot()) {
            tree.cur.flag |= GameTree.FLAG_BOOK;
            tree.cur.score = Math.round(e.score * 100f);
            refreshPanels();
        }
    }

    void play(int packed) {
        if (tree.play(packed)) afterMove(packed);
    }

    /** 最近一次收到引擎 info 的时间 / 是否已经提示过"没输出" / 提示还在不在屏幕上。 */
    long lastInfoAt;
    boolean stallWarned;
    boolean stallHintShown;

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        intakeShared(intent);
    }

    int openGameText(String text) {
        GameTree staged = new GameTree();
        int count = staged.importText(GameText.normalize(text));
        if (count > 0) {
            staged.last();
            showGame(staged);
        }
        return count;
    }

    void showGame(GameTree game) {
        tree = game;
        view.board(game.board);
        afterNavigate();
    }

    /** 接收别处分享进来的文本：优先当棋谱，其次找 FEN；认不出就提示。 */
    void intakeShared(android.content.Intent intent) {
        if (intent == null) return;
        if (!"android.intent.action.SEND".equals(intent.getAction())) return;
        String text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT);
        intent.removeExtra(android.content.Intent.EXTRA_TEXT);
        if (text == null || text.trim().isEmpty()) return;
        String record = SharedInbox.extractRecord(text);
        if (record != null) {
            int n = openGameText(record);
            if (n > 0) {
                toast("已载入分享的棋谱（" + n + " 步）");
                return;
            }
        }
        String fen = SharedInbox.extractFen(text);
        if (fen != null) {
            Board probe = new Board();
            if (probe.fromFen(fen)) {
                tree.newGame();
                System.arraycopy(probe.sq, 0, tree.board.sq, 0, 90);
                tree.board.redToMove = probe.redToMove;
                tree.syncRoot();
                afterNavigate();
                toast("已载入分享的局面");
                return;
            }
        }
        String name = SharedInbox.extractFileName(text);
        if (name != null) {
            java.io.File f = new java.io.File(Files.dir(this), name);
            if (!f.isFile()) {
                toast("棋谱目录里没有 " + name);
                return;
            }
            try {
                int n = openGameText(Files.readRecord(f));
                if (n > 0) {
                    toast("已载入 " + name + "（" + n + " 步）");
                    return;
                }
            } catch (Exception e) {
                toast("读取 " + name + " 失败");
                return;
            }
        }
        toast(SharedInbox.failureText());
    }

    /** 版本名（诊断信息用）。 */
    String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            Engine.tr("version: " + e);
            return "?";
        }
    }

    /** 装一个"最后一道钩子"：崩溃前把摘要写进偏好，诊断页就能看到（不用接 adb）。 */
    void installCrashRecorder() {
        final Thread.UncaughtExceptionHandler inner = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                // 必须同步写：apply() 是异步的，进程马上就会死，记录会丢（第 265 轮踩过）
                prefs.lastCrashSync(CrashNote.push(prefs.lastCrash(), CrashNote.summarize(e), 3));
            } catch (Throwable ignore) {
                // 记录本身失败也不能挡崩溃流程
            }
            if (inner != null) inner.uncaughtException(t, e);
        });
    }

    /** 诊断信息：ABI / 外部引擎闸门 / 当前引擎 / 分析参数，一键复制。 */
    void showDiagnostics() {
        String text = Diagnostics.report(
                android.os.Build.SUPPORTED_ABIS,
                engine == null || engine.isJavaMode(),
                engine == null ? null : engine.displayName(),
                prefs.thinkMs(), prefs.threads(), prefs.hash(), appVersion(),
                engine != null && engine.nativeEngine)
                + "\n引擎选择：" + (prefs.engineChoice() == 1 ? "内置 Java" : prefs.pikafishBuild().label())
                + (engine != null && !engine.isJavaMode() && engine.nativeIdentity() != null
                    ? "\nUCI 标识：" + engine.nativeIdentity() : "")
                + "\n" + CrashNote.line(prefs.lastCrash());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(this, 12f);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        body.setTextColor(Theme.label());
        body.setPadding(pad, pad, pad, pad);
        body.setTextIsSelectable(true);
        box.addView(body, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("复制", () -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("xiangqi-diag", text));
            toast("诊断信息已复制");
        }), lpw(-2, 0f));
        row.addView(button("关闭", this::dismissTop), lpw(-2, 0f));
        // 自测：验证"崩溃 → 记录 → 下次可见"整条链路（会真的崩一次，属故意行为）
        row.addView(button("模拟崩溃", () -> {
            // 会让应用立刻退出，先确认一次，避免误触
            java.util.List<hsh.ou.zz.ios.Alert.Action> acts = new ArrayList<>();
            acts.add(new hsh.ou.zz.ios.Alert.Action("崩溃一次", () -> ui.post(() -> {
                throw new IllegalStateException("自测崩溃：验证崩溃记录链路");
            })));
            acts.add(hsh.ou.zz.ios.Alert.cancel("取消", null));
            hsh.ou.zz.ios.Alert.alert(this, "模拟崩溃",
                    "这会立刻让应用退出（用于验证崩溃记录），确定吗？", acts);
        }), lpw(-2, 0f));
        box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 48f)));
        showSheet("诊断信息", box);
    }

    /** 把数值设置项恢复成规格表里的默认值（只动这几项，不碰开局库/皮肤等）。 */
    void resetSettings() {
        prefs.thinkMs(PrefsSpec.defaultOf("thinkMs"));
        prefs.maxDepth(PrefsSpec.defaultOf("maxDepth"));
        prefs.threads(PrefsSpec.defaultOf("threads"));
        prefs.hash(PrefsSpec.defaultOf("hash"));
        prefs.animMs(PrefsSpec.defaultOf("animMs"));
        if (engine != null) engine.configure(prefs.threads(), prefs.hash(), 3);
        dismissTop();
        toast("已恢复默认设置");
        think();
    }

    /** 批量清理复盘报告（只删 `.md`，棋谱一律不碰），删前确认一次。 */
    void purgeReports() {
        java.io.File dir = Files.dir(this);
        java.io.File[] all = dir.listFiles();
        java.util.List<java.io.File> reports = new ArrayList<>();
        if (all != null) {
            for (java.io.File f : all) {
                if (!f.isDirectory() && FilesMeta.isReport(f.getName())) reports.add(f);
            }
        }
        if (reports.isEmpty()) {
            toast("没有复盘报告可清理");
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) Theme.dp(this, 16f);
        box.setPadding(p, p, p, p);
        TextView tip = new TextView(this);
        tip.setText("将删除 " + reports.size() + " 个复盘报告（.md）。\n棋谱（.hsh/.pgn）不会被删。");
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        tip.setTextColor(Theme.label());
        box.addView(tip, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("删除 " + reports.size() + " 个", () -> {
            int n = 0;
            for (java.io.File f : reports) if (f.delete()) n++;
            dismissTop();
            toast("已清理 " + n + " 个报告");
            Files.open(this);
        }), lpw(-2, 0f));
        row.addView(button("取消", this::dismissTop), lpw(-2, 0f));
        box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));
        showSheet("清理复盘报告", box);
    }

    /** 按棋谱文件写入规则保存复盘报告。 */
    void exportReport(String body) {
        String name = ReportExport.mdName(System.currentTimeMillis());
        java.io.File dir = Files.dir(this);
        Files.runArchive(this, () -> "已导出 " + GameArchive.save(dir, name, ReportExport.markdown(body)).getName());
    }

    /** 长按棋盘：把当前局面（FEN + 着法 + 引擎分）交给系统分享面板，不联网。 */
    void sharePosition() {
        List<GameTree.Node> line = fullLine();
        List<String> sans = new ArrayList<>();
        for (int i = 1; i < line.size(); i++) sans.add(line.get(i).san == null ? "" : line.get(i).san);
        String eval = lastLines.isEmpty() ? "" : linesFirstText();
        String text = ShareText.build(tree.plies(), tree.board.redToMove,
                tree.board.fen(), sans, eval);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, "分享局面"));
        } catch (Exception e) {
            toast("没有可用的分享目标");
        }
    }

    /** 当前分析首选的"分数文字"，用于分享文本。 */
    String linesFirstText() {
        Engine.Line top = lastLines.get(0);
        String tier = QualityPreset.fullTag(prefs.quality());   // 完整档位（含时长/线数），对方才好复现
        if (top.mate) {
            return tier + " " + (top.score > 0 ? "+" : "-") + Math.abs(top.score) + "步杀（深 " + top.depth + "）";
        }
        int cp = tree.board.redToMove ? top.score : -top.score;
        return tier + " " + (cp >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", cp / 100f)
                + "（深 " + top.depth + "）";
    }

    /** 「完成」：把编辑后的盘面定为新根局面（重放起点随之更新），切回分析页。 */
    void finishEditing() {
        tree.syncRoot();
        if (tree.board.kingSq(true) < 0 || tree.board.kingSq(false) < 0) {
            toast("还缺将/帅，补全后再点「完成」");
            return;
        }
        showTab(TAB_ANALYSE);
        toast("局面已更新（重放起点同步）");
    }

    /** 复盘历史：最近几次的四个数字，可一键清空。 */
    void showReportHistory() {
        java.util.List<ReportHistory.Entry> list = ReportHistory.list(prefs.reportHistory());
        StringBuilder sb = new StringBuilder();
        if (list.isEmpty()) {
            sb.append("还没有复盘记录。开「连续分析」走几手，然后点「复盘报告」。");
        } else {
            for (String one : ReportHistory.summary(list, 10)) { sb.append(one).append('\n'); }
            if (list.size() > 10) sb.append("…共 ").append(list.size()).append(" 次");
        }
        TextView body = new TextView(this);
        body.setText(sb.toString().trim());
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        body.setTextColor(Theme.label());
        int pad = (int) Theme.dp(this, 16f);
        body.setPadding(pad, pad, pad, pad);
        body.setTextIsSelectable(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        ScrollView sc = new ScrollView(this);
        sc.addView(body, new LinearLayout.LayoutParams(-1, -2));
        box.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        // 有存档的记录可以一键回放（点序号行）
        for (int i = list.size() - 1, n = 1; i >= 0 && n <= 10; i--, n++) {
            final ReportHistory.Entry e = list.get(i);
            if (e.record == null || e.record.isEmpty()) continue;
            final int idx = n;
            TextView row = new TextView(this);
            row.setText("回放 " + idx + "（" + e.plies + " 手）");
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
            row.setTextColor(Theme.tint());
            row.setPadding(pad, pad / 2, pad, pad / 2);
            row.setOnClickListener(x -> {
                dismissTop();
                int k = openGameText(e.record);
                if (k == 0) {
                    toast("这份存档读不出有效着法");
                    return;
                }
                String stamp = new java.text.SimpleDateFormat("MMdd-HHmmss", java.util.Locale.US)
                        .format(new java.util.Date());
                java.io.File dir = Files.dir(this);
                Files.runArchive(this, () -> "已回放第 " + idx + " 次复盘（" + k + " 步），并存为 "
                        + GameArchive.save(dir, "回放-" + stamp + ".hsh", e.record).getName());
            });
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("清空历史", () -> {
            prefs.reportHistory("");
            dismissTop();
            toast("复盘历史已清空");
        }), lpw(-2, 0f));
        row.addView(button("关闭", this::dismissTop), lpw(-2, 0f));
        box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));
        showSheet("复盘历史", box);
    }

    /** 长按导航里的某一手：单手小结（库分 / 引擎分 / 静态拆解），不重新搜索。 */
    void showNodeReport(GameTree.Node node) {
        if (node == null || node.isRoot()) {
            toast("根节点没有可看的内容");
            return;
        }
        List<GameTree.Node> path = tree.path();
        int ply = path.indexOf(node) + 1;
        List<String> moves = tree.uciPath();
        List<EvalBreakdown> bd = breakdownByPly(moves);
        EvalBreakdown before = ply - 1 >= 0 && ply - 1 < bd.size() ? bd.get(ply - 1) : null;
        EvalBreakdown after = ply >= 0 && ply < bd.size() ? bd.get(ply) : null;
        // 父局面里引擎的首选（父节点上记着）；把 UCI 翻成中文着法再展示
        String parentBest = node.parent == null ? null : node.parent.engineBest;
        String parentBestSan = parentBest == null ? null : sanForPly(moves, ply, parentBest);
        String text = NodeReport.build(ply, node, parentBest, parentBestSan, before, after);
        TextView body = new TextView(this);
        body.setText(text);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        body.setTextColor(Theme.label());
        int pad = (int) Theme.dp(this, 16f);
        body.setPadding(pad, pad, pad, pad);
        body.setTextIsSelectable(true);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(body, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("走到这一步", () -> {
            dismissTop();
            if (tree.gotoNode(node)) {
                afterNavigate();
            } else {
                toast("这一步在当前主变上走不到");
            }
        }), lpw(-2, 0f));
        row.addView(button("从这里分析", () -> {
            dismissTop();
            if (tree.gotoNode(node)) {
                afterNavigate();
                think();
                toast("已从第 " + ply + " 手重新开始分析");
            } else {
                toast("这一步在当前主变上走不到");
            }
        }), lpw(-2, 0f));
        row.addView(button("关闭", this::dismissTop), lpw(-2, 0f));
        box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));

        showSheet("这一手", box);
    }

    /** 点状态栏 = 再来一次：先确认引擎没死（必要时重建内置引擎），再跑一次即时分析。 */
    void retryFromStatus() {
        if (stallHintShown && engine != null && engine.isJavaMode()) {
            engine.restartJavaUci();
            stallHintShown = false;
        }
        stallWarned = false;
        instanceRun();
    }

    /** 面板标题用的引擎名：跑皮卡鱼就写皮卡鱼，否则写内置引擎 + 档位。 */
    String engineTag() {
        if (engine == null) return "引擎";
        return engine.isJavaMode()
                ? "内置引擎 · " + QualityPreset.shortLabel(prefs.quality())
                : "皮卡鱼";
    }

    /** 刷新引擎胶囊文案：引擎名 + 档位（点击循环切档）。 */
    /**
     * 点引擎胶囊弹出菜单（第 507 轮）：三项档位 + 一项「内置 Java」。
     *
     * <p>照参考实现的做法——胶囊点开是**选择**而不是"循环"。循环切档没法一步到位，
     * 而且用户看不出总共有几档。
     */
    void showEngineMenu() {
        PikafishBuild[] versions = PikafishBuild.values();
        List<String> choices = new ArrayList<>();
        int current = versions.length;
        for (int i = 0; i < versions.length; i++) {
            PikafishBuild build = versions[i];
            if (prefs.engineChoice() == 0 && prefs.pikafishBuild() == build) current = i;
            choices.add(build.label() + (build == PikafishBuild.DEFAULT ? "（默认）" : ""));
        }
        choices.add("内置 Java");
        Settings.pick(this, "引擎版本", choices, current,
                index -> selectEngine(index == versions.length ? null : versions[index]));
    }

    private void selectEngine(PikafishBuild build) {
        boolean java = build == null;
        if (engine != null && engine.isReady() && engine.isJavaMode() == java
                && (java || engine.build == build)) return;
        prefs.engineChoice(java ? 1 : 0);
        if (build != null) prefs.pikafishBuild(build);
        stopSearch();
        if (engine != null) engine.quit();
        oneMove = false;
        byPv.clear();
        lastLines = new ArrayList<>();
        view.setPvArrows(new ArrayList<>());
        startEngine();
        refreshEngineRow();
        refreshEngineChip();
        refreshPanels();
    }

    /** 点胶囊循环切档（快速 → 标准 → 精细），与设置页那条「分析质量」等价。 */
    void cycleQuality() {
        int next = (prefs.quality() + 1) % 3;
        prefs.quality(next);
        XqSearch.ASPIRATION_HALF = QualityPreset.aspiration(next);
        if (engine != null) engine.configure(prefs.threads(), prefs.hash(), QualityPreset.lines(next));
        Haptics.selection(this);
        refreshEngineChip();
        refreshStatus();
        toast("档位：" + QualityPreset.shortLabel(next) + "（" + QualityPreset.label(next) + "）");
    }

    /** 导轨第 i 项对应的 TAB 常量（与 RAIL_TABS 保持同一顺序）。 */
    static int railTabIdAt(int i) {
        switch (i) {
            case 0: return TAB_ANALYSE;
            case 1: return TAB_BOOK;
            case 2: return TAB_NAV;
            case 3: return TAB_TREND;
            case 4: return TAB_EDIT;
            case 5: return TAB_CONNECT;
            default: return TAB_CHAOS;
        }
    }

    /** 导轨高亮：当前页青字 + 淡青底（照参考实现）。 */
    /** 第 1052 轮：导航行"活动项下划线"，跟随最近一次点击。 */
    private final java.util.List<View> navLines = new java.util.ArrayList<>();
    /** 第 1060 轮：左栏每项的选中竖条。 */
    private final java.util.List<View> railBars = new java.util.ArrayList<>();
    private View lastNavLine;

    /**
     * 当前局面下"库内胜率"表（uci -> 胜率%），给候选行的胜率列用。
     * 库外局面返回空表 → 面板显示「—」，与 Pro 一致（Pro 库外也是 0.0%/空）。
     */
    private GameTree.Node rateNode;
    private OpeningBook rateBook;
    private String rateRootFen;
    private Map<String, Float> cachedRates = java.util.Collections.emptyMap();

    Map<String, Float> bookRatesForCurrent() {
        if (!prefs.bookOn() || book == null) return java.util.Collections.emptyMap();
        String fen = tree.rootFen();
        if (rateBook == book && rateNode == tree.cur && fen.equals(rateRootFen)) return cachedRates;
        rateBook = book;
        rateNode = tree.cur;
        rateRootFen = fen;
        cachedRates = java.util.Collections.emptyMap();
        if (StatusLine.bookApplicable(fen)) {
            List<String> path = tree.uciPath();
            List<String> matched = new ArrayList<>();
            int node = book.descend(path, matched);
            if (matched.size() == path.size()) {
                Map<String, Float> rates = new HashMap<>();
                for (OpeningBook.Entry e : book.at(node)) rates.put(e.uci, e.rate);
                cachedRates = rates;
            }
        }
        return cachedRates;
    }

    void refreshRail() {
        for (int i = 0; i < railItems.size(); i++) {
            TextView t = railItems.get(i);
            boolean on = (railTabIdAt(i) == tab);
            t.setTextColor(on ? Theme.tint() : Theme.secondaryLabel());
            // 第 1052 轮：对齐 Pro 左栏选中态（截图取众数 #D4EEEE 底 + #04706F 字）
            t.setBackgroundColor(on ? hsh.ou.zz.ios.Theme.proRailSelected() : 0x00000000);
            // 第 1060 轮：左侧竖条
            if (i < railBars.size()) {
                railBars.get(i).setBackgroundColor(on ? Theme.tint() : 0x00000000);
            }
        }
    }

    /** 第 1133 轮：点胶囊展开/收起引擎行（Pro 的「皮卡鱼925 ^」就是这个交互）。 */
    private void toggleEngineRow() {
        if (enginePanelBox == null) return;
        boolean show = enginePanelBox.getVisibility() != View.VISIBLE;
        enginePanelBox.setVisibility(show ? View.VISIBLE : View.GONE);
        refreshEngineChip();
    }

    void refreshEngineChip() {
        if (engineChip == null) return;
        String name = engine == null ? "引擎" : (engine.isJavaMode() ? "内置" : "皮卡鱼");
        // Pro 的胶囊是「🛡 皮卡鱼925 ▾」；这里用「◈」当盾牌替代（部分机型缺 emoji 字形）
        boolean open = enginePanelBox != null && enginePanelBox.getVisibility() == View.VISIBLE;
        engineChip.setText("◈ " + name + QualityPreset.shortLabel(prefs.quality()) + (open ? " ▴" : " ▾"));
    }

    private boolean engineOwnsTurn() {
        return tree.board.redToMove ? autoRed : autoBlack;
    }

    private boolean shouldSearch() {
        return visible && tab != TAB_EDIT && (analysing || oneMove || engineOwnsTurn());
    }

    void resumeSearchIfNeeded() {
        if (shouldSearch() && engine != null && engine.isReady() && !engine.isThinking()) think();
    }

    private void updateSearch() {
        if (shouldSearch()) {
            resumeSearchIfNeeded();
        } else {
            stopSearch();
        }
    }

    private void stopSearch() {
        if (engine != null) engine.stop();
        posGen++;
    }

    void think() {
        if (!visible || tab == TAB_EDIT || engine == null) return;
        if (!engine.isReady()) {
            toast("引擎还没就绪，稍等一下再点");   // 以前是静默 return，用户以为点了没反应
            return;
        }
        // 缺将/帅的局面评分没有意义（编辑残局时常见），先提醒一句再算
        if (tree.board.kingSq(true) < 0 || tree.board.kingSq(false) < 0) {
            toast("局面缺将/帅，评分仅供参考");
        }
        // 对局已结束就别再算了：结果对用户没意义，还白耗电
        String overNow = GameState.over(tree.board, tree.repetitionCount());
        if (overNow != null && !overNow.trim().isEmpty()) {
            if (engine.isThinking()) engine.stop();
            toast("对局已结束（" + overNow.trim() + "），不再分析");
            return;
        }
        // 子太少就不算了：搜到最大深度、分值极端，对用户没意义
        if (PositionGuard.tooSimple(tree.board.sq)) {
            toast(PositionGuard.hint());
            return;
        }
        stopSearch();
        lastInfoAt = System.currentTimeMillis();
        stallWarned = false;
        byPv.clear();
        engine.setChaosContext(buildChaosContext());
        // 连续分析必须有时长上限：仅按步数会让自动对走卡在"引擎不返回"（第 541 轮实测）
        // 所以这里的口径固定为「时长+深度双限」，用户选的 0/2 只影响即时分析
        engine.analyzeMoves(tree.board.fen(), null, prefs.thinkMs(), prefs.maxDepth());
    }

    void toggleAnalyse() {
        setAnalysisEnabled(!analysing);
        Haptics.impact(this);
        updateSearch();
        toast(analysing ? "连续分析已开启" : "连续分析已关闭");
    }

    private void setAnalysisEnabled(boolean enabled) {
        analysing = enabled;
        if (analyseBtn != null) {
            analyseBtn.active(enabled);
            analyseBtn.setContentDescription("连续分析（" + (enabled ? "开" : "关") + "）");
        }
    }

    /**
     * 第 1252 轮（照 xiangqiai.com 的「变招」）：撤销引擎刚走的这一手，让它换一手重走。
     *
     * <p>该站原文：「AI 刚走的这一步你不想要，点它，AI 会收回这一步换一步走」。
     * 实现上：先退到父节点、把这一手标成"排除"，再让引擎重算一次——
     * 引擎选点时会把排除掉的首选跳过（走 ChaosPicker 的 exclude 通道）。
     */
    void retractLastAiMove() {
        if (tree.cur.isRoot() || tree.cur.parent == null) {
            toast("还没走棋，没有可变的招");
            return;
        }
        String uci = Notation.packedToUci(tree.cur.packed);
        if (!tree.back()) {
            toast("退不回去");
            return;
        }
        excludedOnce = uci;
        afterNavigate();
        setAnalysisEnabled(true);
        think();
        toast("已收回，换一手重算");
    }

    void instanceRun() {
        if (tab == TAB_EDIT) {
            toast("请先完成局面编辑");
            return;
        }
        Haptics.heavy(this);
        if (engine == null || !engine.isReady()) {
            toast("引擎还没就绪");
            return;
        }
        if (PositionGuard.tooSimple(tree.board.sq)) {
            toast(PositionGuard.hint());
            return;
        }
        oneMove = false;
        stopSearch();
        lastInfoAt = System.currentTimeMillis();
        stallWarned = false;
        stallHintShown = false;
        byPv.clear();
        engine.setChaosContext(buildChaosContext());
        if (engine.isJavaMode()) {
            // 纯 Java 引擎算不到 22 层，硬给深度只会白烧 CPU；改按用户设的单步时长搜
            engine.analyzeMoves(tree.board.fen(), prefs.thinkMs());
            toast("即时分析：内置引擎，" + (prefs.thinkMs() / 1000.0) + " 秒");
        } else {
            // 皮卡鱼算得动 20+ 层：按「时长优先、深度兜底」下指令，
            // 否则 5 秒档会一口气跑到 20 多层、二十几秒（第 2 轮真机实测）
            // 三种口径（参考 dialog_gameconfig 的 useStep / useTime 两个勾选合并成一个选择）
            int mode = prefs.limitMode();
            if (mode == 1) {
                engine.analyzeLimit(tree.board.fen(), 0, prefs.maxDepth());
                toast("即时分析：皮卡鱼，仅按步数（≤深 " + prefs.maxDepth() + "）");
            } else if (mode == 2) {
                engine.analyzeLimit(tree.board.fen(), prefs.thinkMs(), 0);
                toast("即时分析：皮卡鱼，仅按时长（" + (prefs.thinkMs() / 1000.0) + " 秒）");
            } else {
                engine.analyzeLimit(tree.board.fen(), prefs.thinkMs(), prefs.maxDepth());
                toast("即时分析：皮卡鱼，" + (prefs.thinkMs() / 1000.0) + " 秒（≤深 " + prefs.maxDepth() + "）");
            }
        }
    }

    /**
     * 点一下立刻让引擎替这一方走一步（参考实现就是这样：单击即走）。
     *
     * <p>以前这里是"切换自动"，点第一次只改开关不出子，用户会以为卡住。
     */
    void playOne(boolean red) {
        Haptics.impact(this);
        if (red != tree.board.redToMove) {
            toast("现在轮到" + (tree.board.redToMove ? "红方" : "黑方") + "走");
            return;
        }
        if (tab == TAB_EDIT) {
            toast("请先完成局面编辑");
            return;
        }
        setAnalysisEnabled(false);
        oneMove = true;
        think();
    }

    void toggleAuto(boolean red) {
        if (tab == TAB_EDIT) {
            toast("请先完成局面编辑");
            return;
        }
        Haptics.impact(this);
        if (red) autoRed = !autoRed;
        else autoBlack = !autoBlack;
        if (prefs.autoLoop() && !(autoRed && autoBlack)) prefs.autoLoop(false);
        refreshAutoControls();
        view.select(-1);
        boolean enabled = red ? autoRed : autoBlack;
        String side = red ? "红方" : "黑方";
        toast(enabled ? side + "由引擎走棋" : "已关闭" + side + "引擎控制");
        updateSearch();
    }

    void setSelfPlay(boolean enabled) {
        autoRed = autoBlack = enabled;
        refreshAutoControls();
        updateSearch();
    }

    private void refreshAutoControls() {
        if (redBtn != null) {
            redBtn.active(autoRed);
            redBtn.setContentDescription("红方引擎控制（" + (autoRed ? "开" : "关") + "）");
        }
        if (blackBtn != null) {
            blackBtn.active(autoBlack);
            blackBtn.setContentDescription("黑方引擎控制（" + (autoBlack ? "开" : "关") + "）");
        }
    }

    static final int[] STEP_TIMES = {100, 200, 300, 500, 1000, 2000, 3000, 5000, 10000};
    static final String[] STEP_LABELS = {"0.1s", "0.2s", "0.3s", "0.5s", "1s", "2s", "3s", "5s", "10s"};

    void cycleStepTime() {
        int cur = prefs.thinkMs();
        int next = 0;
        for (int i = 0; i < STEP_TIMES.length; i++) {
            if (STEP_TIMES[i] == cur) {
                next = (i + 1) % STEP_TIMES.length;
                break;
            }
        }
        prefs.thinkMs(STEP_TIMES[next]);
        Haptics.selection(this);
        toast("单步思考 " + STEP_LABELS[next]);
    }

    void newGame() {
        // 有内容就先问一句：误触「新局」会连变着和注释一起清掉，且不可撤销
        int plies = tree.plies();
        int variants = tree.root.children.size();
        Engine.tr("newGame plies=" + plies + " pathSize=" + tree.path().size()
                + " curIsRoot=" + tree.cur.isRoot() + " variants=" + variants
                + " confirm=" + NewGameGuard.shouldConfirm(plies, variants));
        if (NewGameGuard.shouldConfirm(plies, variants)) {
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int pad = (int) Theme.dp(this, 16f);
            box.setPadding(pad, pad, pad, pad);
            TextView tip = new TextView(this);
            tip.setText(NewGameGuard.text(plies, variants));
            tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
            tip.setTextColor(Theme.label());
            box.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            row.addView(button("清空并新开", () -> {
                dismissTop();
                doNewGame();
            }), lpw(-2, 0f));
            row.addView(button("取消", this::dismissTop), lpw(-2, 0f));
            box.addView(row, new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 52f)));
            showSheet("新开一局", box);
            return;
        }
        doNewGame();
    }

    /** 当前走了几手：数 cur 的祖先（root 记 0）。这是唯一的"手数"来源。 */
    void doNewGame() {
        Haptics.notify(this);
        tree.newGame();
        view.playIntro(prefs.introDir(), 900f);
        afterNavigate();
    }

    void inputFen() {
        EditText e = new EditText(this);
        e.setText(tree.board.fen());
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        e.setSelectAllOnFocus(true);   // 一进来就全选：直接输入即可替换，不用手动删
        Kit.Card card = new Kit.Card(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) Theme.dp(this, 14f);
        box.setPadding(p, p, p, p);
        box.addView(e, lp(-1, -2));
        box.addView(button("清空输入框", () -> e.setText("")), lp(-1, (int) Theme.dp(this, 44f)));
        box.addView(button("载入局面", () -> {
            String text = e.getText().toString().trim();
            if (text.isEmpty()) return;
            Board probe = new Board();
            if (!probe.fromFen(text)) {
                toast("FEN 无法解析");
                return;
            }
            tree.newGame();
            System.arraycopy(probe.sq, 0, tree.board.sq, 0, 90);
            tree.board.redToMove = probe.redToMove;
            tree.syncRoot();
            afterNavigate();
            dismissTop();
        }), lp(-1, (int) Theme.dp(this, 48f)));
        card.addView(box, flp(-1, -2));
        showSheet("输入 FEN", card);
    }

    /**
     * 顶栏「搜索」：输入步数直接跳过去（参考实现右上角那个放大镜）。
     *
     * <p>原来顶栏这个位置是"翻转"——和下方六键重复，等于白占一格（第 536 轮）。
     */
    void searchPly() {
        EditText e = new EditText(this);
        e.setHint("跳到第几手（0 表示开局）");
        e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        e.setSelectAllOnFocus(true);
        Kit.Card card = new Kit.Card(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) Theme.dp(this, 14f);
        box.setPadding(p, p, p, p);
        box.addView(e, lp(-1, -2));
        box.addView(button("跳到该步", () -> {
            String text = e.getText().toString().trim();
            if (text.isEmpty()) return;
            int ply;
            try {
                ply = Integer.parseInt(text);
            } catch (NumberFormatException ex) {
                toast("请输入数字");
                return;
            }
            if (ply < 0) ply = 0;
            jumpToPly(ply);
            toast("已跳到第 " + ply + " 步");
            dismissTop();
        }), lp(-1, (int) Theme.dp(this, 48f)));
        card.addView(box, flp(-1, -2));
        showSheet("搜索步数", card);
    }

    /**
     * 把"当前这一步"补进本地库（写 files/games/user.book，assets 不动）。
     *
     * <p>参考实现在库外局面会提示"未收录"，我们给一个真正能补的动作（第 556 轮）。
     */
    void addCurrentToUserBook() {
        java.util.List<String> path = tree.uciPath();
        if (path.isEmpty()) {
            toast("第 0 步没有着法可加");
            return;
        }
        String uci = path.get(path.size() - 1);
        java.util.List<String> parentPath = new java.util.ArrayList<>(path);
        parentPath.remove(parentPath.size() - 1);

        String parentSpec = pathSpec(parentPath);
        if (parentSpec == null) return;
        List<String> matchedParent = new ArrayList<>();
        int parent = book == null ? 0 : book.descend(parentPath, matchedParent);
        String name = tree.cur != null && tree.cur.san != null && !tree.cur.san.isEmpty()
                ? tree.cur.san : uci;
        int base = book == null ? 0 : book.size();
        int id = 100000 + base + (int) (System.currentTimeMillis() % 1000);
        java.io.File f = new java.io.File(Files.dir(this), "user.book");
        // 去重与上限：同一 (parent, uci) 只留一条；总条数封顶 200（第 557 轮）
        int userLines = 0;
        boolean dup = false;
        if (f.isFile()) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
                String ln;
                while ((ln = r.readLine()) != null) {
                    if (ln.trim().isEmpty()) continue;
                    userLines++;
                    String[] parts = ln.indexOf('|') >= 0 ? ln.split("\\|") : ln.split("\t");
                    if (parts.length >= 3 && parts[2].trim().equals(uci)) {
                        String spec = parts[1].trim();
                        if (spec.equals(parentSpec) || (matchedParent.size() == parentPath.size()
                                && spec.equals(String.valueOf(parent)))) dup = true;
                    }
                }
            } catch (Exception ignore) {
            }
        }
        if (dup) {
            toast("本地库里已有这一步");
            return;
        }
        if (userLines >= 200) {
            toast("本地库已满（200 条），先清一下 user.book");
            return;
        }
        try (java.io.FileOutputStream os = new java.io.FileOutputStream(f, true)) {
            // 必须用竖线：OpeningBook.parse 按 | 切分，写 tab 会被整行跳过（第 558 轮实测）
            String line = id + "|" + parentSpec + "|" + uci + "|" + name + "|50.0|0.00\n";
            os.write(line.getBytes("UTF-8"));
        } catch (Exception e) {
            toast("加入本地库失败: " + e);
            return;
        }
        // 立刻重载，面板上就能看到自己加的这一手
        reloadBook();
        refreshPanels();
        Haptics.notify(this);
        toast("已加入本地库：" + name);
    }

    /**
     * 把当前局面的前 3 条引擎候选写进 trained.book（库扩充，第 561 轮）。
     *
     * <p>与"加入当前这一步"不同：这里一次补三条，用来把只有单线的分支变成有选择的节点。
     */
    /** 把一条用户库行追加到文件（训练与手动补库共用，第 576 轮）。 */
    /** 把路径拼成 "p:uci,uci"；空路径表示根。 */
    private static String pathSpec(java.util.List<String> steps) {
        StringBuilder sb = new StringBuilder("p:");
        if (steps != null) {
            for (int i = 0; i < steps.size(); i++) {
                String u = steps.get(i);
                // 只接受 uci（如 c3c4）：中文着法进路径会让 descend 永远匹配不上（第 583 轮踩过）
                if (u == null || !u.matches("[a-i][0-9][a-i][0-9]")) return null;
                if (i > 0) sb.append(',');
                sb.append(u);
            }
        }
        return sb.toString();
    }

    /** 第 986 轮：按「父描述:着法」查重，供 addmove 这类直写入口使用。 */
    private static boolean bookHas(java.io.File f, String key) {
        if (f == null || !f.isFile()) return false;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                new java.io.FileInputStream(f), "UTF-8"))) {
            String ln;
            while ((ln = r.readLine()) != null) {
                String[] p = ln.split("\\|");
                if (p.length >= 3 && (p[1].trim() + ":" + p[2].trim()).equals(key)) return true;
            }
        } catch (Exception ignore) { }
        return false;
    }

    private static boolean appendBookLine(java.io.File f, int id, String parentSpec, String uci,
                                          String name, float rate, float score) {
        try (java.io.FileOutputStream os = new java.io.FileOutputStream(f, true)) {
            String line = id + "|" + parentSpec + "|" + uci + "|" + name
                    + "|" + String.format(java.util.Locale.US, "%.1f", rate)
                    + "|" + String.format(java.util.Locale.US, "%.2f", score) + "\n";
            os.write(line.getBytes("UTF-8"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 按 uci 前缀走一遍棋盘，用来给"补进来的那一手"算中文名。 */
    private String nameAt(java.util.List<String> uciPrefix, String uci) {
        Board b = new Board();
        for (String u : uciPrefix) {
            int pk = Notation.uciToPacked(u);
            // 第 867 轮：前缀里只要有一手在当前局面不合法，后面的重放就全错，
            // 算出来的"中文名"会变成 "?"（库里的空壳就是这么来的）——直接判为算不出。
            if (pk <= 0 || !b.legal(pk)) {
                android.util.Log.w("XQdiag", "nameAt 前缀非法：uci=" + u + " fen=" + b.fen());
                return null;
            }
            b.make(pk);
        }
        int packed = Notation.uciToPacked(uci);
        if (packed <= 0 || !b.legal(packed)) return null;
        String san = Notation.san(b, packed / 90, packed % 90);
        return ("?".equals(san) || san == null || san.isEmpty()) ? null : san;
    }

    /**
     * 把当前局面的前 N 条引擎候选写进 trained.book。
     *
     * <p>关键：若标准库里连"当前这一手"都没有，descend 会少一手，候选就会挂到上一层去
     * （真机上表现为永远显示"脱谱"）。所以先补缺的手，再补它的候选（第 576 轮）。
     */
    void addTop3ToBook() {
        if (lastLines == null || lastLines.isEmpty()) {
            toast("先点「即时分析」，出候选后再补库");
            return;
        }
        java.io.File f = new java.io.File(Files.dir(this), "trained.book");
        java.util.List<String> path = tree.uciPath();
        int base = book == null ? 0 : book.size();
        int added = 0;

        // 1) 先把路径补齐：缺哪一手补哪一手
        java.util.List<String> matched = new java.util.ArrayList<>();
        int node = book == null ? 0 : book.descend(path, matched);
        int guard = 0;
        while (book != null && matched.size() < path.size() && guard++ < 20) {
            String miss = path.get(matched.size());
            // 第 867 轮真凶：descend 的 matched 装的是**中文名**，以前却拿它当 uci 去重放，
            // uciToPacked 全返回 -1，棋盘一直停在开局，"中文名"就算成 "?"（空壳由此而来）。
            // 这里改成用 uci 的 path 前缀（第 583 轮已经指对过一处，这里是第二处）。
            java.util.List<String> prefix = new java.util.ArrayList<>(path.subList(0, matched.size()));
            String name = nameAt(prefix, miss);
            if (name == null) {
                toast("这一路的中文名算不出来，跳过补库（库里有不合法的父路径）");
                return;
            }
            String spec = pathSpec(prefix);
            if (spec == null) {
                toast("路径不是 uci，拒绝写入");
                return;
            }
            // 第 1001 轮第二轮修：补"缺的那一手"也要查重 —— 深叶常共享前缀，
            // 上一个节点已经把祖先补过，这里再写就是重复行（实测每批 35~48 条的主要来源）。
            boolean dup = bookHas(f, spec + ":" + miss);
            if (!dup && !appendBookLine(f, 300000 + base + added, spec, miss, name, 50.0f, 0.0f)) {
                toast("补库失败：写文件出错");
                return;
            }
            added++;
            reloadBook();
            matched = new java.util.ArrayList<>();
            node = book == null ? 0 : book.descend(path, matched);
        }
        if (book != null && matched.size() < path.size()) {
            toast("补路径失败（还差 " + (path.size() - matched.size()) + " 手）");
            return;
        }

        // 2) 再补这一手的候选
        java.util.Set<String> have = new java.util.HashSet<>();
        if (f.isFile()) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
                String ln;
                while ((ln = r.readLine()) != null) {
                    String[] p = ln.split("\\|");
                    // 路径键格式下 p[1] 是 "p:uci,..."，与节点 id 不可比，
                    // 所以直接按 "父描述 + 着法" 去重（第 588 轮修）
                    if (p.length >= 3) have.add(p[1].trim() + ":" + p[2].trim());
                }
            } catch (Exception ignore) { }
        }
        Board root = new Board();
        root.fromFen(tree.board.fen());
        int want = trainPv > 3 ? trainPv : 3;
        // 第 1184 轮：定位"补薄不降"——训练时刻到底有几条 PV、最后写进几行
        android.util.Log.i("XQdiag", "fill path=" + pathSpec(path)
                + " lines=" + lastLines.size() + " want=" + want + " trainPv=" + trainPv
                + " java=" + (engine == null ? "null" : String.valueOf(engine.isJavaMode()))
                + " thinking=" + (engine != null && engine.isThinking()));
        for (int i = 0; i < Math.min(want, lastLines.size()); i++) {
            Engine.Line l = lastLines.get(i);
            if (l.pv.isEmpty()) continue;
            String uci = l.pv.get(0);
            String specKey = pathSpec(path) + ":" + uci;
            // 第 1001 轮：have 只在函数开头扫一次文件，批次中后续节点共享同一父路径时它会过期，
            // 于是同一 (父, 着法) 被重复写盘（实测每批 35~48 行）。写前再查一次磁盘即可根治。
            if (have.contains(specKey) || bookHas(f, specKey)) continue;
            int packed = Notation.uciToPacked(uci);
            String name = packed > 0 ? Notation.san(root, packed / 90, packed % 90) : uci;
            // 第 867 轮：深局面下 san 会返回 "?"（根盘上该起点没有子），以前会照样写进库，
            // 攒出一堆 name="?" / 分数 0 的空壳（实测每轮 18~23 条）。
            // 这里直接跳过，并把现场打出来，便于定位"引擎给的是不是这个局面的着法"。
            if (name == null || name.isEmpty() || "?".equals(name)) {
                android.util.Log.w("XQdiag", "补库跳过 san=? uci=" + uci
                        + " legal=" + (packed > 0 && root.legal(packed))
                        + " fen=" + root.fen());
                continue;
            }
            if (packed <= 0 || !root.legal(packed)) {
                android.util.Log.w("XQdiag", "补库跳过 非法着法 uci=" + uci + " fen=" + root.fen());
                continue;
            }
            float rate = (float) Math.max(5, Math.min(95, 50 + l.score * 0.4));
            // 皮卡鱼刻度 ≈500 cp/分：写库时归一到"分"，与手工条目同尺（第 678 轮）
            float bookScore = l.score / 100f;   // 训练库统一存 cp÷100，显示端再 ÷5 换成"分"（第 680 轮）
            if (!appendBookLine(f, 200000 + base + added, pathSpec(path), uci, name, rate, bookScore)) {
                toast("补库失败：写文件出错");
                return;
            }
            added++;
        }

        android.util.Log.i("XQdiag", "fill done path=" + pathSpec(path) + " added=" + added);
        if (added == 0) {
            toast("这 3 条都已经在库里");
            return;
        }
        reloadBook();
        refreshPanels();
        refreshStatus();
        Haptics.notify(this);
        toast("已补 " + added + " 条到 trained.book（候选共 " + lastLines.size() + " 条）");
    }

    /** 开局库健康度（设置页展示，第 607 轮）。 */
    /** 薄节点明细：列出候选 <4 的节点（最多 20 条），并给出补库提示（第 656 轮）。 */
    void showThinNodes() {
        if (book == null) { toast("未载入开局库"); return; }
        java.util.List<String> list = book.thinList(4, 20);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        TextView head = new TextView(this);
        head.setText(list.isEmpty() ? ("没有薄节点（每处都 ≥4 变）· " + bookHealthText())
                : ("候选 <4 的节点共 " + book.thinCount(4) + " 处，按离根远近列前 " + list.size() + " 处："));
        head.setTextSize(14);
        box.addView(head);
        for (String line : list) {
            TextView t = new TextView(this);
            t.setText("· " + line);
            t.setTextSize(13);
            t.setPadding(0, pad / 3, 0, 0);
            box.addView(t);
        }
        TextView tail = new TextView(this);
        tail.setText("补法：走到该局面 → 设置 →「把当前 3 条候选补进库」，或用 tools\\book-line.ps1 批量补一路。");
        tail.setTextSize(12);
        tail.setPadding(0, pad, 0, 0);
        box.addView(tail);
        ScrollView sc = new ScrollView(this);
        sc.addView(box);
        showSheet("开局库体检 · 薄节点", sc);
    }

    /** 设置行用的短版本：太长会把左侧标签挤没（第 656 轮真机踩到）。 */
    String bookHealthShort() {
        if (book == null) return "未载入";
        return "薄 " + book.thinCount(4) + " 处 · 深 " + book.walkDepth("h2e2", 20, 4)
                + "/" + book.walkDepth("c3c4", 20, 4) + "/" + book.walkDepth("c0e2", 20, 4);
    }

    String bookHealthText() {
        if (book == null) return "未载入";
        return book.size() + " 着 · 薄 " + book.thinCount(4) + " · 断 " + book.leafCount()
                + " · 深 " + book.walkDepth("h2e2", 20, 4) + "/" + book.walkDepth("c3c4", 20, 4)
                + "/" + book.walkDepth("c0e2", 20, 4);
    }

    void copyFen() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("fen", tree.board.fen()));
            toast("FEN 已复制");
        }
    }

    void deleteNode() {
        if (tree.deleteCurrent()) {
            afterNavigate();
            toast("已删除该节点及其变着");
        }
    }

    void editComment() {
        if (tree.cur.isRoot()) {
            toast("请先走到一个着法节点");
            return;
        }
        EditText e = new EditText(this);
        e.setText(tree.cur.comment);
        e.setHint("在这里输入注释");
        Kit.Card card = new Kit.Card(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) Theme.dp(this, 14f);
        box.setPadding(p, p, p, p);
        box.addView(e, lp(-1, -2));
        box.addView(button("保存注释", () -> {
            tree.cur.comment = e.getText().toString().trim();
            afterNavigate();
            dismissTop();
        }), lp(-1, (int) Theme.dp(this, 48f)));
        card.addView(box, flp(-1, -2));
        showSheet("节点注释", card);
    }

    /** 保存棋谱：直接放剪贴板（不申请存储权限，也不依赖文件选择器）。 */
    void saveGame() {
        String text = tree.export();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("xiangqi-game", text));
        int lines = 0;
        for (String s : text.split("\n")) if (!s.trim().isEmpty() && !s.startsWith("#")) lines++;
        toast("棋谱已复制到剪贴板（" + lines + " 步，含变着与注释）");
    }

    /** 载入棋谱：从剪贴板读回，非法/脏行跳过，不让整份棋谱作废。 */
    void loadGame() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (!cm.hasPrimaryClip() || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
            toast("剪贴板里没有棋谱文本");
            return;
        }
        CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        String text = cs == null ? "" : cs.toString();
        if (!text.contains("|")) {
            toast("剪贴板内容不像棋谱（缺少 | 分隔）");
            return;
        }
        int n = openGameText(text);
        if (n == 0) {
            toast("没读到有效着法");
            return;
        }
        toast("已载入棋谱：" + n + " 步");
    }

    void openFiles() {
        Files.open(this);
    }

    /** 重命名棋谱：名字走 FileName.sanitize（去路径符号、补 .hsh、限长）。 */
    void renameGame(java.io.File f) {
        EditText e = new EditText(this);
        e.setText(FileName.pretty(f.getName()));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_SUBHEAD);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = (int) Theme.dp(this, 14f);
        box.setPadding(p, p, p, p);
        box.addView(e, new LinearLayout.LayoutParams(-1, -2));
        box.addView(button("保存", () -> {
            String name = FileName.sanitize(e.getText().toString());
            if (name == null) {
                toast("名字不能为空");
                return;
            }
            java.io.File target = new java.io.File(Files.dir(this), name);
            if (target.exists()) {
                toast("已有同名棋谱：" + name);
                return;
            }
            if (f.renameTo(target)) {
                dismissTop();
                toast("已重命名为 " + name);
                Files.open(this);
            } else {
                toast("重命名失败");
            }
        }), new LinearLayout.LayoutParams(-1, (int) Theme.dp(this, 48f)));
        showSheet("重命名棋谱", box);
    }

    void openSettings() {
        Settings.open(this);
    }

    // ---------- 面板与弹层 ----------

    void ensurePanels() {
        if (aPanel != null) return;
        aPanel = new Panels.Analyse(this);
        aPanel.setOnPick(this::showPv);
        // 长按候选行：把这一条主变按中文记谱复制走（比"点开弹层再复制"快一步）

        aPanel.setOnToggle(this::toggleAnalyse);   // 第 1254 轮：面板里的「开始分析」
        aPanel.setOnReport(this::reviewReport);   // 面板底部直达复盘报告
        aPanel.setOnCopyFen(() -> {                       // 点面板标题：复制当前局面 FEN
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            String fen = tree.board.fen();
            cm.setPrimaryClip(ClipData.newPlainText("xiangqi-fen", fen));
            toast("已复制 FEN：" + fen);
        });
        aPanel.setOnCopyPv(line -> {
            StringBuilder pv = new StringBuilder();
            Board probe = new Board();
            if (!probe.fromFen(tree.board.fen())) return;
            for (String u : line.pv) {
                int packed = Notation.uciToPacked(u);
                if (packed <= 0 || !probe.legal(packed)) break;
                pv.append(Notation.san(probe, packed / 90, packed % 90)).append(' ');
                probe.make(packed);
            }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("xiangqi-pv", pv.toString().trim()));
            toast("已复制主变：" + pv.toString().trim());
        });

        aPanel.setOnHeadLong(this::showEvalBreakdown);
        aPanel.setOnCurvePick(this::jumpToCurvePly);
        bPanel = new Panels.Book(this);
        bPanel.onOrder(this::setBookOrder);
        bPanel.onPick(this::playBookMove);
        bPanel.onJumpToPly(ply -> {                      // 「跳到离谱处」：走到第 ply 手
            java.util.List<GameTree.Node> path = tree.path();
            if (ply < 1 || ply > path.size()) return;
            tree.gotoNode(path.get(ply - 1));
            afterNavigate();
        });
        nPanel = new Panels.Nav(this);
        nPanel.setOnJump(this::afterNavigate);
        intakeShared(getIntent());
        if (!prefs.firstRunDone()) {
            aPanel.showIntro("内置引擎 · 无需联网：点顶部「连续分析」，或直接走棋，下面就会出现评分与候选着法");
            // 一次性引导：12 秒后自动收起并记标志。否则用户若一直不分析，它每次启动都会出现
            ui.postDelayed(() -> {
                if (prefs.firstRunDone()) return;
                prefs.firstRunDone(true);
                aPanel.hideIntro();
                if (aSimple != null) aSimple.hideIntro();
            }, 12_000L);
        }
        nPanel.onCommentChanged(this::saveComment);
        nPanel.setOnInspect(this::showNodeReport);
        ePanel = new Panels.Edit(this);
        ePanel.setOnDone(this::finishEditing);
        // 「清空棋盘」与「红方/黑方」原来没接监听——点了没反应（第 441 轮修）
        ePanel.setOnClear(() -> {
            java.util.Arrays.fill(tree.board.sq, 0);
            tree.syncRoot();
            posGen++;
            view.invalidate();
            toast("已清空：摆好将帅再点「完成」");
        });
        ePanel.setOnSide(() -> {
            tree.board.redToMove = !tree.board.redToMove;
            tree.syncRoot();
            posGen++;
            ePanel.side(tree.board.redToMove);
            toast(tree.board.redToMove ? "轮到红方走" : "轮到黑方走");
        });
        ePanel.palette.skin(skin);
        ePanel.palette.pick(code -> {
            editPiece = code;
            toast(code == 0 ? "已选橡皮，点棋盘清空该点" : "已选子，点棋盘放置");
        });
        cPanel = new Panels.Connect(this, this);
        cPanelChaos = new Panels.Chaos(this, new Panels.Chaos.Act() {
            @Override public void apply(ChaosConfig config) {
                chaosConfig = config;
                saveChaosPrefs(config);
                if (engine != null) engine.setChaos(config);
                refreshPanels();
            }

            @Override public void refresh() {
                refreshPanels();
            }
        });
        // 每个面板固定包一层自己的 ScrollView：同一个 View 不能两次挂到不同父容器
        panelViews.put(TAB_ANALYSE, scrollable(aPanel.view));
        panelViews.put(TAB_BOOK, scrollable(bPanel.view));
        panelViews.put(TAB_NAV, scrollable(nPanel.view));
        panelViews.put(TAB_EDIT, scrollable(ePanel.view));
        panelViews.put(TAB_CONNECT, scrollable(cPanel.view));
        panelViews.put(TAB_CHAOS, scrollable(cPanelChaos.view));

        // 优劣图（第 512 轮）：把原来藏在分析面板底部的那条曲线单独成一页
        LinearLayout trend = new LinearLayout(this);
        trend.setOrientation(LinearLayout.VERTICAL);
        trendTip = new TextView(this);
        trendTip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        trendTip.setTextColor(Theme.secondaryLabel());
        trendTip.setPadding((int) Theme.dp(this, 14f), (int) Theme.dp(this, 10f),
                (int) Theme.dp(this, 14f), (int) Theme.dp(this, 6f));
        trendTip.setText("走几步后这里会出现整盘评分曲线；点曲线可跳到对应步");
        trend.addView(trendTip, new LinearLayout.LayoutParams(-1, -2));
        trendCurve = new Bars.Curve(this);
        trendCurve.setOnPick(this::jumpToCurvePly);
        trend.addView(trendCurve, new LinearLayout.LayoutParams(-1, 0, 1f));
        trendPanel = trend;
        panelViews.put(TAB_TREND, trend);
        aSimple = new Panels.Analyse(this);
        aSimple.setOnPick(this::showPv);
        aSimple.setOnHeadLong(this::showEvalBreakdown);
        aSimple.setOnCurvePick(this::jumpToCurvePly);
        aSimple.setOnToggle(this::toggleAnalyse);
        bSimple = new Panels.Book(this);
        bSimple.onOrder(this::setBookOrder);
        bSimple.onPick(this::playBookMove);
        nSimple = new Panels.Nav(this);
        nSimple.setOnJump(this::afterNavigate);
        nSimple.onCommentChanged(this::saveComment);
        nSimple.setOnInspect(this::showNodeReport);
        LinearLayout three = new LinearLayout(this);
        three.setOrientation(LinearLayout.HORIZONTAL);
        three.addView(aSimple.view, lpwFill(1f));
        three.addView(bSimple.view, lpwFill(1.15f));
        three.addView(nSimple.view, lpwFill(1f));
        simplePane = three;
    }

    void showTab(int which) {
        boolean editorTransition = (tab == TAB_EDIT) != (which == TAB_EDIT);
        tab = which;
        // 停在根节点时切换标签：根局面可能刚被编辑过，重放起点随之刷新
        if (tree.cur == tree.root) tree.syncRoot();
        ensurePanels();
        view.editMode(which == TAB_EDIT);
        if (editorTransition) updateSearch();
        panelHost.removeAllViews();
        View v = prefs.simpleMode() && which <= TAB_NAV ? simplePane : panelViews.get(which);
        if (v == null) return;
        if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        panelHost.addView(v, flp(-1, -1));
        if (!v.isAttachedToWindow()) {
            // onCreate 期间还没挂到窗口，动画不会跑，直接给终态，否则面板永远是透明的（第 503 轮）
            v.setAlpha(1f);
            v.setTranslationY(0f);
        } else {
        v.setAlpha(0f);
        v.setTranslationY(Theme.dp(this, 12f));
        v.animate().alpha(1f).translationY(0f).setDuration(260)
                .setInterpolator(hsh.ou.zz.ios.Spring.gentle()).start();
        }
        refreshPanels();
        // 开局库被关掉时切到该页给一句说明，否则用户以为"开关坏了"（第 465 轮）
        if (which == TAB_BOOK && !prefs.bookOn()) {
            toast("开局库已关闭：可在「设置 → 使用开局库」里打开");
        }
    }

    Sheet current;

    void showSheet(String title, View content) {
        current = new Sheet(this, content);
        current.title(title);
        current.show();
    }

    void showSheetView(Sheet s) {
        current = s;
        current.show();
    }

    void dismissTop() {
        if (current != null) current.dismiss();
    }

    Kit.Button button(String text, Runnable r) {
        Kit.Button b = new Kit.Button(this, text, Kit.Button.FILLED);
        b.onClick(r);
        return b;
    }


    // ---------- 连线 ----------

    @Override public void overlay() {
        if (android.provider.Settings.canDrawOverlays(this)) {
            toast("悬浮窗权限已有");
            return;
        }
        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + getPackageName())));
    }

    @Override public void accessibility() {
        startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
        toast("在列表里找到「象棋分析 · 自动走子」并开启");
    }

    @Override public void calibrate() {
        // 第 701 轮修：连线已开时，校准复用服务里那条截屏会话的最新帧，
        // 不再申请第二路投屏（否则系统会收回第一路，悬浮条变"截屏已被系统收回"）。
        hsh.ou.zz.connect.ConnectService cs = hsh.ou.zz.connect.ConnectService.instance;
        if (cs != null && cs.hasCapture()) {
            cs.onCalibrate();
            toast("正在抓取当前画面…");
            return;
        }
        requestProjection(REQ_PROJ_CALIB);
    }

    @Override public void start() {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            toast("先授予悬浮窗权限");
            return;
        }
        requestProjection(REQ_PROJ_START);
    }

    @Override public void stop() {
        stopService(new Intent(this, hsh.ou.zz.connect.ConnectService.class));
        toast("连线已停止");
    }

    @Override public void apply() {
        hsh.ou.zz.connect.ConnectService cs = hsh.ou.zz.connect.ConnectService.instance;
        if (cs == null) {
            toast("连线还没启动，没有可载入的局面");
            return;
        }
        Board probe = new Board();
        System.arraycopy(cs.seen, 0, probe.sq, 0, 90);
        if (probe.kingSq(true) < 0 || probe.kingSq(false) < 0) {
            toast("识别结果里缺将帅，先校准再试");
            return;
        }
        // 棋子太少多半是没认全（校准/皮肤不对），别把残局棋盘直接盖掉用户正在看的局面
        int seenCount = count(cs.seen);
        if (seenCount < 8) {
            toast("只认出 " + seenCount + " 子，先校准或换识别皮肤再载入");
            return;
        }
        tree.newGame();
        System.arraycopy(cs.seen, 0, tree.board.sq, 0, 90);
        tree.board.redToMove = true;
        view.setLastMove(-1, -1);
        afterNavigate();
        toast("已载入识别局面：" + seenCount + " 子 · " + tree.board.fen());
    }

    /** 自测：让无障碍服务在屏幕上做一次真实手势，用它点一下自己的「下一步」。
     *  状态行的步数变了就说明手势真的落到了屏幕，而不只是 API 没报错。 */
    /** 「下一步」图标的屏幕位置，自测手势就打这里。 */
    static final float NEXT_X = 539f, NEXT_Y = 1870f;

    @Override public void testMove() {
        if (!hsh.ou.zz.connect.AutoMoveService.isOn()) {
            toast("自测失败：无障碍未开启，手势无法下发");
            return;
        }
        if (tree.path().size() < 2) {
            int a = Notation.uciToPacked("h2e2");
            int b = Notation.uciToPacked("h9g7");
            if (!tree.play(a) || !tree.play(b)) {
                toast("自测失败：备不出参考着法");
                return;
            }
            afterNavigate();
        }
        tree.last();
        tree.back();                       // 留一步可走，否则点「下一步」本来就是空操作
        final int before = tree.path().size();
        boolean sent = hsh.ou.zz.connect.AutoMoveService.tap(NEXT_X, NEXT_Y);
        ui.postDelayed(() -> {
            int after = tree.path().size();
            toast((after != before ? "自测通过：手势已落到屏幕（步数 " : "自测未通过：")
                    + before + " -> " + after
                    + (after != before ? "）" : "，dispatchGesture=" + sent
                            + "，坐标(" + (int) NEXT_X + "," + (int) NEXT_Y + ")"));
            refreshConnect();
        }, 900);
    }

    static int count(int[] sq) {
        int n = 0;
        for (int v : sq) if (v != 0) n++;
        return n;
    }

    private void requestProjection(int code) {
        android.media.projection.MediaProjectionManager mpm =
                (android.media.projection.MediaProjectionManager)
                        getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            toast("系统不支持截屏");
            return;
        }
        startActivityForResult(mpm.createScreenCaptureIntent(), code);
    }

    void importPgn() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/*");
        startActivityForResult(i, REQ_PGN);
    }

    /**
     * 从本机 games/ 目录取最新的 .pgn 直接导入（不经过系统文件选择器）。
     *
     * <p>SAF 路径无法无人值守验证，这里给一条同样走解析与落库、但不需要授权的入口，
     * 让「导入」这段逻辑能被 E2E 覆盖（第 548 轮）。
     */
    void importPgnFromGames() {
        java.io.File dir = Files.dir(this);
        java.io.File[] list = dir.listFiles((d, n) -> n.toLowerCase(java.util.Locale.US).endsWith(".pgn"));
        if (list == null || list.length == 0) {
            toast("games/ 里还没有 .pgn，先导出一次");
            return;
        }
        java.io.File newest = list[0];
        for (java.io.File f : list) if (f.lastModified() > newest.lastModified()) newest = f;
        Files.loadPgn(this, newest);
    }

    /** 从相册/文件选一张棋盘截图，进校准页识别后载入棋盘。 */
    void importImage() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_IMAGE);
    }

    /**
     * 直接存一份 PNG 到 games/（不经过系统选择器），返回文件；失败返回 null。
     *
     * <p>导出图片原先只能走 SAF，自动化没法验证；这条通道让"截图能生成"可被断言（第 549 轮）。
     */
    java.io.File saveImageToGames() {
        try {
            Bitmap bm = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            view.draw(c);
            java.io.File out = new java.io.File(Files.dir(this),
                    "棋谱-" + (System.currentTimeMillis() / 1000) + ".png");
            try (java.io.FileOutputStream os = new java.io.FileOutputStream(out)) {
                bm.compress(Bitmap.CompressFormat.PNG, 100, os);
            }
            bm.recycle();
            return out;
        } catch (Exception e) {
            toast("保存 PNG 失败: " + e);
            return null;
        }
    }

    void exportImageToGames() {
        java.io.File f = saveImageToGames();
        if (f != null) {
            Haptics.notify(this);
            toast("已保存 " + f.getName());
        }
    }

    /** 把当前棋盘（含棋子/指示线）画成 PNG，交给系统选择保存位置。 */
    void exportImage() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/png");
        i.putExtra(Intent.EXTRA_TITLE, "棋谱-" + (System.currentTimeMillis() / 1000) + ".png");
        startActivityForResult(i, REQ_IMAGE_SAVE);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        try {
            dispatchResult(req, res, data);
        } catch (Throwable t) {
            // 系统选择器返回时的任何异常都不该让应用闪退（第 613 轮兜底）
            toast("回传处理失败：" + t);
        }
    }

    private void dispatchResult(int req, int res, Intent data) {
        if (req == REQ_IMAGE) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                    Bitmap bm = BitmapFactory.decodeStream(in);
                    if (bm == null) {
                        toast("图片解码失败");
                        return;
                    }
                    showCalib(bm, hsh.ou.zz.connect.LatticeStore.load(this, "target"));
                } catch (Exception e) {
                    toast("读取图片失败: " + e);
                }
            }
            return;
        }
        if (req == REQ_IMAGE_SAVE) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                    Bitmap bm = Bitmap.createBitmap(view.getWidth(), view.getHeight(),
                            Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(bm);
                    view.draw(c);
                    bm.compress(Bitmap.CompressFormat.PNG, 100, out);
                    bm.recycle();
                    toast("图片已导出");
                } catch (Exception e) {
                    toast("导出图片失败: " + e);
                }
            }
            return;
        }
        if (req == REQ_PGN) {
            if (res == RESULT_OK && data != null && data.getData() != null) {
                try (InputStream in = getContentResolver().openInputStream(data.getData());
                     BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line).append('\n');
                    Files.importPgn(this, sb.toString(), data.getData().getLastPathSegment());
                } catch (Exception e) {
                    toast("读取 PGN 失败: " + e);
                }
            }
            return;
        }
        if (res != RESULT_OK || data == null) {
            toast("未授权截屏，连线无法启动");
            return;
        }
        if (req == REQ_PROJ_START) {
            Intent i = new Intent(this, hsh.ou.zz.connect.ConnectService.class);
            i.setAction(hsh.ou.zz.connect.ConnectService.ACTION_START);
            i.putExtra("resultCode", res);
            i.putExtra("data", data);
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
            toast("连线已启动，可切到别的象棋 App");
            return;
        }
        if (req == REQ_PROJ_CALIB) openCalib(data);
    }

    private void openCalib(final Intent data) {
        hsh.ou.zz.connect.ConnectService.calibCallback = shot -> ui.post(() -> {
            if (shot == null) {
                toast("没抓到画面，再试一次");
                return;
            }
            // 选择窗口时前台可能被别的 App 拿走，先把校准页提到最前
            Intent front = new Intent(this, MainActivity.class);
            front.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(front);
            ui.postDelayed(() -> showCalib(shot,
                    hsh.ou.zz.connect.LatticeStore.load(this, "target")), 420);
        });
        Intent i = new Intent(this, hsh.ou.zz.connect.ConnectService.class);
        i.setAction(hsh.ou.zz.connect.ConnectService.ACTION_CALIB);
        i.putExtra("resultCode", RESULT_OK);
        i.putExtra("data", data);
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
    }

    private void showCalib(final android.graphics.Bitmap shot,
                           final hsh.ou.zz.connect.Lattice lat) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        // 图片/目标 App 校准优先用“连线识别皮肤”；打谱仍用当前棋盘皮肤。
        Skin chosen = skin;
        String cid = prefs.connectSkin();
        if (cid != null && !cid.isEmpty()) {
            for (Skin s : skins) {
                if (s.id.equals(cid)) {
                    chosen = s;
                    break;
                }
            }
        }
        final Skin scanSkin = chosen;
        final hsh.ou.zz.connect.Calib cv =
                new hsh.ou.zz.connect.Calib(this, shot, scanSkin, lat.copy());
        col.addView(cv, lpw(-1, 0f));
        final TextView readout = label("拖动红圈对齐对方棋盘的四个角，再调棋子大小");
        col.addView(readout, lp(-1, -2));
        final hsh.ou.zz.connect.Scanner.Result[] last =
                new hsh.ou.zz.connect.Scanner.Result[1];
        final hsh.ou.zz.connect.Learned learned = hsh.ou.zz.connect.Learned.load(this);
        Runnable show = () -> {
            int i = cv.cursor();
            if (i < 0) {
                readout.setText("先点一个交叉点；共学到 " + learned.size() + " 条模板");
                return;
            }
            int piece = cv.pieceAt(i);
            String name = piece == 0 ? "空" : hsh.ou.zz.Board.pieceName(piece);
            int src = last[0] == null ? 0 : last[0].source[i];
            readout.setText("点位 " + (i / 9 + 1) + "-" + (i % 9 + 1) + "：" + name
                    + "   来源 " + (src == 1 ? "学习库" : src == 2 ? "皮肤模板" : "未识别")
                    + "   已学 " + learned.size() + " 条");
        };
        LinearLayout learn = new LinearLayout(this);
        learn.setOrientation(LinearLayout.HORIZONTAL);
        learn.setGravity(Gravity.CENTER);
        learn.addView(button("下一子", () -> {
            cv.nextFilled();
            show.run();
        }), lpw(-2, 0f));
        learn.addView(button("改色", () -> {
            int i = cv.cursor();
            if (i >= 0 && cv.pieceAt(i) != 0) cv.setPieceAt(i, -cv.pieceAt(i));
            show.run();
        }), lpw(-2, 0f));
        learn.addView(button("改种", () -> {
            int i = cv.cursor();
            int v = i < 0 ? 0 : cv.pieceAt(i);
            if (v == 0) return;
            int side = v > 0 ? 1 : -1;
            int kind = Math.abs(v) % 7 + 1;
            cv.setPieceAt(i, side * kind);
            show.run();
        }), lpw(-2, 0f));
        learn.addView(button("记为模板", () -> {
            int i = cv.cursor();
            int v = i < 0 ? 0 : cv.pieceAt(i);
            if (v == 0) {
                readout.setText("先选一个有子的点位（用「下一子」跳）");
                return;
            }
            float[] sig = hsh.ou.zz.connect.Scanner.signatureAt(shot, cv.lattice(), i);
            if (sig == null) {
                readout.setText("这个点上是空的，没法学");
                return;
            }
            learned.add(hsh.ou.zz.connect.Learned.codeOf(v), sig);
            learned.save(this);
            readout.setText("已记下 " + hsh.ou.zz.Board.pieceName(v)
                    + "，共 " + learned.size() + " 条。再点「试识别」看效果");
        }), lpw(-2, 0f));
        learn.addView(button("清空库", () -> {
            learned.clear(this);
            readout.setText("学习库已清空");
        }), lpw(-2, 0f));
        col.addView(learn, lp(-1, (int) Theme.dp(this, 50f)));
        Kit.Switch2 onlySw = new Kit.Switch2(this);
        onlySw.setOn(prefs.learnedOnly());
        onlySw.toggle(v -> {
            prefs.learnedOnly(v);
            toast(v ? "已切到只用学习库（识别第三方画风）" : "已切回自带皮肤模板");
        });
        LinearLayout gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.HORIZONTAL);
        gate.setGravity(Gravity.CENTER_VERTICAL);
        gate.setPadding((int) Theme.dp(this, 14f), 0, (int) Theme.dp(this, 14f), 0);
        TextView glabel = label("识别只用学习库（第三方画风）");
        gate.addView(glabel, lpw(-1, 1f));
        gate.addView(onlySw, lpw(-2, 0f));
        col.addView(gate, lp(-1, (int) Theme.dp(this, 44f)));
        android.widget.SeekBar size = new android.widget.SeekBar(this);
        size.setMax(55);
        size.setProgress((int) (lat.pieceSize * 100f) - 45);
        size.setOnSeekBarChangeListener(new Settings.Seek(v -> {
            cv.lattice().pieceSize = (45 + v) / 100f;
            cv.invalidate();
        }, 0));
        col.addView(label("棋子大小"), lp(-1, -2));
        col.addView(size, lp(-1, (int) Theme.dp(this, 34f)));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(button("试识别", () -> {
            hsh.ou.zz.connect.Scanner.Result r =
                    hsh.ou.zz.connect.Scanner.scan(shot, cv.lattice(), scanSkin, learned);
            last[0] = r;
            cv.setPreview(r.sq);
            if (cv.cursor() < 0) cv.nextFilled();
            readout.setText("认出 " + r.filled + " 子，" + r.unsure + " 处待确认"
                    + (learned.isEmpty() ? "（还没学模板，先校准再逐子记）"
                            : "（学习库 " + learned.size() + " 条）"));
        }), lpw(-2, 0f));
        row.addView(button("保存校准", () -> {
            hsh.ou.zz.connect.LatticeStore.save(this, "target", cv.lattice());
            hsh.ou.zz.connect.ConnectService cs = hsh.ou.zz.connect.ConnectService.instance;
            if (cs != null) cs.lattice = cv.lattice().copy();
            dismissTop();
            toast("校准已保存");
        }), lpw(-2, 0f));
        row.addView(button("载入棋盘", () -> {
            if (last[0] == null) {
                readout.setText("先点「试识别」");
                return;
            }
            tree.newGame();
            System.arraycopy(last[0].sq, 0, tree.board.sq, 0, 90);
            tree.board.redToMove = true;
            tree.first();
            afterNavigate();
            dismissTop();
            toast("已载入识别局面 · " + last[0].filled + " 子");
        }), lpw(-2, 0f));
        col.addView(row, lp(-1, (int) Theme.dp(this, 52f)));
        Kit.Card card = new Kit.Card(this);
        card.addView(col, flp(-1, -1));
        showSheet("校准位置", card);
    }

    android.widget.ScrollView scrollable(View inner) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(inner, lp(-1, -2));
        return sv;
    }

    TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        v.setTextColor(Theme.secondaryLabel());
        v.setPadding((int) Theme.dp(this, 14f), (int) Theme.dp(this, 8f), 0, 0);
        return v;
    }

    private int toastToken;

    /**
     * 状态栏提示：2.4 秒后自动恢复成局面状态。
     * 老实现直接 status.setText(s) 就再也不管了，结果状态栏会一直停在
     * “内置引擎 已就绪”这种一次性提示上，步数/轮到谁/是否脱谱全都看不见。
     */
    void toast(String s) {
        final int token = ++toastToken;
        ui.post(() -> {
            if (status == null) return;
            status.setText(s);
            ui.postDelayed(() -> {
                if (token == toastToken) refreshStatus();
            }, 2400);
        });
    }

    /** 在着法已经落到树上之后调用：将军优先，其次吃子，最后普通走棋。 */
    /** 下方导航键的可变引用（lambda 里要自引用，见 buildChrome）。 */
    private View arrowKeyView;

    View arrowKey() { return arrowKeyView; }

    /** 指示线按钮的无障碍描述：带上开/关，便于读屏与自动化判读。 */
    String arrowDesc() {
        return "指示线（" + (prefs.arrows() ? "开" : "关") + "）";
    }

    void playSound(int packed) {
        Haptics.impact(this);
        if (!prefs.sound()) return;
        int king = tree.board.kingSq(!tree.board.redToMove);
        boolean check = king >= 0 && tree.board.attacked(king, tree.board.redToMove);
        if (check) sfx.play(Sfx.CHECK);
        else if (tree.cur != null && tree.cur.captured != 0) sfx.play(Sfx.CAPTURE);
        else sfx.play(Sfx.MOVE);
    }

    /** 连播三段音效，不受"播放声音"开关限制，用来确认音频链路真的出声。 */
    void previewSfx() {
        if (sfx == null) {
            toast("音效不可用");
            return;
        }
        sfx.play(Sfx.MOVE);
        ui.postDelayed(() -> sfx.play(Sfx.CAPTURE), 380);
        ui.postDelayed(() -> sfx.play(Sfx.CHECK), 760);
        toast(sfx.ready() ? "试听中：三段音效已加载" : "试听：素材加载中，稍后再试");
    }

    /**
     * 切到后台就停搜：内置引擎是纯 Java、跑起来是满核，
     * 不打断的话用户切走后 CPU 会一直烧到 Activity 被回收。
     */
    @Override protected void onStop() {
        visible = false;
        stopSearch();
        ui.removeCallbacks(stallMonitor);
        super.onStop();
    }

    /** 回到前台：之前开着连续分析/自动走子就接着算。 */
    @Override protected void onStart() {
        visible = true;
        super.onStart();
        ui.removeCallbacks(stallMonitor);
        ui.postDelayed(stallMonitor, 2000);
        resumeSearchIfNeeded();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (engine != null) engine.quit();
        ui.removeCallbacksAndMessages(null);
        if (sfx != null) sfx.release();
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lpw(int w, float weight) {
        return new LinearLayout.LayoutParams(w, weight == 0f ? -2 : 0, weight);
    }

    /** 横向布局里带权重的子 View：宽度按权重分，高度必须铺满。 */
    static LinearLayout.LayoutParams lpwFill(float weight) {
        return new LinearLayout.LayoutParams(0, -1, weight);
    }

    static FrameLayout.LayoutParams flp(int w, int h) {
        return new FrameLayout.LayoutParams(w, h);
    }
}

/** 引擎回调桥：子进程线程 -> 主线程。d8 不接受匿名类，所以单独成类。 */
class EngineUi implements Engine.Listener {
    private final MainActivity a;
    private final Engine source;

    EngineUi(MainActivity a, Engine source) {
        this.a = a;
        this.source = source;
    }

    private boolean current() { return a.engine == source && !source.isClosed(); }

    @Override public void onInfo(Engine.Line line) {
        if (current()) a.onInfo(line);
    }

    @Override public void onBestMove(String move, String ponder) {
        if (current()) a.onBest(move);
    }

    @Override public void onError(String msg) {
        a.ui.post(() -> { if (current()) a.toast(msg); });
    }

    @Override public void onReady() {
        a.ui.post(() -> {
            if (!current()) return;
            String who = source.displayName();
            Units.use(source.cpPerPoint());
            if (a.aPanel != null) a.aPanel.tag(who);
            a.refreshEngineChip();   // 引擎就绪后胶囊才能显示真实名字（第 496 轮）
            a.toast(who + " 已就绪");
            a.resumeSearchIfNeeded();
        });
    }
}

