package hsh.ou.zz.connect;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.xiangqi.studio.shared.chaos.ChaosContext;

import hsh.ou.zz.Skin;
import hsh.ou.zz.ios.Theme;

import java.util.HashSet;
import java.util.Set;

import hsh.ou.zz.Board;
import hsh.ou.zz.Engine;
import hsh.ou.zz.MainActivity;
import hsh.ou.zz.Notation;
import hsh.ou.zz.Prefs;

/** 连线主服务：截屏 -> 认局 -> 本地引擎 -> 悬浮条显示 -> 无障碍落子。
 *  全程只在设备内部，不产生任何网络请求。 */
public class ConnectService extends Service implements FloatBar.Listener, Engine.Listener {
    public static volatile ConnectService instance;
    public static final String ACTION_START = "hsh.ou.zz.connect.START";
    public static final String ACTION_STOP = "hsh.ou.zz.connect.STOP";
    public static final String ACTION_ONCE = "hsh.ou.zz.connect.ONCE";
    /** 调试/自检：不启动引擎，直接从当前识别局面挑一个合法着法落到目标 App。 */
    public static final String ACTION_TEST = "hsh.ou.zz.connect.TEST";
    public static final String ACTION_CALIB = "hsh.ou.zz.connect.CALIB";

    /** 校准用的一次性回传：Android 14+ 只能在已前台化的服务里创建 MediaProjection。 */
    public interface GotShot { void got(Bitmap b); }

    public static volatile GotShot calibCallback;

    private static final int SCAN_INTERVAL = 1400;
    private static final String CHANNEL = "connect";

    private WindowManager wm;
    private FloatBar bar;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private Handler ui;
    private Runnable loop;
    private int screenW, screenH, dpi;
    private int captureGeneration;

    public volatile Lattice lattice = new Lattice();
    private volatile boolean refining;
    public SkinPack skins;
    public Learned learned;
    /** 当前连线识别皮肤的全彩模板包（含运行时学到的高亮变体）。 */
    private Scanner.ColorPack pack;
    /** 第 724 轮：学到的 pack（含空点模板）留一份，analyze 直接复用，
     *  否则 VariantStore 只存变体、不存空点，落子前那一次识别就会多认一堆假子。 */
    private Scanner.ColorPack learnedPack;
    private String learnedSkin = "";
    private Scanner.InkPack ink;
    /** 本会话是否已自动量过格点（换皮肤/重新校准会重置）。 */
    private boolean refineTried;
    /** 本会话是否已做过「节距自检」。 */
    private boolean pitchChecked;
    private String inkSkinId = "";
    private String packSkinId = "";
    /** 最近一次“高置信”识别到的棋子：只有它变空才值得学变体，避免把误认/空点学进去。 */
    private final int[] strongSq = new int[90];
    /** 变体落盘节流：学到的模板 10 秒内最多存一次，进程被杀也不至于全丢。 */
    private long lastVariantSave;
    public volatile boolean autoMove;
    public volatile boolean paused;
    public final int[] seen = new int[90];
    public String lastSuggest = "";

    private Engine engine;
    private boolean dumping;
    private boolean pendingDump;                   // 第 807 轮：等 onReady 再搜
    private String dumpFen = "";
    private int dumpMovetime = 4000;                       // 第 806 轮：dump_engine 期间收集候选
    private int dumpTopK = 6;
    private java.util.List<Engine.Line> dumpLines;
    private Prefs prefs;
    private boolean ourSideRed = true;
    private boolean redToMove = true;
    private boolean analyzeRequested;
    private int kingMoved;
    private long thinkingSince;
    private int[] lastPx;   // 第 772 轮：最近一帧的像素（王格救援用）
    private int lastW, lastH;
    // 第 771 轮：最近 3 帧的识别结果，用来压帧间抖动（同一四角同一模板，帧间能差 14 个子）
    private final int[][] recentScan = new int[3][90];
    private final int[] recentFilled = new int[3];
    private final int[] recentKings = new int[3];
    private int recentIdx;   // 第 766 轮：本帧开始思考的时刻，用于 15 秒看门狗   // 第 754 轮：被挪回九宫的王数量（诊断用）
    private String lastFen = "";
    /** 我方落子后的预期棋盘，用来区分“自己走子的回显”和“对手走子”。 */
    private int[] expectedSq;
    private long lastPlayAt;
    /** 手势已发出、还没在目标棋盘上看到落地。落地前不分析、不翻轮次。 */
    private boolean awaitingLand;
    private int pendingMove;
    private String windowPackage;
    private boolean boardFlipped;
    private String boardPackage;
    private String gesturePackage;
    private int gestureGeneration;
    private volatile int searchGeneration;
    private volatile boolean stopping;
    private android.os.HandlerThread detectorThread;
    private Handler detectorHandler;
    private BoardDetector detector;
    private boolean modelUnavailable;
    private boolean detectionPending;
    private boolean modelFrame;
    private VisionGrid.Position previousDetection;
    private long reliableAt;
    private String reportedPosition = "";
    private int[] pendingBefore;
    private int landRetries;
    private int[] lastGood;   // 第 789 轮：最近一次"够可信"的识别结果
    private int tapRejected;   // 第 786 轮：连续「点了但棋盘没变」的次数
    /** 上一次落子用的手势：重试时换成另一种。 */
    private boolean lastGestureTap;
    /** 每格 8x8 颜色向量：比较落子前后目标格有没有变化（高亮圈会让模板判空，但像素一定变了）。 */
    private float[][] patches;
    private float[] destPatch;
    private boolean landChanged;
    /** 对手走子后棋盘与预期不一致的起始时间：一直匹配不上就按当前局面继续，避免卡死。 */
    private long firstDiffAt;

    /** adb 自检广播的随机口令：只有能读 logcat 的 shell 才拿得到，普通 App 触发不了走子。 */
    private String testToken;
    private final BroadcastReceiver testRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || !ACTION_TEST.equals(i.getAction())) return;
            boolean ok = testToken != null && testToken.equals(i.getStringExtra("token"));
            android.util.Log.d("XQdiag", "testBroadcast tokenOk=" + ok);
            if (ok) onTestTarget();
        }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        testToken = java.util.UUID.randomUUID().toString().substring(0, 8);
        android.util.Log.d("XQdiag", "testToken=" + testToken);
        IntentFilter tf = new IntentFilter(ACTION_TEST);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(testRx, tf, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(testRx, tf);
        }
        ui = new Handler(Looper.getMainLooper());
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        skins = new SkinPack(this);
        learned = Learned.load(this);
        lattice = LatticeStore.load(this, "target");
        resolveScreenSize();
        bar = new FloatBar(this, this);
        bar.attach(wm);

        prefs = new Prefs(this);
        ourSideRed = "red".equals(prefs.connectSide());
        redToMove = ourSideRed;
        // 引擎延迟到真正要分析/走子时再启动：校准和认局不需要 50MB NNUE + 子进程，
        // 也能避免某些设备上引擎启动失败把整个连线服务拖下水。
    }

    @Override public void onOnce() {
        analyzeRequested = true;
        capture(bmp -> ui.post(() -> analyze(bmp)));
    }

    @Override public void onToggleAuto() {
        if (autoMove) {
            cancelAutomation("自动走子已关");
            return;
        }
        if (!pinRecognizedTarget() || !boardUsable("自动走子")) return;
        autoMove = true;
        bar.setAuto(true);
        Board opening = new Board();
        boolean atOpening = AutoFlow.looksLikeOpening(seen, opening.sq);
        redToMove = atOpening || ourSideRed;
        lastFen = "";
        expectedSq = redToMove == ourSideRed ? null : opening.sq;
        analyzeRequested = redToMove == ourSideRed;
        bar.setStatus(analyzeRequested ? "自动走子：扫描当前局面…" : "黑方待走 · 等待红方先走");
        if (analyzeRequested) onOnce();
    }

    @Override public void onTogglePause() {
        paused = !paused;
        if (paused) cancelAutomation("识别已暂停");
        bar.setPaused(paused);
    }

    private void cancelAutomation(String message) {
        gestureGeneration++;
        gesturePackage = null;
        autoMove = false;
        analyzeRequested = false;
        awaitingLand = false;
        expectedSq = null;
        pendingBefore = null;
        destPatch = null;
        landChanged = false;
        firstDiffAt = 0;
        lastFen = "";
        if (engine != null) engine.stop();
        searchGeneration++;
        if (bar != null) {
            bar.setAuto(false);
            if (message != null) bar.setStatus(message);
        }
    }

    private boolean pinRecognizedTarget() {
        String active = AutoMoveService.activePackage();
        if (paused || projection == null || !freshBoard() || !boardPackage.equals(active)) {
            bar.setStatus("请切回目标棋盘，识别完成后再走子");
            return false;
        }
        gesturePackage = active;
        return true;
    }

    /** 在目标 App 前台时点悬浮条「校准」：抓当前画面，铺满悬浮层拖四角。 */
    /** 广播用：按当前识别结果走一步（试走）。 */
    /** 广播用：切连线识别皮肤（第 714 轮，用来对目标棋盘做皮肤扫频）。 */
    public void setConnectSkin(String id) {
        if (id == null || id.isEmpty()) return;
        prefs.connectSkin(id);
        pack = null; packSkinId = ""; ink = null; inkSkinId = "";
        refineTried = false; pitchChecked = false;
        act("切换连线皮肤：" + id);
    }

    /** 广播用：从当前帧学一批模板（第 716 轮）。 */
    /**
     * 给"学模板"用的模板包：当前皮肤没有空点模板时（flat 就是这样），借用 default 的空点，
     * 其余用当前皮肤的棋子模板——否则 `ColorPack.fromSkin` 直接返回 null，学习无从谈起。
     */
    private Scanner.ColorPack packForLearn(hsh.ou.zz.Skin use) {
        Scanner.ColorPack p = Scanner.ColorPack.fromSkin(use);
        if (p == null) {
            hsh.ou.zz.Skin d = skins.current("default");
            if (d != null) p = Scanner.ColorPack.fromSkin(d);
            if (p != null) act("学习借用 default 的空点模板（" + use.id + " 没有 empty）");
        }
        if (p == null) {
            // 第 720 轮：各皮肤都缺 empty.png 时 ColorPack.fromSkin 一律 null，学习就没入口了。
            // 这里造一个"空模板包"：识别完全靠学到的变体。
            p = new Scanner.ColorPack(new float[0][], new float[0][], new int[0], 20, 0.60f);
            act("学习使用空模板包（识别只靠学到的变体）");
        }
        return p;
    }

    /** 广播用：以"开局摆子"为真值，一次性从当前帧学 32 个模板（第 717 轮）。 */
    public void learnStart() {
        if (reader == null) { act("learnStart 失败：没有截屏会话"); return; }
        capture(bmp -> {
            if (bmp == null) { act("learnStart 失败：抓帧为空"); return; }
            String skinId = prefs.connectSkin();
            hsh.ou.zz.Skin use = skins.current(skinId == null || skinId.isEmpty() ? prefs.skin() : skinId);
            if (use == null) { act("learnStart 失败：没有皮肤"); bmp.recycle(); return; }
            if (pack == null || !use.id.equals(packSkinId)) {
                pack = packForLearn(use);
                packSkinId = use.id;
                if (pack != null) VariantStore.load(this, use.id, pack);
            }
            hsh.ou.zz.Board init = new hsh.ou.zz.Board();
            init.reset();
            int[] px = Scanner.pixels(bmp);
            int n = px == null ? 0 : Scanner.learnInitial(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, init.sq);
            if (n > 0) VariantStore.save(getApplicationContext(), packSkinId, pack);
            // 第 724 轮：用同一帧的空盘位当空点模板，重建 pack——
            // 只有棋子模板时会认出一堆"假子"（实测 83 子）。
            if (px != null && pack != null) {
                float[][] em = Scanner.collectEmpties(px, bmp.getWidth(), bmp.getHeight(), lattice, 20, init.sq, 24);
                if (em != null) {
                    Scanner.ColorPack np = new Scanner.ColorPack(em, pack.templates, pack.codes, pack.n, 0.90f);
                    for (int i = 0; i < pack.variantCount; i++) np.addVariant(pack.variantCodes[i], pack.variants[i]);
                    pack = np;
                    packSkinId = use.id;
                    VariantStore.save(getApplicationContext(), packSkinId, pack);
                    act("空点模板 " + em.length + " 个（变体 " + np.variantCount + "）");
                }
            }

            // 第 722 轮：极性自检按真值逐格比对——比"数将帅"可靠。
            // matched = 颜色正确的格数，mismatch = 颜色反了的格数。
            if (px != null && pack != null) {
                // 第 772 轮：把最近一帧像素留着，供 maybeAnalyze 做"王格救援"（那条路径拿不到像素）
            lastPx = px;
            lastW = bmp.getWidth();
            lastH = bmp.getHeight();
            Scanner.Result chk = Scanner.colorCore(px, bmp.getWidth(), bmp.getHeight(), lattice, pack);
            // 第 770 轮：缺王时做一次"王格救援"（边缘格整格采样会把棋盘外背景读进来）
            // 先存一帧，再挑"子数最接近 32"的那一帧当 seen
            if (chk != null) {
                System.arraycopy(chk.sq, 0, recentScan[recentIdx], 0, 90);
                recentFilled[recentIdx] = chk.filled;
                recentIdx = (recentIdx + 1) % 3;
                int pick = -1, bestDiff = Integer.MAX_VALUE;
                for (int i = 0; i < 3; i++) {
                    if (recentFilled[i] <= 0) continue;
                    int d = Math.abs(recentFilled[i] - 32);
                    if (d < bestDiff) { bestDiff = d; pick = i; }
                }
                if (pick >= 0 && recentFilled[pick] != chk.filled) {
                    System.arraycopy(recentScan[pick], 0, chk.sq, 0, 90);
                    chk.filled = recentFilled[pick];
                    act("多帧择稳：本帧 " + recentFilled[(recentIdx + 2) % 3]
                            + " 子，取用 " + recentFilled[pick] + " 子的那一帧");
                }
            }
            act("王格救援 红：最佳分 " + String.format("%.2f", Scanner.rescueScore(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, chk, Board.K)));
            int rk = Scanner.rescueKing(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, chk, Board.K);
            if (rk >= 0) act("王格救援：找到红帅 @" + Board.rank(rk) + "," + Board.file(rk));
            act("王格救援 黑：最佳分 " + String.format("%.2f", Scanner.rescueScore(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, chk, -Board.K)));
            int bk = Scanner.rescueKing(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, chk, -Board.K);
            if (bk >= 0) act("王格救援：找到黑将 @" + Board.rank(bk) + "," + Board.file(bk));
                int matched = 0, mismatch = 0;
                for (int i = 0; i < 90; i++) {
                    int truth = init.sq[i];
                    if (truth == 0) continue;
                    int got = chk.sq[i];
                    if (got == 0) continue;
                    if ((truth > 0) == (got > 0)) matched++;
                    else mismatch++;
                }
                if (mismatch > matched) {
                    for (int i = 0; i < pack.variantCount; i++) pack.variantCodes[i] = -pack.variantCodes[i];
                    act("颜色极性翻转（按真值：错 " + mismatch + " / 对 " + matched + "）");
                } else {
                    act("颜色极性正常（按真值：对 " + matched + " / 错 " + mismatch + "）");
                }
            }
            // 第 735 轮：红帅判不出来 → 先看它到底被归到哪一类
            if (px != null && pack != null) {
                for (int i = 0; i < 90; i++) {
                    if (init.sq[i] == hsh.ou.zz.Board.K) {
                        act("红帅诊断 " + Scanner.topClassesFor(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, i, 3));
                        break;
                    }
                }
            }
            act("learnStart 学到 " + n + " 个（开局真值），累计变体 " + (pack == null ? -1 : pack.variantCount));
            bmp.recycle();
        });
    }

    public void learnFrame() {
        if (reader == null) { act("learnFrame 失败：没有截屏会话"); return; }
        capture(bmp -> {
            if (bmp == null) { act("learnFrame 失败：抓帧为空"); return; }
            String skinId = prefs.connectSkin();
            hsh.ou.zz.Skin use = skins.current(skinId == null || skinId.isEmpty() ? prefs.skin() : skinId);
            if (use == null) { act("learnFrame 失败：没有皮肤"); bmp.recycle(); return; }
            if (pack == null || !use.id.equals(packSkinId)) {
                pack = packForLearn(use);
                packSkinId = use.id;
                if (pack != null) VariantStore.load(this, use.id, pack);
            }
            int[] px = Scanner.pixels(bmp);
            int n = px == null ? 0 : Scanner.learnFromFrame(px, bmp.getWidth(), bmp.getHeight(), lattice, pack, 0.55f);
            if (n > 0) VariantStore.save(getApplicationContext(), packSkinId, pack);
            act("learnFrame 学到 " + n + " 个样本，累计变体 " + (pack == null ? -1 : pack.variantCount));
            bmp.recycle();
        });
    }

    /** 广播用：直接注入四角（"x0,y0,x1,y1,x2,y2,x3,y3"）。固定机位下比自动校准可靠。 */
    /** 广播用：把四角重置成"整屏内缩 5%%"的安全值（越界四角会让后续全乱）。 */
    public void resetLattice() {
        Lattice l = new Lattice();
        float x0 = screenW * 0.05f, x1 = screenW * 0.95f;
        float y0 = screenH * 0.12f, y1 = screenH * 0.58f;
        l.cx[0] = x0; l.cy[0] = y0; l.cx[1] = x1; l.cy[1] = y0;
        l.cx[2] = x1; l.cy[2] = y1; l.cx[3] = x0; l.cy[3] = y1;
        lattice = l;
        LatticeStore.save(this, "target", l);
        refineTried = false;
        pitchChecked = false;
        act("resetLattice: " + Math.round(x0) + "," + Math.round(y0) + " → " + Math.round(x1) + "," + Math.round(y1));
    }

    public void setLatticeFrom(String spec, boolean persist) {
        if (spec == null) return;
        String[] p = spec.split(",");
        if (p.length < 8) { act("setLattice 失败：需要 8 个数"); return; }
        Lattice l = new Lattice();
        try {
            for (int i = 0; i < 4; i++) {
                l.cx[i] = Float.parseFloat(p[i * 2].trim());
                l.cy[i] = Float.parseFloat(p[i * 2 + 1].trim());
            }
        } catch (Throwable t) {
            act("setLattice 失败：" + t);
            return;
        }
        lattice = l;
        if (persist) LatticeStore.save(this, "target", l);
        refineTried = !persist;
        pitchChecked = false;
        act("setLattice 已注入：" + spec);
    }

    /**
     * 以当前四角为种子做爬山，目标函数 = 认出多少子（第 738 轮）。
     *
     * <p>实测四角差十几像素，认出数就从 37 掉到 24，手填没用；让程序自己找。
     */
    /** 广播用：切换手势（tap / swipe）。 */
    /** 广播用：指定我方是红还是黑（Pro 有时电脑执红，我们得执黑）。 */
    public void setOurSide(String v) {
        if (v == null || v.isEmpty()) { act("side 用法：--es v red|black"); return; }
        cancelAutomation(null);
        ourSideRed = !"black".equalsIgnoreCase(v.trim());
        redToMove = ourSideRed;
        lastFen = "";
        act("side 已设为 " + (ourSideRed ? "红" : "黑"));
    }

    public void setGesture(String v) {
        if (v == null || v.isEmpty()) { act("gesture 用法：--es v tap|swipe"); return; }
        prefs.connectGesture(v.trim());
        act("gesture 已切换为 " + v.trim());
    }

    /**
     * 第 758 轮：目标 App 的棋盘位置完全未知时（天天象棋就是这样），
     * 先用"开局 32 个子的位置"做一次粗搜，再交给 {@link #autoTune()} 做细调。
     */
    public void autoTuneGlobal() {
        if (reader == null) { act("auto_tune_global 失败：没有截屏会话"); return; }
        capture(bmp -> {
            if (bmp == null) { act("auto_tune_global 失败：抓帧为空"); return; }
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            Scanner.ColorPack p = pack;
            if (p == null) {
                hsh.ou.zz.Skin use = skins.current(prefs.connectSkin());
                p = packForLearn(use);
                String sid = use == null ? "" : use.id;
                if (p != null && !sid.isEmpty()) VariantStore.load(this, sid, p);
                pack = p;
                packSkinId = sid;
            }
            if (p == null) { act("auto_tune_global 失败：没有模板包"); bmp.recycle(); return; }
            hsh.ou.zz.Board init = new hsh.ou.zz.Board();
            init.reset();
            int learned = Scanner.learnInitial(px, w, h, lattice, p, init.sq);
            act("auto_tune_global 先学 " + learned + " 个（变体 " + p.variantCount + "）");
            float bestScore = -1e9f;
            float[] best = null;
            int[] cells = new int[32];
            int cn = 0;
            for (int i = 0; i < 90 && cn < 32; i++) if (init.sq[i] != 0) cells[cn++] = i;
            // 第 763 轮：候选集扩到 196 个（实测原集合覆盖不到天天象棋的真解，纵向差约 100px）
            // 第 779 轮：**格子不是正方形的** —— 天天象棋实测 x 格距≈116px、y 格距≈93px，
            // 之前用同一个 cell 当宽高，纵向必然对不上（收敛到 90,580→1018,1624，纵向 1044 而真实 835）。
            // 这里拆成 cellX / cellY 两维搜索。
            int[] cellXs = {104, 112, 116, 120, 128};
            int[] cellYs = {84, 88, 92, 96, 100};
            int[] xs = {20, 45, 70, 90};
            int[] ys = {400, 430, 460, 490, 520, 550, 580};
            for (int cellX : cellXs) {
                for (int cellY : cellYs) {
                    for (int x0 : xs) {
                        for (int y0h : ys) {
                            float x1 = x0 + cellX * 8, y1 = y0h + cellY * 9;
                            if (x1 > w - 1 || y1 > h - 1) continue;
                            Lattice l = new Lattice();
                            l.cx[0] = x0; l.cy[0] = y0h; l.cx[1] = x1; l.cy[1] = y0h;
                            l.cx[2] = x1; l.cy[2] = y1; l.cx[3] = x0; l.cy[3] = y1;
                            Scanner.Result r = Scanner.colorCore(px, w, h, l, p);
                            if (r == null) continue;
                            int hit = 0;
                            for (int i = 0; i < cn; i++) if (r.sq[cells[i]] != 0) hit++;
                            int kings = 0;
                            for (int i = 0; i < 90; i++) {
                                if (r.sq[i] == hsh.ou.zz.Board.K || r.sq[i] == -hsh.ou.zz.Board.K) kings++;
                            }
                            float score = hit * 10f + Math.min(kings, 2) * 25f - Math.abs(r.filled - 32)
                                    + kingPosBonus(r);
                            if (score > bestScore) { bestScore = score; best = new float[]{x0, y0h, x1, y1}; }
                        }
                    }
                }
            }
            if (best == null) { act("auto_tune_global 没找到可用四角"); bmp.recycle(); return; }
            // 第 761 轮：分太低说明"屏幕里根本没有棋盘"（实测把天天象棋的登录页当棋盘搜过，分只有 86）。
            // 这时**不要覆盖**已有四角，直接报错退出，避免把后续识别带偏。
            if (bestScore < 250f) {
                act("auto_tune_global 没看到棋盘（分 " + Math.round(bestScore) + "），保持原四角");
                bmp.recycle();
                return;
            }
            Lattice l = new Lattice();
            l.cx[0] = best[0]; l.cy[0] = best[1]; l.cx[1] = best[2]; l.cy[1] = best[1];
            l.cx[2] = best[2]; l.cy[2] = best[3]; l.cx[3] = best[0]; l.cy[3] = best[3];
            lattice = l;
            LatticeStore.save(this, "target", l);
            act("auto_tune_global 粗搜 " + Math.round(best[0]) + "," + Math.round(best[1]) + " → "
                    + Math.round(best[2]) + "," + Math.round(best[3]) + "（分 " + Math.round(bestScore) + "）");
            // 第 768 轮：天天象棋木纹会被读成子（实测 80 子），阈值固定就会一直过认。
            // ColorPack.threshold 是 final，所以这里造一个新包来试不同阈值，挑"最接近 32 子"的那个。
            try {
                float base = p.threshold;
                float bestTh = base;
                float bestMargin = p.emptyMargin;
                float bestSpan = p.span;
                int bestN = -1;
                // 第 794 轮：阈值 × 空格余量 二维自适应——过认是"棋子赢空格赢得太轻松"，
                // 光调阈值压不住，得同时把 emptyMargin 抬起来。
                float[] margins = {0.015f, 0.03f, 0.05f, 0.07f};
                float[] spans = {0.90f, 0.78f, 0.66f};   // 第 796 轮：连采样窗口一起搜
                for (float margin : margins) {
                    for (float span : spans) {
                    for (float th = base; th <= 0.98f; th += 0.02f) {
                        Scanner.ColorPack trial = new Scanner.ColorPack(p.empties, p.templates, p.codes, p.n, th);
                        trial.emptyMargin = margin;
                        trial.span = span;
                        for (int i = 0; i < p.variantCount; i++) trial.addVariant(p.variantCodes[i], p.variants[i]);
                        Scanner.Result rr = Scanner.colorCore(px, w, h, l, trial);
                        int nn = rr == null ? -1 : rr.filled;
                        if (nn >= 26 && nn <= 36) { bestTh = th; bestMargin = margin; bestN = nn; break; }
                        if (bestN < 0 || Math.abs(nn - 32) < Math.abs(bestN - 32)) {
                            bestTh = th; bestMargin = margin; bestSpan = span; bestN = nn;
                        }
                    }
                    }
                    if (bestN >= 26 && bestN <= 36) break;
                }
                Scanner.ColorPack tuned = new Scanner.ColorPack(p.empties, p.templates, p.codes, p.n, bestTh);
                tuned.emptyMargin = bestMargin;
                tuned.span = bestSpan;
                for (int i = 0; i < p.variantCount; i++) tuned.addVariant(p.variantCodes[i], p.variants[i]);
                // 第 796 轮：选定 span 后按同一窗口重新学一遍模板，再评估一次
                hsh.ou.zz.Board truth = new hsh.ou.zz.Board();
                truth.reset();
                Scanner.learnInitial(px, w, h, l, tuned, truth.sq);
                Scanner.Result after = Scanner.colorCore(px, w, h, l, tuned);
                act("同窗口重学（span " + String.format("%.2f", bestSpan) + "）→ 认出 "
                        + (after == null ? -1 : after.filled));
                pack = tuned;
                act("auto_tune_global 阈值自适应 " + String.format("%.2f", bestTh) + " → 认出 " + bestN);
            } catch (Throwable t) {
                act("auto_tune_global 阈值自适应失败：" + t);
            }

            // 第 790 轮：校准成功时把当时盘面记成"基线"，供极小帧保护使用
            // 第 793 轮：基线不取"当前这一帧"，而是在 ±0.02 阈值上各扫一遍，
            // 选"子数最接近 32"的那次——避免过认帧（88 子）或崩溃帧（9 子）当基线。
            try {
                int bestN = -1, bestDiff = Integer.MAX_VALUE;
                int[] bestSq = null;
                for (float th = p.threshold - 0.02f; th <= p.threshold + 0.02f; th += 0.02f) {
                    Scanner.ColorPack trial = new Scanner.ColorPack(p.empties, p.templates, p.codes, p.n, th);
                    for (int k = 0; k < p.variantCount; k++) trial.addVariant(p.variantCodes[k], p.variants[k]);
                    Scanner.Result seed = Scanner.colorCore(px, w, h, l, trial);
                    if (seed == null) continue;
                    int diff = Math.abs(seed.filled - 32);
                    if (seed.filled >= 24 && seed.filled <= 40 && diff < bestDiff) {
                        bestDiff = diff;
                        bestN = seed.filled;
                        bestSq = seed.sq.clone();
                    }
                }
                if (bestSq != null) {
                    if (lastGood == null) lastGood = new int[90];
                    System.arraycopy(bestSq, 0, lastGood, 0, 90);
                    act("基线盘面已记录：" + bestN + " 子（三档阈值择优）");
                } else {
                    act("基线未记录：三档阈值都没扫出 24~40 子");
                }
            } catch (Throwable ignored) {
            }
            // 第 760 轮：天天象棋棋子几乎顶满一格，只靠"这一帧自身"学不到空位长什么样，
            // 于是把 32 个已知位置之外的格子当空位学进来，压掉过认（上一轮 53 子）。
            try {
                // 第 763 轮：只有粗搜结果已经"接近 32 子"时，才用这些格子当空位学——否则会把棋子当空点，
                // 学完反而把识别压到个位数（实测 27→10、13 子）
                Scanner.Result pre = Scanner.colorCore(px, w, h, l, p);
                int preN = pre == null ? -1 : pre.filled;
                float[][] em = (preN >= 24 && preN <= 40) ? Scanner.collectEmpties(px, w, h, l, 20, init.sq, 24) : null;
                if (em != null && em.length > 0) {
                    pack = new Scanner.ColorPack(em, p.templates, p.codes, p.n, p.threshold);
                    for (int i = 0; i < p.variantCount; i++) pack.addVariant(p.variantCodes[i], p.variants[i]);
                    Scanner.Result chk2 = Scanner.colorCore(px, w, h, l, pack);
                    act("auto_tune_global 学空点 " + em.length + " 个 → 认出 "
                            + (chk2 == null ? -1 : chk2.filled) + " 子");
                }
            } catch (Throwable t) {
                act("auto_tune_global 空点学习失败：" + t);
            }
            bmp.recycle();
        });
    }

    public void autoTune() {
        if (reader == null) { act("auto_tune 失败：没有截屏会话"); return; }
        capture(bmp -> {
            if (bmp == null) { act("auto_tune 失败：抓帧为空"); return; }
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            Scanner.ColorPack p = pack;
            String sid = packSkinId;
            if (p == null) {
                hsh.ou.zz.Skin use = skins.current(prefs.connectSkin());
                p = packForLearn(use);
                sid = use == null ? "" : use.id;
            }
            if (p == null) { act("auto_tune 失败：没有模板包"); bmp.recycle(); return; }
            // 第 738 轮：先用开局真值把 32 个模板学进来，否则目标函数全是 0
            hsh.ou.zz.Board initB = new hsh.ou.zz.Board();
            initB.reset();
            int learned = Scanner.learnInitial(px, w, h, lattice, p, initB.sq);
            act("auto_tune 先学 " + learned + " 个样本（变体 " + p.variantCount + "）");
            // 第 740 轮：让 analyze 复用这份带变体的 pack，否则调好四角后识别又退回"没有模板"的 23 子
            pack = p;
            packSkinId = sid;
            learnedPack = p;
            learnedSkin = sid;
            float[] base = new float[]{lattice.cx[0], lattice.cy[0], lattice.cx[1], lattice.cy[1],
                    lattice.cx[2], lattice.cy[2], lattice.cx[3], lattice.cy[3]};
            float cx = (base[0] + base[2]) / 2f, cy = (base[1] + base[5]) / 2f;
            float bw = base[2] - base[0], bh = base[5] - base[1];
            float[] best = base.clone();
            int bestFilled = -1;
            float[] trial = new float[8];
            for (int pass = 0; pass < 2; pass++) {
                int step = pass == 0 ? 8 : 3;
                float[] sc = pass == 0 ? new float[]{0.97f, 1f, 1.03f} : new float[]{0.99f, 1f, 1.01f};
                for (int sx = -1; sx <= 1; sx++) {
                    for (int sy = -1; sy <= 1; sy++) {
                        for (float k : sc) {
                            float ox = sx * step, oy = sy * step;
                            float gw = bw * k / 2f, gh = bh * k / 2f;
                            trial[0] = cx + ox - gw; trial[1] = cy + oy - gh;
                            // 第 748 轮：夹在屏幕内——之前爬到过 x=-5 这种越界四角，靠假子刷到 67 子
                            for (int t = 0; t < 4; t++) {
                                trial[t * 2] = Math.max(0, Math.min(w - 1, trial[t * 2]));
                                trial[t * 2 + 1] = Math.max(0, Math.min(h - 1, trial[t * 2 + 1]));
                            }
                            trial[2] = cx + ox + gw; trial[3] = cy + oy - gh;
                            trial[4] = cx + ox + gw; trial[5] = cy + oy + gh;
                            trial[6] = cx + ox - gw; trial[7] = cy + oy + gh;
                            if ((trial[2] - trial[0]) < 200 || (trial[5] - trial[1]) < 200) continue;
                            Lattice l = new Lattice();
                            for (int i = 0; i < 4; i++) { l.cx[i] = trial[i * 2]; l.cy[i] = trial[i * 2 + 1]; }
                            Scanner.Result rr = Scanner.colorCore(px, w, h, l, p);
                            int n = rr == null ? -1 : rr.filled;
                            int rk = 0, bk = 0;
                            if (rr != null) {
                                for (int i = 0; i < 90; i++) {
                                    if (rr.sq[i] == hsh.ou.zz.Board.K) rk++;
                                    else if (rr.sq[i] == -hsh.ou.zz.Board.K) bk++;
                                }
                            }
                            // 第 740 轮：双将权重拉高——缺一个将整盘就判"不可用"，比多认两个子更致命
                            // 第 763 轮：优先"子数最接近 32 + 双将齐"，而不是"认出最多"——
                            // 天天象棋木纹会被读成子，按"最多"搜会把四角带到过认的位置（实测 27~48 子乱跳）
                            int kings = (rk > 0 ? 1 : 0) + (bk > 0 ? 1 : 0);
                            int score = -(Math.abs(n - 32) * 20) + kings * 40
                                    // 第 778 轮：黑将应在 rank0/1、红帅应在 rank9/8，位置对了给强加分——
                                    // 单靠"子数"找不出纵向尺度，位置先验能把它拽回来
                                    + kingPosBonus(rr);
                            if (score > bestFilled) {
                                bestFilled = score;
                                System.arraycopy(trial, 0, best, 0, 8);
                                cx = cx + ox; cy = cy + oy; bw = bw * k; bh = bh * k;
                            }
                        }
                    }
                }
            }
            Lattice l = new Lattice();
            for (int i = 0; i < 4; i++) { l.cx[i] = best[i * 2]; l.cy[i] = best[i * 2 + 1]; }
            lattice = l;
            LatticeStore.save(this, "target", l);
            Scanner.Result chk = Scanner.colorCore(px, w, h, l, p);
            act("auto_tune 最佳 " + (chk == null ? -1 : chk.filled) + " 子，四角 "
                    + Math.round(l.cx[0]) + "," + Math.round(l.cy[0]) + " → "
                    + Math.round(l.cx[2]) + "," + Math.round(l.cy[2]));
            bmp.recycle();
        });
    }

    public void testMoveOnce() {
        // 第 725 轮：手势前在服务内部确认前台——外面脚本查完到点下去之间会变
        if (hsh.ou.zz.MainActivity.visible) {
            act("本应用在前台，已放弃这一手（避免点到自己身上）");
            return;
        }
        String pkg = AutoMoveService.activePackage();
        if (pkg != null && pkg.startsWith(getPackageName())) {
            act("前台是本应用（" + pkg + "），已放弃这一手");
            return;
        }
        if (!boardUsable("试走")) return;
        act("试走：开始");
        onTestTarget();
    }

    @Override public void onTestTarget() {
        android.util.Log.d("XQdiag", "onTestTarget");
        onTestMove();
    }

    @Override public void onProbeTap() {
        // 诊断用：在目标 App 屏幕中心发一次无障碍点击，看目标是否接受（有些游戏会吞注入事件）
        int x = 540, y = 1200;
        int[] size = {0, 0};
        try {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            x = dm.widthPixels / 2;
            y = dm.heightPixels / 2;
            size[0] = dm.widthPixels;
            size[1] = dm.heightPixels;
        } catch (Throwable ignored) {
        }
        boolean ok = AutoMoveService.tap(x, y);
        android.util.Log.d("XQdiag", "probeTap a11y=" + AutoMoveService.isOn()
                + " at " + x + "," + y + " of " + size[0] + "x" + size[1] + " sent=" + ok);
        if (bar != null) bar.setStatus(ok ? "试触已发送 " + x + "," + y : "试触失败：无障碍未连接");
    }

    @Override public void onCalibrate() {
        if (reader == null) {
            bar.setStatus("先开启连线（截屏授权）");
            return;
        }
        // 第 701 轮修：校准必须复用**当前这条**截屏会话的帧。
        // 以前这里另起一路 MediaProjection（ACTION_CALIB），系统会把原会话收回，
        // 结果悬浮条变成"截屏已被系统收回"。现在只取 reader 的最新帧。
        bar.setStatus("抓取当前画面…");
        bar.setVisible(false);
        capture(bmp -> ui.post(() -> showCalibOverlay(bmp)));
    }

    /** 悬浮条默认停靠位置：屏幕底部往上留一条（不遮目标棋盘）。 */
    /** 把四角规整成 左上→右上→右下→左下（按几何，不猜旋转）。 */
    static void normalize(float[] c) {
        if (c == null || c.length < 8) return;
        float[] xs = {c[0], c[2], c[4], c[6]};
        float[] ys = {c[1], c[3], c[5], c[7]};
        int iTL = 0;
        for (int i = 1; i < 4; i++) if (xs[i] + ys[i] < xs[iTL] + ys[iTL]) iTL = i;
        int iBR = 0;
        for (int i = 1; i < 4; i++) if (xs[i] + ys[i] > xs[iBR] + ys[iBR]) iBR = i;
        int iTR = -1, iBL = -1;
        for (int i = 0; i < 4; i++) {
            if (i == iTL || i == iBR) continue;
            if (iTR < 0) iTR = i; else iBL = i;
        }
        float[] x = {xs[iTL], xs[iTR], xs[iBR], xs[iBL]};
        float[] y = {ys[iTL], ys[iTR], ys[iBR], ys[iBL]};
        for (int i = 0; i < 4; i++) { c[i * 2] = x[i]; c[i * 2 + 1] = y[i]; }
    }

    private int bottomBarY() {
        int h = getResources().getDisplayMetrics().heightPixels;
        return Math.max((int) Theme.dp(this, 90), h - (int) Theme.dp(this, 132));
    }

    /**
     * 全自动校准（第 705 轮）：抓一帧 → 质心取角 → 直接保存 → 立刻识别一次。
     * 给"人在别的 App 里、只能靠广播驱动"的场景用（校准页要靠手拖/点击，那会儿点不到）。
     */
    /** 棋盘框是否像样：面积别太小，长宽比接近 9:10（横竖都行）。 */
    static boolean saneBox(int[] bb, int fw, int fh) {
        if (bb == null) return false;
        float w = bb[2] - bb[0], h = bb[3] - bb[1];
        if (w < 200 || h < 200) return false;
        float r = h / w;
        float want = 10f / 9f;   // 棋盘高宽比 ≈ 1.11（横竖通用）
        // 第 717 轮：0.55~1.9 太宽，`70,539..894,1127`（0.71）这种"半个棋盘"的框也能过；
        // 收紧到 ±30%，并额外要求框面积不低于整帧 18%
        if (r < want * 0.70f || r > want * 1.30f) return false;
        // 棋盘至少要占整帧 20%，否则多半只框到了一半（`70,539..894,1127` 就是这么漏过去的）
        double area = (double) w * h, frame = (double) fw * fh;
        return area >= 0.20 * frame;
    }

    /** 反复抓帧直到木色框像棋盘（目标 App 可能还在闪屏/弹窗）。 */
    public void autoCalibrate() { autoCalibrateTry(0); }

    private void autoCalibrateTry(final int attempt) {
        if (reader == null) {
            act("autoCalibrate 失败：没有截屏会话");
            return;
        }
        capture(bmp -> {
            if (bmp == null) {
                act("autoCalibrate 失败：抓帧为空");
                return;
            }
            int w = bmp.getWidth(), h = bmp.getHeight();
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            float[] c = new float[8];
            boolean ok = false;
            int n = 0;
            int[] wb = AutoCorners.boxWood(px, w, h);
            // 第 732 轮：木色区域会把旁面板一起吞进来（实测 963x825，高宽比 0.86，而棋盘应≈1.11），
            // 这里按 10/9 把长边收一收，居中裁剪，再交给网格搜索。
            if (wb != null) {
                float bw0 = wb[2] - wb[0], bh0 = wb[3] - wb[1];
                if (bw0 > 0 && bh0 > 0) {
                    float want = bw0 * 10f / 9f;      // 理想高度
                    if (bh0 < want * 0.92f) {
                        float nw = bh0 * 9f / 10f;
                        float cx0 = (wb[0] + wb[2]) / 2f;
                        wb[0] = Math.round(cx0 - nw / 2f); wb[2] = Math.round(cx0 + nw / 2f);
                    } else if (bh0 > want * 1.08f) {
                        float nh = bw0 * 10f / 9f;
                        float cy0 = (wb[1] + wb[3]) / 2f;
                        wb[1] = Math.round(cy0 - nh / 2f); wb[3] = Math.round(cy0 + nh / 2f);
                    }
                }
            }
            act("autoCalibrate 帧 " + w + "x" + h + "，木色框 " + (wb == null ? "无"
                    : (wb[0] + "," + wb[1] + "-" + wb[2] + "," + wb[3])));
            if (!saneBox(wb, w, h)) {
                if (attempt < 4) {
                    bmp.recycle();
                    ui.postDelayed(() -> autoCalibrateTry(attempt + 1), 500);
                    return;
                }
                act("autoCalibrate 放弃（重试 4 次）：木色框不像棋盘 w=" + (wb == null ? -1 : wb[2] - wb[0])
                        + " h=" + (wb == null ? -1 : wb[3] - wb[1]));
                bmp.recycle();
                return;
            }
            float[] cs = AutoCorners.centers(px, w, h, wb);
            if (cs != null) n = (int) cs[0];
            if (AutoCorners.cornersFromCenters(cs, c)) ok = true;
            else {
                int[] bb = AutoCorners.boxWood(px, w, h);
                if (bb == null) bb = AutoCorners.box(px, w, h);
                ok = AutoCorners.corners(bb, c);
            }
            if (!ok) {
                act("autoCalibrate 失败：没找到棋子/棋盘");
                bmp.recycle();
                return;
            }
            normalize(c);
            // 第 722 轮：质心四角必须盖住木色框 70% 以上，否则多半只认到半盘
            if (wb != null) {
                float cw = Math.max(c[0], c[2]) - Math.min(c[0], c[2]);
                float ch = Math.max(c[1], c[5]) - Math.min(c[1], c[5]);
                float bw = wb[2] - wb[0], bh = wb[3] - wb[1];
                float cover = (cw * ch) / Math.max(1f, bw * bh);
                if (cover < 0.70f) {
                    // 第 728 轮：质心只盖住一部分时别急着失败——木色框本身是可靠的，
                    // 用它内缩半格当四角，剩下的交给"学习阶段按真值校验"。
                    float[] alt = new float[8];
                    int sc = px == null ? -1 : AutoCorners.fitInset(px, w, h, wb, alt);
                    if (sc >= 0 || AutoCorners.corners(wb, alt)) {
                        System.arraycopy(alt, 0, c, 0, 8);
                        act("四角覆盖不足 " + Math.round(cover * 100) + "% → 木色框+网格搜索四角（命中 " + sc + "/90）");
                    } else {
                        act("autoCalibrate 放弃：质心盖住 " + Math.round(cover * 100) + "%，fitInset=" + sc + "，木色框也给不出四角");
                        bmp.recycle();
                        return;
                    }
                }
            }
            // 第 732 轮：校准质量把关——命中太少就别覆盖已有的好四角
            int hit = AutoCorners.hitScore(px, w, h, c);
            if (hit < 24 && lattice != null && Math.abs(lattice.cell(4, 4)) > 1f) {
                act("校准命中 " + hit + "/90 偏低，保留旧四角（不覆盖）");
                bmp.recycle();
                return;
            }
            Lattice l = new Lattice();
            for (int i = 0; i < 4; i++) { l.cx[i] = c[i * 2]; l.cy[i] = c[i * 2 + 1]; }
            lattice = l;
            LatticeStore.save(this, "target", l);
            refineTried = false;
            pitchChecked = false;
            bmp.recycle();
            act("autoCalibrate 成功 命中=" + hit + "/90 n=" + n  + " 左上=" + Math.round(c[0]) + "," + Math.round(c[1])
                    + " 右下=" + Math.round(c[4]) + "," + Math.round(c[5]));
            schedule();
        });
    }

    /** 广播/诊断统一写一条：日志 + probe.log + 悬浮条。 */
    void act(String msg) {
        android.util.Log.w("XQdiag", msg);
        if (bar != null) bar.setStatus(msg);
        try {
            java.io.File dir = getExternalFilesDir("games");
            if (dir != null) {
                java.io.FileWriter w = new java.io.FileWriter(new java.io.File(dir, "probe.log"), true);
                w.write(msg + " t=" + System.currentTimeMillis() + "\n");
                w.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private void showCalibOverlay(Bitmap shot) {
        if (shot == null) {
            bar.setVisible(true);
            bar.setStatus("抓帧失败");
            return;
        }
        Skin skin = skins.current(prefs.skin());
        final Calib calib = new Calib(this, shot, skin, lattice.copy(), true);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xCC000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        root.addView(calib, clp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setBackgroundColor(0xEE1C1C1E);
        Button cancel = new Button(this);
        cancel.setText("取消");
        Button auto = new Button(this);
        auto.setText("自动取角");
        Button save = new Button(this);
        save.setText("保存校准");
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -1, 1f));
        actions.addView(auto, new LinearLayout.LayoutParams(0, -1, 1.2f));
        actions.addView(save, new LinearLayout.LayoutParams(0, -1, 1.2f));
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(
                -1, (int) Theme.dp(this, 56f), Gravity.BOTTOM);
        root.addView(actions, alp);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                -1, -1,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // 第 785 轮：这块覆盖全屏的绘制层之前把点击全吃掉了（实测「停掉连线后 input tap 立刻生效、
                // 连线时就毫无反应」）。必须加 NOT_TOUCHABLE，只让悬浮条自己收事件。
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        try {
            wm.addView(root, p);
        } catch (Exception e) {
            bar.setVisible(true);
            bar.setStatus("悬浮窗权限未开启");
            shot.recycle();
            return;
        }
        final boolean[] closed = {false};
        Runnable close = () -> {
            if (closed[0]) return;
            closed[0] = true;
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
            // 等这一帧画完再回收；立刻 recycle 会让 Calib.onDraw 撞上 recycled bitmap。
            ui.postDelayed(() -> {
                if (!shot.isRecycled()) shot.recycle();
            }, 300);
            bar.setVisible(true);
        };
        cancel.setOnClickListener(v -> {
            close.run();
            bar.setStatus("校准已取消");
        });
        auto.setOnClickListener(v -> {
            // 第 702 轮：从这一帧里自动找四角，省掉手拖四个圈（拖歪过好几次）
            int w = shot.getWidth(), h = shot.getHeight();
            int[] px = new int[w * h];
            shot.getPixels(px, 0, w, 0, 0, w, h);
            float[] c = new float[8];
            boolean okC = hsh.ou.zz.connect.AutoCorners.cornersFromCenters(
                    hsh.ou.zz.connect.AutoCorners.centers(px, w, h), c);
            int[] bb = null;
            if (!okC) {
                bb = hsh.ou.zz.connect.AutoCorners.boxWood(px, w, h);
                if (bb == null) bb = hsh.ou.zz.connect.AutoCorners.box(px, w, h);
                okC = hsh.ou.zz.connect.AutoCorners.corners(bb, c);
            }
            if (okC) {
                Lattice l = new Lattice();
                for (int i = 0; i < 4; i++) {
                    l.cx[i] = c[i * 2];
                    l.cy[i] = c[i * 2 + 1];
                }
                calib.setLattice(l);
                bar.setStatus("已自动取角 · 可再手调后保存");
            } else {
                bar.setStatus("自动取角失败：画面里没找到棋子");
            }
        });
        save.setOnClickListener(v -> {
            lattice = calib.lattice().copy();
            LatticeStore.save(this, "target", lattice);
            refineTried = false;   // 用户重新校准了：给自动量格点一次新机会
            pitchChecked = false;
            close.run();
            bar.moveTo((int) Theme.dp(this, 10), bottomBarY());   // 校准后也回到下方，别压棋盘
            bar.setStatus("校准已保存 · 点「走子」开始");
        });
    }

    @Override public void onCopy() {
        Board b = new Board();
        System.arraycopy(seen, 0, b.sq, 0, 90);
        b.redToMove = redToMove;
        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(android.content.ClipData.newPlainText("fen", b.fen()));
        }
        bar.setStatus("FEN 已复制到剪贴板");
    }

    @Override public void onClose() {
        stopSelf();
    }

    @Override public void onBoard() {
        bar.toggleBoard(seen);
    }

    /**
     * 决定截屏采集用多大。
     *
     * <p>坑：MuMu 这类「原生横屏」的模拟器上 getMetrics 会返回 1920x1080（转置后的尺寸），
     * 而屏幕、悬浮条、校准用的都是 1080x1920。采集尺寸一错，校准出来的四角坐标就和位图对不上，
     * 识别会整体偏移、逐点判空（表现为 filled=0/1）。这里以「App 自己看到的朝向」为准。
     */
    private void resolveScreenSize() {
        android.util.DisplayMetrics app = getResources().getDisplayMetrics();
        int aw = app.widthPixels > 0 ? app.widthPixels : 1080;
        int ah = app.heightPixels > 0 ? app.heightPixels : 1920;
        int rw = aw, rh = ah;
        try {
            android.util.DisplayMetrics real = new android.util.DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(real);
            if (real.widthPixels > 0 && real.heightPixels > 0) {
                rw = real.widthPixels;
                rh = real.heightPixels;
            }
        } catch (Throwable ignored) {
        }
        if ((aw > ah) == (rw > rh)) {
            screenW = rw;
            screenH = rh;
        } else {
            screenW = aw;
            screenH = ah;
        }
        dpi = app.densityDpi;
        android.util.Log.d("XQdiag", "screen app=" + aw + "x" + ah + " real=" + rw + "x" + rh
                + " -> use " + screenW + "x" + screenH);
    }

    private String lastStatus;

    /** 只在文案变化时更新悬浮条，避免每 1.4 秒重刷同一个字符串。传 null 表示恢复默认状态。 */
    private void setStatusOnce(String msg) {
        if (msg == null) {
            if (lastStatus == null) return;
            lastStatus = null;
            return;
        }
        if (msg.equals(lastStatus)) return;
        lastStatus = msg;
        bar.setStatus(msg);
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? null : i.getAction();
        if (ACTION_STOP.equals(a)) {
            stop(true);
            return START_NOT_STICKY;
        }
        if (ACTION_ONCE.equals(a)) {
            onOnce();
            return START_STICKY;
        }
        if (ACTION_TEST.equals(a)) {
            onTestMove();
            return START_STICKY;
        }
        int code = i == null ? 0 : i.getIntExtra("resultCode", 0);
        Intent data = i == null ? null : i.getParcelableExtra("data");
        if (data == null) {
            // 系统用空 Intent 重启（进程被杀/授权失效）：没有投影时不能带
            // mediaProjection 类型 startForeground，否则会 SecurityException。
            if (projection != null) {
                startForeground();
                return START_STICKY;
            }
            // 第 711 轮：别悄悄 stopSelf（那样广播就彻底没救了），
            // 记一条原因并把界面拉到前台，让用户看到"要重新开连线"。
            act("截屏授权已失效，请回 App 重新开启连线");
            try {
                android.content.Intent ui = new android.content.Intent(this, hsh.ou.zz.MainActivity.class);
                ui.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(ui);
            } catch (Throwable ignored) {
            }
            return START_NOT_STICKY;
        }
        startForeground();
        if (ACTION_CALIB.equals(a)) {
            calibrate(code, data);
            return START_STICKY;
        }
        if (projection == null) {
            MediaProjectionManager mpm = (MediaProjectionManager)
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = mpm.getMediaProjection(code, data);
            if (projection == null) {
                bar.setStatus("截屏通道建立失败");
                return START_STICKY;
            }
            projection.registerCallback(new ProjCallback(this, projection), ui);
            reader = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2);
            display = projection.createVirtualDisplay("xq-cap", screenW, screenH, dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    reader.getSurface(), null, null);
        }
        bar.setStatus("已就绪 · 把悬浮条拖到棋盘外，点 ▶ 走子");
        // 第 702 轮：默认放屏幕**下方**。放上方会压住目标棋盘最上面两排，
        // 识别直接漏子（实测只认出 7 子）。下方只压到自己的按钮，不影响看盘。
        bar.moveTo((int) Theme.dp(this, 10), bottomBarY());
        schedule();
        return START_STICKY;
    }

    /** 抓一帧交回 Activity 做校准，然后释放这条临时投影通道。 */
    private void calibrate(int code, Intent data) {
        MediaProjectionManager mpm = (MediaProjectionManager)
                getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        final MediaProjection mp = mpm.getMediaProjection(code, data);
        if (mp == null) {
            deliver(null);
            return;
        }
        mp.registerCallback(new ProjCallback(this, mp), ui);
        ImageReader r = ImageReader.newInstance(screenW, screenH, PixelFormat.RGBA_8888, 2);
        VirtualDisplay vd = mp.createVirtualDisplay("xq-calib", screenW, screenH, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.getSurface(), null, null);
        ui.postDelayed(() -> {
            Image img = r.acquireLatestImage();
            Bitmap made = null;
            if (img != null) {
                try (Image frame = img) {
                    made = Capture.copy(frame);
                }
            }
            r.close();
            if (vd != null) vd.release();
            mp.stop();
            deliver(made);
        }, 500);
    }

    private void deliver(Bitmap b) {
        GotShot cb = calibCallback;
        calibCallback = null;
        if (cb != null) cb.got(b);
    }

    /** Android 14+ 要求在建虚拟屏之前注册投影回调。d8 不接受匿名类，所以具名。 */
    static final class ProjCallback extends MediaProjection.Callback {
        private final ConnectService s;
        private final MediaProjection source;

        ProjCallback(ConnectService s, MediaProjection source) {
            this.s = s;
            this.source = source;
        }

        @Override public void onStop() {
            if (s.projection == source) s.stop(true);
        }
    }

    private void startForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "连线",
                    NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                android.os.Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder builder = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = builder.setContentTitle("象棋分析 · 连线中")
                .setContentText("只在本机识别与走子，不联网")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(pi)
                .build();
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            startForeground(42, n,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(42, n);
        }
    }

    private void schedule() {
        if (loop != null) ui.removeCallbacks(loop);
        loop = new Tick(this);
        ui.postDelayed(loop, SCAN_INTERVAL);
    }

    /** 定周期抓帧。d8 不接受匿名类，所以单独成类。 */
    static final class Tick implements Runnable {
        private final ConnectService s;

        Tick(ConnectService s) { this.s = s; }

        @Override public void run() {
            if (!s.paused && !s.detectionPending) {
                s.capture(s::analyze, 0);
                if (!s.stopping) s.checkPendingGesture();
            }
            if (s.stopping) return;
            s.ui.postDelayed(this, SCAN_INTERVAL);
        }
    }

    private void checkPendingGesture() {
        if (!awaitingLand) return;
        if (System.currentTimeMillis() - lastPlayAt > 6500) {
            cancelAutomation("未能确认走子，请检查目标棋盘");
        } else {
            // 目标拒绝手势时画面可能没有任何变化，主动刷新才能复核和切换手势。
            bar.refreshCapture();
        }
    }

    /** 当前是否已有一条可用的截屏会话（校准复用它的帧）。 */
    public boolean hasCapture() { return reader != null; }

    private boolean refreshCaptureSize() {
        if (display == null || reader == null) return false;
        DisplayMetrics current = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(current);
        int width = current.widthPixels;
        int height = current.heightPixels;
        if (width <= 0 || height <= 0) return false;
        if (width == screenW && height == screenH) return true;

        // 旋转时更换原有虚拟屏的 Surface，每次投影授权只创建一次虚拟屏。
        ImageReader replacement = null;
        try {
            replacement = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            display.resize(width, height, dpi);
            display.setSurface(replacement.getSurface());
        } catch (RuntimeException error) {
            if (replacement != null) replacement.close();
            android.util.Log.w("XQdiag", "Capture resize failed", error);
            act("截屏尺寸调整失败，请重新开启连线");
            stop(true);
            return false;
        }
        reader.close();
        reader = replacement;
        screenW = width;
        screenH = height;
        captureGeneration++;
        cancelAutomation("屏幕尺寸已变化，正在重新识别");
        clearRecognition();
        bar.moveTo((int) Theme.dp(this, 10), bottomBarY());
        act("CAPTURE_RESIZED " + width + "x" + height);
        return true;
    }

    public void capture(GotBitmap cb) {
        capture(cb, 10);
    }

    /** 点按校准时短暂等待新帧，定时扫描遇到空帧在下一轮再取。 */
    private void capture(GotBitmap cb, int retries) {
        if (stopping || !refreshCaptureSize()) return;
        try (Image image = reader.acquireLatestImage()) {
            if (image != null) {
                Bitmap made = Capture.copy(image);
                if (made != null) cb.got(made);
                return;
            }
        }
        if (retries > 0) ui.postDelayed(() -> capture(cb, retries - 1), 120);
    }

    public interface GotBitmap { void got(Bitmap b); }

    private void analyze(Bitmap shot) {
        if (shot == null) return;
        if (paused || stopping || projection == null) {
            shot.recycle();
            return;
        }
        String active = AutoMoveService.activePackage();
        if (!java.util.Objects.equals(windowPackage, active)) {
            if (gesturePackage != null) cancelAutomation("目标窗口已切换，自动走子已停止");
            windowPackage = active;
            clearRecognition();
            shot.recycle();
            return;
        }
        if (getPackageName().equals(active)) {
            shot.recycle();
            return;
        }
        boolean only = getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean("learnedOnly", false);
        if (!only && !modelUnavailable) {
            scheduleDetection(shot, active);
        } else {
            analyzeTemplates(shot, active, only);
        }
    }

    private void clearRecognition() {
        boardFlipped = false;
        boardPackage = null;
        reliableAt = 0;
        java.util.Arrays.fill(seen, 0);
        java.util.Arrays.fill(strongSq, 0);
        java.util.Arrays.fill(recentFilled, 0);
        lastGood = null;
        previousDetection = null;
        modelFrame = false;
        reportedPosition = "";
    }

    private void scheduleDetection(Bitmap shot, String active) {
        if (detectionPending) {
            shot.recycle();
            return;
        }
        if (detectorHandler == null) {
            detectorThread = new android.os.HandlerThread("xiangqi-vision");
            detectorThread.start();
            detectorHandler = new Handler(detectorThread.getLooper());
        }
        detectionPending = true;
        int generation = captureGeneration;
        detectorHandler.post(() -> {
            VisionGrid.Position position = null;
            boolean unavailable = false;
            long started = android.os.SystemClock.elapsedRealtime();
            try {
                if (detector == null) detector = new BoardDetector(getApplicationContext());
                position = detector.scan(shot);
            } catch (Exception | LinkageError error) {
                android.util.Log.w("XQdiag", "ONNX unavailable", error);
                unavailable = true;
            } finally {
                if (stopping) shot.recycle();
            }
            if (stopping) return;
            VisionGrid.Position result = position;
            boolean fallback = unavailable;
            long cost = android.os.SystemClock.elapsedRealtime() - started;
            ui.post(() -> {
                detectionPending = false;
                if (paused || stopping || projection == null || generation != captureGeneration
                        || !java.util.Objects.equals(active, AutoMoveService.activePackage())) {
                    if (!shot.isRecycled()) shot.recycle();
                    return;
                }
                if (fallback) {
                    modelUnavailable = true;
                    analyzeTemplates(shot, active, false);
                } else {
                    shot.recycle();
                    acceptDetection(result, active, cost);
                }
            });
        });
    }

    private void acceptDetection(VisionGrid.Position result, String active, long cost) {
        modelFrame = true;
        boardPackage = null;
        boolean confirmed = result != null && result.reliable
                && previousDetection != null && previousDetection.reliable
                && result.flipped == previousDetection.flipped
                && java.util.Arrays.equals(result.squares, previousDetection.squares);
        previousDetection = result;
        if (!confirmed) {
            reliableAt = 0;
            setStatusOnce(result == null ? "正在寻找棋盘" : "等待棋盘识别稳定");
            if (result != null && result.reliable) bar.refreshCapture();
            return;
        }
        if (result.flipped != boardFlipped && gesturePackage != null) {
            cancelAutomation("棋盘方向已变化，请重新开启自动走子");
        }
        boardFlipped = result.flipped;
        lattice = result.lattice;
        patches = null;
        lastPx = null;
        System.arraycopy(result.squares, 0, seen, 0, 90);
        boardPackage = active;
        reliableAt = android.os.SystemClock.elapsedRealtime();
        bar.setBoard(seen);
        setStatusOnce("识别 " + result.count + " 子 · " + (boardFlipped ? "黑方在下" : "红方在下"));
        String arrangement = seenBoard().fen().split(" ", 2)[0];
        if (!arrangement.equals(reportedPosition)) {
            reportedPosition = arrangement;
            act("VISION_OK fen=" + arrangement + " flipped=" + boardFlipped + " ms=" + cost);
        }
        tickAuto();
        maybeAnalyze();
    }

    private void analyzeTemplates(Bitmap shot, String active, boolean only) {
        modelFrame = false;
        boardPackage = null;
        String skinId = prefs.connectSkin();
        if (skinId == null || skinId.isEmpty()) skinId = prefs.skin();
        hsh.ou.zz.Skin use = only ? null : skins.current(skinId);
        // 目标皮肤的全彩模板包缓存起来：识别要用，学“高亮变体”也要往里加。
        Scanner.Result r;
        int[] frame = null;
        if (use != null && use.inkMode) {
            if (ink == null || !use.id.equals(inkSkinId)) {
                ink = Scanner.InkPack.fromSkin(use);
                inkSkinId = use.id;
                refineTried = false;   // 换皮肤：重新量格点
                pitchChecked = false;
            }
        } else {
            ink = null;
            inkSkinId = "";
        }
        // 第 723 轮：flat 等皮肤没有 empty.png，但学到的变体照样能用——所以不再要求 use.empty != null
        if (use != null) {
            if (pack != null && !packSkinId.isEmpty() && !use.id.equals(packSkinId)) {
                VariantStore.save(getApplicationContext(), packSkinId, pack);
            }
            if (pack == null || !use.id.equals(packSkinId)) {
                pack = Scanner.ColorPack.fromSkin(use);
                packSkinId = use.id;
                if (pack != null) {
                    int loaded = VariantStore.load(this, use.id, pack);
                    if (loaded > 0) {
                        android.util.Log.d("XQdiag", "variants loaded=" + loaded + " skin=" + use.id);
                    }
                }
            }
            frame = Scanner.pixels(shot);
            if (ink != null && frame != null) {
                r = Scanner.inkCore(frame, shot.getWidth(), shot.getHeight(), lattice, ink);
            } else if (pack != null && frame != null) {
                r = Scanner.colorCore(frame, shot.getWidth(), shot.getHeight(), lattice, pack);
            } else {
                r = Scanner.scan(shot, lattice, use, learned);
            }
        } else {
            pack = null;
            r = Scanner.scan(shot, lattice, use, learned);
        }
        if (r == null) {
            shot.recycle();
            return;
        }
        int rawFilled = r.filled;
        int orientation = AutoFlow.orientation(r.sq);
        if (orientation != 0 && boardFlipped != (orientation < 0)) {
            if (gesturePackage != null) cancelAutomation("棋盘方向已变化，请重新开启自动走子");
            boardFlipped = orientation < 0;
            java.util.Arrays.fill(seen, 0);
            java.util.Arrays.fill(strongSq, 0);
            java.util.Arrays.fill(recentFilled, 0);
            lastGood = null;
        }
        if (boardFlipped) {
            for (int i = 0; i < 45; i++) {
                int j = 89 - i;
                int piece = r.sq[i];
                r.sq[i] = r.sq[j];
                r.sq[j] = piece;
                float confidence = r.conf[i];
                r.conf[i] = r.conf[j];
                r.conf[j] = confidence;
                int origin = r.source[i];
                r.source[i] = r.source[j];
                r.source[j] = origin;
            }
        }
        Lattice boardCoordinates = lattice.oriented(boardFlipped);
        // 第 780 轮：先「多帧择稳」再「王格救援」——顺序反了会把刚补上的将/帅又用旧帧覆盖掉。
        // 择稳只接受「将帅不少于当前帧、且子数更接近 32」的旧帧。
        if (frame != null && r != null) {
            lastPx = frame;
            lastW = shot.getWidth();
            lastH = shot.getHeight();
            System.arraycopy(r.sq, 0, recentScan[recentIdx], 0, 90);
            recentFilled[recentIdx] = r.filled;
            int curKings = countKings(r.sq);
            recentKings[recentIdx] = curKings;
            recentIdx = (recentIdx + 1) % 3;
            int pick = -1, bestDiff = Math.abs(r.filled - 32);
            for (int k = 0; k < 3; k++) {
                if (recentFilled[k] <= 0) continue;
                if (recentKings[k] < curKings) continue;
                int d = Math.abs(recentFilled[k] - 32);
                if (d < bestDiff) { bestDiff = d; pick = k; }
            }
            if (pick >= 0) {
                System.arraycopy(recentScan[pick], 0, r.sq, 0, 90);
                r.filled = recentFilled[pick];
                act("多帧择稳：改用 " + r.filled + " 子、" + recentKings[pick] + " 将的那一帧");
            }
            // 第 789 轮：极小帧（<20 子）不覆盖稳定盘——一帧崩掉不该把整盘清空
            if (r.filled < 20 && lastGood != null) {
                System.arraycopy(lastGood, 0, r.sq, 0, 90);
                r.filled = countPieces(r.sq);
                act("极小帧保护：本帧 " + r.filled + " 子，沿用上一次稳定的盘面");
            } else if (r.filled >= 24) {
                if (lastGood == null) lastGood = new int[90];
                System.arraycopy(r.sq, 0, lastGood, 0, 90);
            }
            int rkRes = Scanner.rescueKing(lastPx, lastW, lastH, boardCoordinates, pack, r, Board.K);
            if (rkRes >= 0) act("王格救援：补上红帅 @" + Board.rank(rkRes) + "," + Board.file(rkRes));
            int bkRes = Scanner.rescueKing(lastPx, lastW, lastH, boardCoordinates, pack, r, -Board.K);
            if (bkRes >= 0) act("王格救援：补上黑将 @" + Board.rank(bkRes) + "," + Board.file(bkRes));
        }
        act("analyze 用四角 " + (int) lattice.cx[0] + "," + (int) lattice.cy[0] + " → " + (int) lattice.cx[2] + "," + (int) lattice.cy[2]
                + " 认出 " + (r == null ? -1 : r.filled));
        android.util.Log.d("XQdiag", "scan wh=" + shot.getWidth() + "x" + shot.getHeight()
                + " skin=" + (use == null ? "learned" : use.id)
                + " color=" + (use != null && use.empty != null)
                + " lat=" + (int) lattice.cx[0] + "," + (int) lattice.cy[0]
                + " " + (int) lattice.cx[1] + "," + (int) lattice.cy[1]
                + " " + (int) lattice.cx[2] + "," + (int) lattice.cy[2]
                + " " + (int) lattice.cx[3] + "," + (int) lattice.cy[3]
                + " filled=" + r.filled + " unsure=" + r.unsure);
        // 目标皮肤 + 明显没对齐时，用当前帧自动微调四角：用户粗拖即可，颜色模板会找回格点。
        // 节距自检：用户校准的格距如果和估计值差太多，提示他重新校准（只提示，不改动
        // 他的格点——自动定位的相位实测不可靠，见 docs/progress.md 第 71–72 轮）。
        if (!pitchChecked && frame != null) {
            pitchChecked = true;
            float[] est = Scanner.estimatedPitch(frame, shot.getWidth(), shot.getHeight());
            if (est != null) {
                float calX = lattice.cell(4, 4);
                if (calX > 1 && Math.abs(est[0] - calX) / calX > 0.15f) {
                    setStatusOnce("格点间距可能不对（校准 " + (int) calX + "px，实测 "
                            + (int) est[0] + "px）：建议重新校准");
                }
            }
        }
        // 认不全（<30）就自动量一次格点；每个会话只量一次，避免每帧都跑几秒 CPU。
        // 换了皮肤或在校准页保存新格点会把 refineTried 清掉，重新给一次机会。
        if (!refining && !refineTried && use != null && (use.empty != null || use.inkMode)
                && r.filled < 30) {
            refineTried = true;
            final int[] fb = Scanner.pixels(shot);
            final int fw = shot.getWidth(), fh = shot.getHeight();
            final Skin fs = use;
            if (fb != null) {
                refining = true;
                bar.setStatus("自动校准中…");
                new Thread(() -> {
                    Lattice l = refine(lattice, fb, fw, fh, fs);
                    lattice = l;
                    LatticeStore.save(this, "target", l);
                    ui.post(() -> {
                        refining = false;
                        bar.setStatus("自动校准完成");
                    });
                }, "lattice-refine").start();
            }
        }
        if (r.filled < 6 && only) {
            bar.setStatus("学习库样本不够，回校准页多点几次「记为模板」");
            shot.recycle();
            return;
        }
        if (r.filled < 6) {
            // 认不出来时要说清楚下一步该做什么：老文案不管什么原因都只写「先校准位置」，
            // 用户校准完还是这句话，等于没有提示。
            String skinName = use == null ? "当前皮肤" : use.display;
            String msg = r.filled == 0
                    ? "没认出棋盘：点「校准」把九宫格对齐；还不行就去 设置→连线识别皮肤 换一套"
                    : "只认出 " + r.filled + " 个棋子（" + skinName + "）：先校准，或换识别皮肤";
            setStatusOnce(msg);
            shot.recycle();
            return;
        }
        // 让「认出多少子」一直可见：用户据此判断校准/皮肤到底行不行，不用去翻 logcat。
        if (rawFilled >= 20 && countKings(r.sq) == 2) {
            boardPackage = active;
            reliableAt = android.os.SystemClock.elapsedRealtime();
        }
        if (r.filled < 20) {
            setStatusOnce("只认出 " + r.filled + " 子，建议校准或换识别皮肤");
        } else if (r.filled < 32) {
            setStatusOnce("认出 " + r.filled + " 子（缺 " + (32 - r.filled) + "）");
        } else {
            setStatusOnce("认出 32 子 · 可点 ▶ 试走");
        }
        // 学高亮变体：轮到我方、没有待落地的子时，某个**高置信认过**的棋子这一帧判空了，
        // 多半是被高亮圈/起点十字干扰；把当前样子记成该子的变体，下一帧就能认回来。
        if (pack != null && frame != null && !awaitingLand && redToMove == ourSideRed) {
            for (int i = 0; i < 90; i++) {
                if (r.sq[i] != 0 || strongSq[i] == 0) continue;
                float[] v = Scanner.cellVector(frame, shot.getWidth(), shot.getHeight(), boardCoordinates,
                        Board.rank(i), Board.file(i), pack.n,
                        boardCoordinates.cell(Board.rank(i), Board.file(i)));
                if (v != null) pack.addVariant(strongSq[i], v);
            }
            long t = System.currentTimeMillis();
            if (pack.variantCount > 0 && t - lastVariantSave > 10000) {
                lastVariantSave = t;
                final Scanner.ColorPack p = pack;
                final String id = packSkinId;
                new Thread(() -> VariantStore.save(getApplicationContext(), id, p), "variant-save").start();
            }
        }
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] != 0 && r.conf[i] >= 0.90f) strongSq[i] = r.sq[i];
            else if (r.sq[i] != 0 && r.sq[i] != strongSq[i]) strongSq[i] = 0;
        }
        // 目标 App 会把刚走的子高亮，全彩模板可能把它判成空点：轮到我方时用上一帧补全，
        // 免得引擎拿到缺子的局面。等对手/等落地时不能补，否则会把对手的吃子补回来。
        if (!awaitingLand && redToMove == ourSideRed) {
            for (int i = 0; i < 90; i++) if (r.sq[i] == 0 && seen[i] != 0) r.sq[i] = seen[i];
        }
        boolean same = true;
        for (int i = 0; i < 90; i++) if (seen[i] != r.sq[i]) { same = false; break; }
        System.arraycopy(r.sq, 0, seen, 0, 90);
        int seenCount = 0;
        for (int i = 0; i < 90; i++) if (seen[i] != 0) seenCount++;
        bar.setStatus("认出 " + seenCount + " 子" + (r.unsure > 0 ? " · " + r.unsure + " 处待确认" : ""));
        if (!same) bar.setBoard(seen);
        refreshPatches(shot);
        if (awaitingLand && destPatch != null && patches != null && pendingMove > 0) {
            float c = Scanner.corrPublic(destPatch, patches[pendingMove % 90]);
            landChanged = c < 0.90f;
            android.util.Log.d("XQdiag", "land corr=" + c);
        }
        shot.recycle();

        // 连续自动：先确认我方刚才那步真的落地，再等对手；对手那步也要求是合法着法。
        tickAuto();
        maybeAnalyze();
    }

    /** 连续自动的状态机：落子确认 -> 等对手 -> 合法应答检测。 */
    private void tickAuto() {
        if (!autoMove && !analyzeRequested && !awaitingLand && expectedSq == null) return;
        long now = System.currentTimeMillis();
        if (awaitingLand) {
            if (AutoFlow.landed(pendingMove, seen, pendingBefore, landChanged)) {
                awaitingLand = false;
                landRetries = 0;
                tapRejected = 0;
                gestureGeneration++;
                landChanged = false;
                destPatch = null;
                // 预期盘是合法局面，直接当作“已知棋子”，下一帧高亮漏认时就能学变体。
                if (expectedSq != null) System.arraycopy(expectedSq, 0, strongSq, 0, 90);
                else java.util.Arrays.fill(strongSq, 0);
                // 刚走的子常被目标 App 高亮，全彩模板可能漏认；用预期盘补全，避免下一步分析缺子。
                if (expectedSq != null) {
                    System.arraycopy(expectedSq, 0, seen, 0, 90);
                    bar.setBoard(seen);
                }
                redToMove = !ourSideRed;
                lastFen = "";
                bar.setStatus("已走子 · 等待对手");
            } else if (now - lastPlayAt > 2600) {
                if (landRetries < 1 && AutoMoveService.isOn()) {
                    landRetries++;
                    if (dispatch(pendingMove, !lastGestureTap)) {
                        lastPlayAt = now;
                        bar.setStatus("走子未生效，换手势重试");
                    } else {
                        cancelAutomation("目标窗口已切换，走子已停止");
                    }
                } else {
                    awaitingLand = false;
                    expectedSq = null;
                    landChanged = false;
                    destPatch = null;
                    // 第 786 轮：目标 App 拒绝合成触摸时不 endless 重试——累计两次就把自动走子关掉，
                    // 降级成「看盘模式」（只在叠加层给建议，不动目标 App）。
                    tapRejected++;
                    if (tapRejected >= 2 && autoMove) {
                        cancelAutomation("已切换为看盘模式 · 自动走子未生效");
                    } else {
                        bar.setStatus("走子未生效，请手动走一步");
                    }
                }
            }
            return;
        }
        if (expectedSq == null || redToMove == ourSideRed) {
            firstDiffAt = 0;
            return;
        }
        if (java.util.Arrays.equals(seen, expectedSq)) {
            firstDiffAt = 0;
            return;
        }
        if (now - lastPlayAt < 1200) return; // 目标 App 的走子动画窗口
        int[] reply = AutoFlow.matchReply(expectedSq, seen, !ourSideRed, 3);
        if (reply != null) {
            // 高亮圈会让刚走的子漏认；用候选盘补全，下一步分析才不会缺子。
            System.arraycopy(reply, 0, seen, 0, 90);
            bar.setBoard(seen);
            // 候选盘是合法局面：当作已知棋子，下一帧就能把对手刚走的子（带高亮圈）学成变体。
            System.arraycopy(reply, 0, strongSq, 0, 90);
            redToMove = ourSideRed;
            expectedSq = null;
            lastFen = "";
            // 手动「试走」只验证到对手应答为止，不自动拉起引擎。
            analyzeRequested = autoMove;
            firstDiffAt = 0;
        } else if (firstDiffAt == 0) {
            firstDiffAt = now;
            android.util.Log.d("XQdiag", "reply diff=" + diffString(expectedSq, seen));
        } else if (now - firstDiffAt > 8000) {
            cancelAutomation("未确认对手走法 · 请检查棋盘后重新开启自动走子");
            java.util.Arrays.fill(strongSq, 0);
        }
    }

    /** 两个局面的差异，调试用：idx:from->to。 */
    private static String diffString(int[] a, int[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 90; i++) {
            if (a[i] != b[i]) sb.append(i).append(':').append(a[i]).append("->").append(b[i]).append(' ');
        }
        return sb.toString();
    }

    /** 当前识别局面（连同轮次）的棋盘副本。 */
    /**
     * 识别质量闸门：局面残缺时绝不许落子。
     *
     * <p>老的实现只要认出 ≥6 子就放行，而「校准偏了、只认出 9 子」这种局面也能过，
     * 会在目标 App 里走一步莫名其妙的棋。这里要求双方将帅都在且至少 20 子。
     */
    private boolean boardUsable(String why) {
        if (modelFrame) return boardPackage != null && positionProblem(seen) == null;
        // 第 775 轮：boardUsable 比 maybeAnalyze 更早，缺王就是在这里被拒的；
        // 所以救援必须放在这之前，否则「黑将=false」永远救不到。
        if (lastPx != null) {
            Scanner.Result tmp = new Scanner.Result();
            System.arraycopy(seen, 0, tmp.sq, 0, 90);
            tmp.filled = 0;
            for (int i = 0; i < 90; i++) if (tmp.sq[i] != 0) tmp.filled++;
            int rkRes = Scanner.rescueKing(lastPx, lastW, lastH, lattice.oriented(boardFlipped), pack, tmp, Board.K);
            if (rkRes >= 0) { seen[rkRes] = Board.K; act("王格救援：补上红帅 @" + Board.rank(rkRes) + "," + Board.file(rkRes)); }
            int bkRes = Scanner.rescueKing(lastPx, lastW, lastH, lattice.oriented(boardFlipped), pack, tmp, -Board.K);
            if (bkRes >= 0) { seen[bkRes] = -Board.K; act("王格救援：补上黑将 @" + Board.rank(bkRes) + "," + Board.file(bkRes)); }
        }
        // 第 768 轮：认出 >40 子一定是过认（一盘最多 32 子），这时不能用来走子，直接重校准
        int rough = 0;
        for (int i = 0; i < 90; i++) if (seen[i] != 0) rough++;
        // 第 773 轮：过认不再直接拒绝——交给 capPieces/sanitizePlacement 去裁，
        // 否则天天象棋那种 37~50 子乱跳的帧永远走不到引擎那一步
        if (rough > 48) act(why + " 提示：认出 " + rough + " 子偏多，交给裁剪逻辑处理");
        int n = 0;
        boolean redKing = false, blackKing = false;
        for (int i = 0; i < 90; i++) {
            int p = seen[i];
            if (p == 0) continue;
            n++;
            if (p == Board.K) redKing = true;
            else if (p == -Board.K) blackKing = true;
        }
        if (n >= 20 && redKing && blackKing) return true;
        String msg;
        if (!redKing || !blackKing) msg = "识别里缺将帅，不能" + why + "：先校准";
        else msg = "只认出 " + n + " 子，不能" + why + "：先校准或换识别皮肤";
        setStatusOnce(msg);
        act(why + " 被拒：认出 " + n + " 子，红将=" + redKing + " 黑将=" + blackKing);
        return false;
    }

    private Board seenBoard() {
        Board b = new Board();
        System.arraycopy(seen, 0, b.sq, 0, 90);
        b.redToMove = redToMove;
        return b;
    }

    /** 四角逐个做 ±16px 粗搜，取“子数*1000+置信度和”最大的格点阵。 */
    /**
     * 用「墨迹置信度和」把格点量准。
     *
     * <p>两步：先整体平移找大位置（±24 / 步 4），再四角逐个微调（±6 / 步 2）。
     * 为什么要换目标函数：老版本用 colorCore 的 `filled*1000+Σconf`，
     * 而那套 RGB 向量本身分不清棋子（正确棋子相关也只有 0.5），格点会被越调越偏。
     */
    private Lattice refine(Lattice start, int[] buf, int w, int h, Skin skin) {
        if (buf == null) return start;
        // 粗算包：n=12 找大致位置（比识别级 n=16+2x2 超采样快约 7 倍）。
        // n=8 太糙——离线实测它会把峰值从 y0=432 找歪到 404。
        Scanner.InkPack ink = skin != null && skin.inkMode
                ? Scanner.InkPack.fromSkin(skin, 12) : null;
        Scanner.ColorPack pack = ink == null && skin != null
                ? Scanner.ColorPack.fromSkin(skin) : null;
        if (ink == null && pack == null) return start;

        Lattice best = start.copy();
        long bestScore = latticeScore(buf, w, h, best, pack, ink);
        long startScore = bestScore;
        // 1) 只做局部平移 ±20：粗算在偏差很大时会找到伪峰（实测把格点挪到图像外还"认"出 20 子）
        for (int pass = 0; pass < 1; pass++) {
            int range = 20;
            int step = 4;
            for (int dx = -range; dx <= range; dx += step) {
                for (int dy = -range; dy <= range; dy += step) {
                    Lattice c = best.copy();
                    for (int k = 0; k < 4; k++) {
                        c.cx[k] += dx;
                        c.cy[k] += dy;
                    }
                    if (!sane(c, w, h, best)) continue;
                    long s = latticeScore(buf, w, h, c, pack, ink);
                    if (s > bestScore) {
                        bestScore = s;
                        best = c;
                    }
                }
            }
        }
        // 2) 四角微调
        for (int k = 0; k < 4; k++) {
            int bx = 0, by = 0;
            for (int dx = -6; dx <= 6; dx += 2) {
                for (int dy = -6; dy <= 6; dy += 2) {
                    Lattice c = best.copy();
                    c.cx[k] += dx;
                    c.cy[k] += dy;
                    long s = latticeScore(buf, w, h, c, pack, ink);
                    if (s > bestScore) {
                        bestScore = s;
                        bx = dx;
                        by = dy;
                    }
                }
            }
            best.cx[k] += bx;
            best.cy[k] += by;
        }
        // 3) 精算确认：用识别级模板（n=16）在这些候选里挑，避免粗算把峰找歪
        if (skin != null && skin.inkMode) {
            Scanner.InkPack fine = Scanner.InkPack.fromSkin(skin, 16);
            if (fine != null) {
                Lattice pick = best;
                long pickScore = scoreFine(buf, w, h, pick, fine);
                int[][] moves = {{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4},
                                 {4, 4}, {-4, -4}, {8, 0}, {0, 8}, {0, -8}};
                for (int[] mv : moves) {
                    Lattice c = best.copy();
                    for (int k = 0; k < 4; k++) {
                        c.cx[k] += mv[0];
                        c.cy[k] += mv[1];
                    }
                    long sc = scoreFine(buf, w, h, c, fine);
                    if (sc > pickScore) {
                        pickScore = sc;
                        pick = c;
                    }
                }
                best = pick;
                bestScore = pickScore;
            }
        }
        android.util.Log.d("XQdiag", "refine score=" + startScore + "->" + bestScore
                + " lat=" + (int) best.cx[0] + "," + (int) best.cy[0]
                + " " + (int) best.cx[1] + "," + (int) best.cy[1]
                + " " + (int) best.cx[2] + "," + (int) best.cy[2]
                + " " + (int) best.cx[3] + "," + (int) best.cy[3]);
        return best;
    }

    /** 每格取 0.5 格见方的 8x8 颜色向量；落子前后比目标格，像素变了就说明子真的动了。 */
    private void refreshPatches(Bitmap shot) {
        Lattice boardCoordinates = lattice.oriented(boardFlipped);
        int[] buf = Scanner.pixels(shot);
        if (buf == null) return;
        int w = shot.getWidth(), h = shot.getHeight();
        float[][] t = new float[90][];
        for (int i = 0; i < 90; i++) {
            t[i] = Scanner.cellVectorSpan(buf, w, h, boardCoordinates, Board.rank(i), Board.file(i), 8, 0.5f);
        }
        patches = t;
    }

    /**
     * 候选格点的理智检查：四角都在图内、格宽/格高与当前值相差不超过 40%。
     * 粗算评分在偏差很大时会给出伪峰，必须用几何先把离谱的解挡掉。
     */
    private boolean sane(Lattice c, int w, int h, Lattice base) {
        for (int k = 0; k < 4; k++) {
            if (c.cx[k] < -40 || c.cx[k] > w + 40 || c.cy[k] < -40 || c.cy[k] > h + 40) return false;
        }
        float cw = Math.abs(c.cx[1] - c.cx[0]);
        float ch = Math.abs(c.cy[3] - c.cy[0]);
        float bw = Math.abs(base.cx[1] - base.cx[0]);
        float bh = Math.abs(base.cy[3] - base.cy[0]);
        if (bw < 1 || bh < 1) return false;
        return cw > bw * 0.6f && cw < bw * 1.4f && ch > bh * 0.6f && ch < bh * 1.4f;
    }

    /** 精算评分：用识别级模板包（n=16）算同一个 Σ(最佳−次佳)。 */
    private long scoreFine(int[] buf, int w, int h, Lattice l, Scanner.InkPack fine) {
        return Scanner.inkScore(buf, w, h, l, fine);
    }

    private long latticeScore(int[] buf, int w, int h, Lattice l,
                              Scanner.ColorPack pack, Scanner.InkPack ink) {
        if (ink != null) return Scanner.inkScore(buf, w, h, l, ink);
        Scanner.Result r = Scanner.colorCore(buf, w, h, l, pack);
        long s = r.filled * 1000L;
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] != 0) s += (long) (r.conf[i] * 1000);
        }
        return s;
    }

    private void ensureEngine() {
        if (engine != null) return;
        engine = new Engine(this);
        engine.configure(prefs.threads(), prefs.hash(), 3);
        engine.setChaos(prefs.chaosConfig());
        engine.start(this, this);
        bar.setStatus("引擎启动中…");
    }

    /** 识别到局面后，按需让本地引擎算一步；同一局面只算一次。 */
    private void maybeAnalyze() {
        if (!(autoMove || analyzeRequested)) return;
        if (modelFrame && (reliableAt == 0 || positionProblem(seen) != null)) return;
        if (awaitingLand) { act("maybeAnalyze: 等落子确认，跳过"); return; }
        ensureEngine();
        if (engine == null) { act("maybeAnalyze: 引擎为空"); return; }
        if (!engine.isReady()) { act("maybeAnalyze: 引擎未就绪"); return; }
        if (engine.isThinking()) {
            long waited = System.currentTimeMillis() - thinkingSince;
            if (thinkingSince > 0 && waited > 15000) {
                // 第 766 轮：引擎拒收局面后不会回 bestmove，会一直"在算"。15 秒还不回就判被拒，
                // 主动 stop 复位，让下一帧继续（否则整条自动走子会永久卡死）。
                act("maybeAnalyze: 引擎 " + (waited / 1000) + " 秒没回 bestmove，判定局面被拒，复位引擎");
                engine.stop();
                thinkingSince = 0;
                cancelAutomation("引擎响应超时 · 请检查棋盘后重试");
            } else {
                act("maybeAnalyze: 引擎在算，跳过");
            }
            return;
        }
        if (redToMove != ourSideRed) { act("maybeAnalyze: 不是我们走（red=" + redToMove + " our=" + ourSideRed + "）"); return; }
        if (!modelFrame) {
            // 第 748 轮之二：引擎对"棋子种类数量"也有要求（实测报 WHITE has more than 2 knights）。
            // 识别分不清相似棋子时会多出好几个马/炮，这里按"每类上限"裁掉多余的低分格，保证 FEN 合法。
            capPieces(seen);
            sanitizePlacement(seen);
            resolveKingsFacing(seen);

            // 第 748 轮：识别常把几个"士/象"也判成帅（实测 帅=7），一副棋只有一个王——这里先各留一个
            dedupeKing(seen, Board.K);
            dedupeKing(seen, -Board.K);

            // 第 747 轮：先数一遍再发——识别偶发崩坏时会出现 >32 子的假局面，
            // 引擎会回 `Invalid FEN. More than 32 pieces`，然后永不回 bestmove（第 746 轮实证）。
            // 第 772 轮：喂引擎前先做一次王格救援——缺王的局面必定被引擎拒收
            if (lastPx != null) {
                Scanner.Result tmp = new Scanner.Result();
                System.arraycopy(seen, 0, tmp.sq, 0, 90);
                tmp.filled = 0;
                for (int i = 0; i < 90; i++) if (tmp.sq[i] != 0) tmp.filled++;
                int rkRes = Scanner.rescueKing(lastPx, lastW, lastH, lattice.oriented(boardFlipped), pack, tmp, Board.K);
                if (rkRes >= 0) {
                    seen[rkRes] = Board.K;
                    act("王格救援：补上红帅 @" + Board.rank(rkRes) + "," + Board.file(rkRes));
                }
                int bkRes = Scanner.rescueKing(lastPx, lastW, lastH, lattice.oriented(boardFlipped), pack, tmp, -Board.K);
                if (bkRes >= 0) {
                    seen[bkRes] = -Board.K;
                    act("王格救援：补上黑将 @" + Board.rank(bkRes) + "," + Board.file(bkRes));
                }
            }
            int cnt = 0, rk = 0, bk = 0;
            for (int i = 0; i < 90; i++) {
                int p = seen[i];
                if (p == 0) continue;
                cnt++;
                if (p == Board.K) rk++;
                else if (p == -Board.K) bk++;
            }
            // 分析只要求"FEN 合法"（引擎能接受）；真正落子另有 boardUsable 的 ≥20 子门槛
            if (cnt > 32 || cnt < 12 || rk != 1 || bk != 1) {
                act("maybeAnalyze: 局面不合法（子数 " + cnt + " 帅 " + rk + " 将 " + bk + "），跳过这一帧");
                analyzeRequested = false;
                return;
            }
            // 第 765 轮：先在本地把引擎会拒收的规则逐条自检一遍，这样不开 TRACE 也能知道是哪一条
            String problem = positionProblem(seen);
            if (problem != null) {
                act("maybeAnalyze: 局面自检不过 → " + problem + "（子数 " + cnt + "）");
                analyzeRequested = false;
                return;
            }
            act("maybeAnalyze: 开始分析（子数 " + cnt + "）");
        }
        Board b = seenBoard();
        String fen = b.fen();
        if (fen.equals(lastFen)) {
            analyzeRequested = false;
            return;
        }
        lastFen = fen;
        Set<String> legal = new HashSet<>();
        for (int m : b.genMoves(b.redToMove)) {
            if (b.legal(m)) legal.add(Notation.packedToUci(m));
        }
        engine.setChaosContext(ChaosContext.builder()
                .evalCp(0).ply(0).legalMoves(legal).build());
        lastFen = fen;   // 第 777 轮：留着给 onEngineMove 对照，定位"朝向/坐标换算"问题
        engine.stop();
        searchGeneration++;
        engine.analyzeMoves(fen, null, prefs.connectThinkMs());
        thinkingSince = System.currentTimeMillis();
        analyzeRequested = false;
    }

    /** 同一方只保留一个王（其余置空），避免 FEN 里出现 7 个帅。 */
    private static void dedupeKing(int[] sq, int code) {
        boolean kept = false;
        for (int i = 0; i < 90; i++) {
            if (sq[i] != code) continue;
            if (!kept) { kept = true; continue; }
            sq[i] = 0;
        }
    }

    /** 每方各类棋子上限：车马炮象士各 2、兵 5、将 1；多余的按分数裁掉。 */
    private void capPieces(int[] sq) {
        int[] types = {Board.R, Board.N, Board.B, Board.A, Board.C, Board.P, Board.K};
        int[] caps = {2, 2, 2, 2, 2, 5, 1};
        for (int sign = 1; sign >= -1; sign -= 2) {
            for (int t = 0; t < types.length; t++) {
                int code = types[t] * sign;
                int cap = caps[t];
                while (true) {
                    int count = 0, worst = -1;
                    float worstConf = Float.MAX_VALUE;
                    for (int i = 0; i < 90; i++) {
                        if (sq[i] != code) continue;
                        count++;
                        float c = 1f;   // 没有逐格分数时按"后出现的先裁"
                        if (c < worstConf) { worstConf = c; worst = i; }
                    }
                    if (count <= cap || worst < 0) break;
                    sq[worst] = 0;
                }
            }
        }
    }

    /** 士的 5 个斜线点（红在下、黑在上）。 */
    private static boolean legalAdvisor(int rank, int file, boolean red) {
        int r = red ? 9 - rank : rank;   // 归一到"黑方坐标系"
        if (r == 0) return file == 3 || file == 5;
        if (r == 1) return file == 4;
        if (r == 2) return file == 3 || file == 5;
        return false;
    }

    /** 象的 7 个点（自己半场，不能过河）。 */
    private static boolean legalElephant(int rank, int file, boolean red) {
        int r = red ? 9 - rank : rank;
        if (r == 0) return file == 2 || file == 6;
        if (r == 2) return file == 0 || file == 4 || file == 8;
        if (r == 4) return file == 2 || file == 6;
        return false;
    }

    /**
     * 第 748 轮之三：引擎还检查"棋子摆得对不对"（实测报 WHITE advisor(s) on invalid positions）。
     *
     * <p>识别把某个子认成仕/象时，位置往往不合规。这里把明显违规的格子清掉：
     * 将/仕只能待九宫，象只能在自己半场，兵不能退到自己后三行。
     */
    private void sanitizePlacement(int[] sq) {
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0) continue;
            int rank = Board.rank(i), file = Board.file(i);
            boolean red = p > 0;
            int code = red ? p : -p;
            boolean ownHome = red ? rank >= 5 : rank <= 4;   // 自己半场
            boolean palace = file >= 3 && file <= 5 && (red ? rank >= 7 : rank <= 2);
            // 第 754 轮：将/帅不能在九宫外（引擎报 `WHITE king(s) on invalid positions`），
            // 但也不能删（删了就"没有王"）。折中：把它挪到九宫里第一个空位。
            if (code == Board.K) {
                if (!palace) {
                    int target = -1;
                    for (int r = red ? 7 : 0; r <= (red ? 9 : 2) && target < 0; r++) {
                        for (int f = 3; f <= 5; f++) {
                            int j = r * 9 + f;
                            if (sq[j] == 0) { target = j; break; }
                        }
                    }
                    if (target >= 0) {
                        sq[target] = p;
                        sq[i] = 0;
                        kingMoved++;
                    } else {
                        sq[i] = 0;
                    }
                }
                continue;
            }
            // 第 753 轮：士/象的落点在这套棋里是固定的（引擎也按这个校验，之前报过
            // `WHITE advisor(s) on invalid positions` 与 `WHITE bishop(s) on invalid positions`）
            if (code == Board.A) {
                if (!legalAdvisor(rank, file, red)) sq[i] = 0;
            } else if (code == Board.B) {
                if (!legalElephant(rank, file, red)) sq[i] = 0;
            } else if (code == Board.P) {
                boolean behind = red ? rank >= 7 : rank <= 2;  // 兵退到自己后三行＝不合法
                if (behind) sq[i] = 0;
            }
        }
    }

    /**
     * 第 754 轮之二：将帅不能在同一直线上"照面"（引擎报 `King can be captured`）。
     *
     * <p>识别把红帅挪进九宫后可能正好与黑将同列，这里把红帅挪到九宫里的另一格。
     */
    private void resolveKingsFacing(int[] sq) {
        int rk = -1, bk = -1;
        for (int i = 0; i < 90; i++) {
            if (sq[i] == Board.K) rk = i;
            else if (sq[i] == -Board.K) bk = i;
        }
        if (rk < 0 || bk < 0) return;
        int rf = Board.file(rk), bf = Board.file(bk);
        if (rf != bf) return;
        boolean blocked = false;
        int lo = Math.min(Board.rank(rk), Board.rank(bk)) + 1;
        int hi = Math.max(Board.rank(rk), Board.rank(bk));
        for (int r = lo; r < hi; r++) {
            if (sq[r * 9 + rf] != 0) { blocked = true; break; }
        }
        if (blocked) return;
        for (int f = 3; f <= 5; f++) {
            if (f == rf) continue;
            int j = 9 * 9 + f;
            if (sq[j] == 0) {
                sq[j] = Board.K;
                sq[rk] = 0;
                return;
            }
        }
    }

    /**
     * 本地自检：把引擎要求的合法性规则逐条验一遍，返回第一处问题（没问题返回 null）。
     *
     * <p>引擎拒收时只会回一句 `CRITICAL ERROR`，而且从此不再回 `bestmove`；
     * 在本地先验一遍，就能在不支持 TRACE 的场合也定位到具体规则。
     */
    /** 王位置先验打分：黑将在 rank0/1 加分、红帅在 rank9/8 加分；位置离谱则扣分。 */
    /** 数一数这一帧里有几个将/帅（0~2）。 */
    /**
     * 把一盘"过认"的局面裁成合法局面（第 791 轮）：每方 车马炮象士各 2、兵 5、将 1，
     * 并将/帅固定到九宫中线。用于给"基线盘面"兜底，避免把 80 子的盘直接沿用。
     */
    private static int[] clampToLegal(int[] src) {
        int[] out2 = new int[90];
        int[] cap = new int[8];
        cap[Board.R] = 2; cap[Board.N] = 2; cap[Board.C] = 2; cap[Board.B] = 2;
        cap[Board.A] = 2; cap[Board.P] = 5; cap[Board.K] = 1;
        for (int i = 0; i < 90; i++) {
            int p = src[i];
            if (p == 0) continue;
            int code = Math.abs(p);
            if (code >= cap.length) continue;
            if (cap[code] <= 0) continue;
            cap[code]--;
            out2[i] = p;
        }
        // 将/帅归位到中线
        for (int i = 0; i < 90; i++) if (out2[i] == Board.K || out2[i] == -Board.K) out2[i] = 0;
        out2[9 * 9 + 4] = Board.K;
        out2[0 * 9 + 4] = -Board.K;
        return out2;
    }
    /** 数棋盘上的子数。 */
    private static int countPieces(int[] sq) {
        int n = 0;
        for (int i = 0; i < 90; i++) if (sq[i] != 0) n++;
        return n;
    }
    /** 局面里是否有某个棋子。 */
    private static boolean hasPiece(int[] sq, int code) {
        for (int i = 0; i < 90; i++) if (sq[i] == code) return true;
        return false;
    }
    private static int countKings(int[] sq) {
        int k = 0;
        for (int i = 0; i < 90; i++) if (sq[i] == Board.K || sq[i] == -Board.K) k++;
        return k;
    }
    private static int kingPosBonus(Scanner.Result r) {
        if (r == null) return -100;
        int bonus = 0;
        boolean sawRed = false, sawBlack = false;
        for (int i = 0; i < 90; i++) {
            int p = r.sq[i];
            if (p == Board.K) { sawRed = true; bonus += Board.rank(i) >= 8 ? 60 : -40; }
            else if (p == -Board.K) { sawBlack = true; bonus += Board.rank(i) <= 1 ? 60 : -40; }
        }
        if (!sawRed) bonus -= 30;
        if (!sawBlack) bonus -= 30;
        return bonus;
    }

    private static String positionProblem(int[] sq) {
        int rk = -1, bk = -1;
        for (int i = 0; i < 90; i++) {
            if (sq[i] == Board.K) rk = i;
            else if (sq[i] == -Board.K) bk = i;
        }
        if (rk < 0) return "没有红帅";
        if (bk < 0) return "没有黑将";
        int rkRank = Board.rank(rk), rkFile = Board.file(rk);
        int bkRank = Board.rank(bk), bkFile = Board.file(bk);
        if (!(rkFile >= 3 && rkFile <= 5 && rkRank >= 7)) return "红帅不在九宫";
        if (!(bkFile >= 3 && bkFile <= 5 && bkRank <= 2)) return "黑将不在九宫";
        if (rkFile == bkFile) {
            boolean blocked = false;
            for (int r = bkRank + 1; r < rkRank; r++) {
                if (sq[r * 9 + rkFile] != 0) { blocked = true; break; }
            }
            if (!blocked) return "将帅照面";
        }
        int[] caps = new int[8];
        for (int i = 0; i < 90; i++) {
            int p = sq[i];
            if (p == 0) continue;
            int code = p > 0 ? p : -p;
            if (code >= 0 && code < caps.length) caps[code]++;
        }
        if (caps[Board.R] > 4 || caps[Board.N] > 4 || caps[Board.C] > 4 || caps[Board.B] > 4
                || caps[Board.A] > 4 || caps[Board.P] > 10) return "某类棋子超过两副";
        return null;
    }


    /** 第 806 轮：把当前局面的引擎多候选按 **UCI** 打进日志，供宿主机与库条目按 UCI 严格对照。 */
    public void dumpEngine(int topK, int movetimeMs) {
        dumpEngine(topK, movetimeMs, null);
    }

    /** 第 808 轮：允许直接传 FEN——识别不出局面时也能验证引擎书目，宿主机因此可复现。 */
    public void dumpEngine(int topK, int movetimeMs, String fenIn) {
        Board b = seenBoard();
        String fen = (fenIn != null && fenIn.trim().length() > 10) ? fenIn.trim()
                : (b == null ? null : b.fen());
        if (fen == null) { act("dump_engine：没有局面"); return; }
        dumpTopK = Math.max(1, Math.min(8, topK));
        dumpMovetime = Math.max(500, movetimeMs);
        dumpFen = fen;
        dumpLines = new java.util.ArrayList<>();
        dumping = true;
        pendingDump = true;
        act("dump_engine 请求：topK=" + dumpTopK + " movetime=" + dumpMovetime);
        ensureEngine();                 // 引擎没起就先起；起来后会回调 onReady
        startDumpIfReady();             // 已经就绪的话立刻搜
    }

    /** 引擎就绪且有待执行的 dump 时，真正开始搜索。 */
    private void startDumpIfReady() {
        if (!pendingDump || engine == null) return;
        pendingDump = false;
        act("dump_engine 开始：topK=" + dumpTopK + " movetime=" + dumpMovetime);
        engine.analyzeTop(dumpFen, dumpMovetime, 0, dumpTopK);
    }

    /** dump_engine 收尾：把收集到的候选按分数排序打印。 */
    private void finishDump(String fen) {
        dumping = false;
        java.util.List<Engine.Line> lines = dumpLines;
        dumpLines = null;
        act("ENGDUMP fen=" + fen + " lines=" + (lines == null ? 0 : lines.size()));
        if (lines == null) return;
        lines.sort((x, y) -> Float.compare(y.score, x.score));
        java.util.Set<String> seen = new java.util.HashSet<>();
        int n = 0;
        for (Engine.Line l : lines) {
            if (l.pv == null || l.pv.isEmpty()) continue;
            String uci = l.pv.get(0);
            if (!seen.add(uci)) continue;
            if (n++ >= dumpTopK) break;
            act("ENGDUMP uci=" + uci + " score=" + (l.score / 500f) + " depth=" + l.depth);
        }
    }

    private void onEngineMove(String move) {
        act("引擎着法 uci=" + move + " fen=" + lastFen);
        // 第 787 轮：把建议着法画到悬浮层的迷你棋盘上（看盘模式的核心显示）
        int sug = hsh.ou.zz.Notation.uciToPacked(move);
        if (sug > 0 && bar != null) {
            bar.showBoard(seen);                       // 看盘模式：展开迷你棋盘
            bar.setSuggestion(sug / 90, sug % 90);     // 画建议箭头
            bar.setStatus("建议 " + move);
        }
        act("onEngineMove: " + move + " auto=" + autoMove + " red=" + redToMove + " our=" + ourSideRed);
        if (paused || stopping || awaitingLand) return;
        lastSuggest = move;
        int packed = Notation.uciToPacked(move);
        Board b = seenBoard();
        if (packed <= 0 || !b.legal(packed)) {
            bar.setStatus("引擎着法不合法：" + move);
            return;
        }
        if (autoMove && redToMove == ourSideRed) {
            if (!b.fen().equals(lastFen)) return;
            if (!beginMove(packed, b, "已发出 " + move + " · 等待确认")) {
                cancelAutomation("目标棋盘已切换或手势未发出");
            }
        } else {
            bar.setStatus("建议 " + move + "（点「走子」执行）");
        }
    }

    // ---------- Engine.Listener（reader 线程 -> ui） ----------

    @Override public void onInfo(Engine.Line line) {
        if (dumping && line != null) dumpLines.add(line);   // 第 806 轮：dump_engine 收集
        int generation = searchGeneration;
        ui.post(() -> {
            if (!stopping && generation == searchGeneration) {
                bar.setStatus("引擎 " + line.text() + (autoMove ? " · 自动" : " · 建议"));
            }
        });
    }

    @Override public void onBestMove(String move, String ponder) {
        if (dumping) finishDump(lastFen);                    // 第 806 轮：dump_engine 收尾
        int generation = searchGeneration;
        ui.post(() -> {
            if (!stopping && generation == searchGeneration) onEngineMove(move);
        });
    }

    @Override public void onError(String msg) {
        ui.post(() -> { if (!stopping) bar.setStatus(msg); });
    }

    @Override public void onReady() {
        startDumpIfReady();   // 第 807 轮：引擎就绪后补发 dump 搜索
        ui.post(() -> {
            if (stopping) return;
            bar.setStatus("引擎就绪 · 点「走子」");
            if (autoMove || analyzeRequested) maybeAnalyze();
        });
    }

    /** 调试：不经过引擎，直接走当前识别局面的第一个合法着法，验证目标 App 手势链路。 */
    private void onTestMove() {
        android.util.Log.d("XQdiag", "testMove a11y=" + AutoMoveService.isOn()
                + " red=" + redToMove + " our=" + ourSideRed);
        if (!AutoMoveService.isOn()) {
            bar.setStatus("先开启无障碍模式");
            return;
        }
        if (!pinRecognizedTarget() || !boardUsable("试走") || awaitingLand) return;
        if (AutoFlow.looksLikeOpening(seen, new Board().sq)) redToMove = true;
        if (redToMove != ourSideRed) {
            bar.setStatus("还没轮到我方");
            return;
        }
        Board b = seenBoard();
        for (int mv : b.genMoves(b.redToMove)) {
            if (!b.legal(mv)) continue;
            android.util.Log.d("XQdiag", "testMove pick=" + Notation.packedToUci(mv));
            if (!beginMove(mv, b, "试走 " + Notation.packedToUci(mv) + " · 等待确认")) {
                bar.setStatus("手势未发出，请保持目标棋盘在前台");
            }
            return;
        }
        bar.setStatus("没找到可走的着法");
    }

    /** 当前识别皮肤已学到的“高亮变体”数量。 */
    public int variantCount() {
        return pack == null ? 0 : pack.variantCount;
    }

    /** 清空当前皮肤的高亮变体（内存 + 磁盘），之后会按需重新学。 */
    public void clearVariants() {
        if (pack != null) pack.variantCount = 0;
        VariantStore.clear(this, packSkinId);
        android.util.Log.d("XQdiag", "variants cleared skin=" + packSkinId);
    }

    private boolean beginMove(int packed, Board after, String message) {
        if (!dispatch(packed, "tap".equals(prefs.connectGesture()))) return false;
        after.make(packed);
        expectedSq = after.sq.clone();
        pendingBefore = seen.clone();
        pendingMove = packed;
        awaitingLand = true;
        landRetries = 0;
        lastPlayAt = System.currentTimeMillis();
        lastFen = "";
        bar.setStatus(message);
        return true;
    }

    private boolean freshBoard() {
        return boardPackage != null && android.os.SystemClock.elapsedRealtime() - reliableAt <= 3100;
    }

    private boolean gestureAllowed(String target, int generation) {
        return !stopping && !paused && projection != null && generation == gestureGeneration
                && freshBoard() && target != null && target.equals(boardPackage)
                && target.equals(AutoMoveService.activePackage());
    }

    /** Before each retry, remove the overlay and recheck the original target window. */
    private boolean dispatch(int packed, boolean tap) {
        String target = gesturePackage;
        int generation = ++gestureGeneration;
        if (!gestureAllowed(target, generation)) return false;
        lastGestureTap = tap;
        int from = packed / 90, to = packed % 90;
        destPatch = patches == null ? null : patches[to];
        landChanged = false;
        float[] a = new float[2], b = new float[2];
        Lattice boardCoordinates = lattice.oriented(boardFlipped);
        boardCoordinates.point(Board.rank(from), Board.file(from), a);
        boardCoordinates.point(Board.rank(to), Board.file(to), b);
        bar.detach(wm);
        ui.postDelayed(() -> {
            if (!stopping) bar.attach(wm);
        }, 650);
        if (!gestureAllowed(target, generation)) return false;
        boolean sent = tap
                ? AutoMoveService.tapMove(a[0], a[1], b[0], b[1], () -> gestureAllowed(target, generation))
                : AutoMoveService.swipe(a[0], a[1], b[0], b[1], 160);
        if (sent) lastSuggest = Notation.packedToUci(packed);
        return sent;
    }

    private void stop(boolean removeUi) {
        if (stopping) return;
        stopping = true;
        cancelAutomation(null);
        ui.removeCallbacksAndMessages(null);
        loop = null;
        if (removeUi && bar != null) bar.detach(wm);
        if (display != null) display.release();
        if (reader != null) reader.close();
        MediaProjection session = projection;
        projection = null;
        display = null;
        reader = null;
        if (session != null) session.stop();
        stopSelf();
    }

    @Override public void onDestroy() {
        // 第 713 轮：被系统杀掉时留一条，方便事后确认"是不是被后台清理带走的"
        act("ConnectService onDestroy（被停止）");
        if (pack != null && !packSkinId.isEmpty()) {
            final Scanner.ColorPack p = pack;
            final String id = packSkinId;
            new Thread(() -> VariantStore.save(getApplicationContext(), id, p), "variant-save").start();
        }
        try {
            unregisterReceiver(testRx);
        } catch (Exception ignore) {
        }
        stop(true);
        if (engine != null) engine.quit();
        if (detectorHandler != null) {
            detectorHandler.post(() -> {
                try {
                    if (detector != null) detector.close();
                } catch (Exception error) {
                    android.util.Log.w("XQdiag", "ONNX close failed", error);
                }
            });
            detectorThread.quitSafely();
        }
        instance = null;
        super.onDestroy();
    }

    /** 悬浮条用到的皮肤缓存：连线识别只用一套当前皮肤模板。 */
    public static final class SkinPack {
        private final java.util.List<hsh.ou.zz.Skin> all = new java.util.ArrayList<>();

        SkinPack(Context c) {
            all.addAll(hsh.ou.zz.Skin.loadAll(c));
        }

        /** 按设置里的皮肤 id 取模板；找不到就退回第一套。 */
        public hsh.ou.zz.Skin current(String id) {
            if (all.isEmpty()) return null;
            for (hsh.ou.zz.Skin s : all) {
                if (s.id.equals(id)) return s;
            }
            return all.get(0);
        }

        public int count() { return all.size(); }
    }
}
