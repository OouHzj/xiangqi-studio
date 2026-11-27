package hsh.ou.zz;

import com.xiangqi.studio.shared.uci.UciInfo;

import android.content.Context;

import com.xiangqi.studio.shared.chaos.Candidate;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosMovePicker;
import com.xiangqi.studio.shared.uci.MultiPvCollector;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** 皮卡鱼 UCI 子进程封装：asset 解包到 files 目录后以子进程运行，纯本地、无网络。 */
public class Engine {
    /**
     * 搜索回调。
     *
     * <p><b>线程约定</b>：这些方法可能来自搜索线程（`xq-search`）、引擎读线程或 `chaos-guard`
     * 定时器线程，**不是主线程**。实现方要碰 View 必须自己 `Handler.post`——
     * 第 139 轮就是因为直接在 `onInfo()` 里改 TextView 崩了
     * （`CalledFromWrongThreadException`）。
     */
    /**
     * 引擎回调。
     *
     * <p><b>四个回调都不在主线程</b>（xq-search / 读线程 / chaos-guard 定时器）。
     * 碰任何 View 之前必须 {@code ui.post(...)}——第 139 轮与第 278 轮各崩过一次
     * （CalledFromWrongThreadException）。第 279 轮已逐个核对：四个回调的 UI 操作都在 post 里。
     */
    public interface Listener {
        void onInfo(Line line);

        void onBestMove(String move, String ponder);

        void onError(String msg);

        void onReady();
    }

    /** 一条 info 输出。mate != 0 时 score 是以步数计的杀。 */
    public static final class Line {
        public int depth;
        public int seldepth;
        public int score;
        public boolean mate;
        public float scale = 100f;   // 显示用：1 分 = scale cp（第 675 轮）
        public int multipv = 1;
        public long nodes;
        public long nps;
        /** 置换命中率（0..100）；-1 = 引擎没报。 */
        public int ttPercent = -1;
        public List<String> pv = new ArrayList<>();

        public String text() {
            if (mate) return (score > 0 ? "+" : "-") + Math.abs(score) + "步杀";
            return (score >= 0 ? "+" : "") + String.format(java.util.Locale.US, "%.2f", score / scale);
        }
    }

    private Process proc;
    private OutputStream in;
    Listener listener;
    private volatile boolean closed;
    volatile boolean ready;
    private volatile boolean thinking;
    // UCI does not tag output with a search ID. Wait for the old bestmove before sending another go.
    private boolean draining;
    private Runnable nextSearch;
    /** 皮卡鱼起不来时切到内置 Java 引擎；切换后所有 UCI 命令都走 fallback。 */
    private volatile boolean javaMode;
    private JavaUci fallback;
    final File dir;
    final File bin;
    final File nnue;
    final boolean nativeEngine;
    final PikafishBuild build;
    private volatile String nativeIdentity;

    /**
     * 1 个"分"等于多少 cp。皮卡鱼 NNUE 的 cp 刻度远大于"1 兵=100"：
     * 实测"红缺一车"给 −4677，按一车 ≈ 9 分反推 ≈520，取整 500（第 675 轮）。
     * 纯 Java 引擎沿用 100。
     */
    private static final float NATIVE_CP_PER_POINT = 500f;

    float cpPerPoint() { return javaMode || bin == null ? 100f : NATIVE_CP_PER_POINT; }

    private int threads = 2;
    private int hash = 64;
    private int multiPv = 3;

    /** 共享层：最后一轮 MultiPV 候选 + 乱走选择器。 */
    private final MultiPvCollector multiPvLines = new MultiPvCollector();
    private final ChaosMovePicker chaosPicker = new ChaosMovePicker(null);

    /** 两段式：主搜索 MultiPV=1，短搜索 MultiPV=topK 只求第二/第三。 */
    private enum Phase { MAIN, SECONDARY, GUARD }
    private volatile Phase phase = Phase.MAIN;
    /** 第 1186 轮：诊断用配额（每次 analyzeTop 重置）。 */
    private volatile int dbgInfoLeft = 0;
    private boolean twoPhase;
    private String currentFen;
    private List<String> currentMoves = new ArrayList<>();
    private int currentMovetime;
    private String mainBest;
    private String mainPonder;
    private int mainScore;
    private int mainMate;
    private int mainDepth;

    private volatile String guardChosen;
    private volatile String guardBest;
    private volatile String guardPonder;
    private volatile int guardMainScore;
    private volatile int guardScore;
    private volatile int guardMate;
    private volatile boolean guardHasScore;
    private ScheduledExecutorService guardTimer;
    private ScheduledFuture<?> guardFuture;
    private ScheduledFuture<?> drainFuture;
    private long guardGeneration;
    private long drainGeneration;
    private static final int GUARD_THRESHOLD_CP = 60;

    /** 调试开关：`adb shell setprop log.tag.XQ DEBUG` 后重启 App 生效（宿主机测试里恒为 false）。 */
    static boolean TRACE = false;

    static void tr(String s) {
        if (TRACE) android.util.Log.d("XQ", s);
    }

    public Engine(Context ctx) {
        // 两级开关：系统属性（log.tag.XQ=DEBUG）或应用内设置（设置 → 引擎日志）
        TRACE = android.util.Log.isLoggable("XQ", android.util.Log.DEBUG) || new Prefs(ctx).trace();
        dir = ctx.getFilesDir();
        // Android 10+ 禁止执行 app 私有目录里的文件；把引擎作为 lib*.so 打包，
        // 从 nativeLibraryDir 执行（extractNativeLibs=true）。老包/模拟器回退到 files。
        Prefs prefs = new Prefs(ctx);
        build = prefs.pikafishBuild();
        String libDir = ctx.getApplicationInfo().nativeLibraryDir;
        File nativeLib = libDir == null ? null : new File(libDir, build.library);
        // x86 模拟器跑 arm64 皮卡鱼会反复 native crash（tombstone 里是 houdini64 + libpikafish.so），
        // 这里按 ABI 直接跳过，改用纯 Java 引擎。
        // 用户可在设置里选「仅内置」——用于对比棋力，或避开厂商 ROM 上的执行限制
        boolean forcedJava = prefs.engineChoice() == 1;
        boolean allowNative = !forcedJava && AbiGate.nativeAllowed(android.os.Build.SUPPORTED_ABIS);
        if (!allowNative) {
            // x86 宿主上不启动任何外部二进制：files 目录里那份 arm64 pikafish 同样会崩
            bin = null;
            nativeEngine = false;
        } else if (nativeLib != null && nativeLib.isFile()) {
            bin = nativeLib;
            nativeEngine = true;
        } else {
            bin = build == PikafishBuild.DEFAULT ? new File(dir, "pikafish") : null;
            nativeEngine = false;
        }
        nnue = new File(dir, build.network);
    }

    Engine(File dataDir) {
        dir = dataDir;
        build = PikafishBuild.DEFAULT;
        bin = null;
        nnue = new File(dir, build.network);
        nativeEngine = false;
    }

    static synchronized void copyAsset(Context ctx, String name, File dst) throws Exception {
        long expected;
        try (android.content.res.AssetFileDescriptor asset = ctx.getAssets().openFd(name)) {
            expected = asset.getLength();
        }
        if (dst.isFile() && dst.length() == expected) return;
        android.util.AtomicFile cache = new android.util.AtomicFile(dst);
        try (InputStream source = ctx.getAssets().open(name)) {
            FileOutputStream output = cache.startWrite();
            try {
                byte[] buffer = new byte[64 * 1024];
                long total = 0;
                int n;
                while ((n = source.read(buffer)) != -1) {
                    output.write(buffer, 0, n);
                    total += n;
                }
                if (total != expected) throw new java.io.IOException("引擎资源大小不符：" + name);
                output.getFD().sync();
                cache.finishWrite(output);
            } catch (Exception e) {
                cache.failWrite(output);
                throw e;
            }
        }
        if (dst.length() != expected) throw new java.io.IOException("引擎资源未写入：" + name);
    }

    public synchronized void start(Context ctx, Listener l) {
        if (closed) return;
        listener = l;
        Thread t = new Thread(new EngineStarter(this, ctx.getApplicationContext()), "engine-start");
        t.setDaemon(true);
        t.start();
    }

    boolean isClosed() { return closed; }

    public void configure(int threads, int hash, int multiPv) {
        this.threads = Math.max(1, threads);
        this.hash = Math.max(16, hash);
        this.multiPv = Math.max(1, multiPv);
        if (ready) {
            send("setoption name Threads value " + this.threads);
            send("setoption name Hash value " + this.hash);
            send("setoption name MultiPV value " + this.multiPv);
            send("isready");
        }
    }

    /** 开启/关闭乱走棋；开启时 MultiPV 至少 3。 */
    public void setChaos(ChaosConfig config) {
        chaosPicker.setConfig(config);
        int target = config != null && config.enabled() ? Math.max(3, config.topK()) : 3;
        configure(threads, hash, target);
    }

    public void setChaosContext(ChaosContext context) {
        chaosPicker.setContext(context);
    }

    public ChaosMovePicker getChaosPicker() {
        return chaosPicker;
    }

    synchronized boolean attachNative(Process process) {
        if (closed || javaMode) {
            process.destroy();
            return false;
        }
        proc = process;
        in = process.getOutputStream();
        send("uci");
        return true;
    }

    void readLoop(Process process) {
        try (BufferedReader output = new BufferedReader(new InputStreamReader(
                process.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = output.readLine()) != null) handleNativeLine(process, line);
        } catch (java.io.IOException e) {
            tr("Pikafish stream ended: " + e);
        } finally {
            synchronized (this) {
                if (!closed && !javaMode && process == proc) activateJavaUci("皮卡鱼进程已退出");
            }
        }
    }

    synchronized void handleNativeLine(Process process, String line) {
        if (closed || javaMode || process != proc) return;
        if (line.startsWith("info") && line.contains("multipv") && dbgInfoLeft > 0) {
            dbgInfoLeft--;
            android.util.Log.i("XQdiag", "uci " + (line.length() > 90 ? line.substring(0, 90) : line));
        }
        handleLine(line);
    }

    synchronized void handleJavaLine(JavaUci source, String line) {
        if (!closed && javaMode && source == fallback) handleLine(line);
    }

    /** Discard the old Java search and start with a fresh command receiver. */
    public synchronized void restartJavaUci() {
        if (closed || !javaMode) return;
        resetSearch();
        if (fallback != null) fallback.onCommand("stop");
        fallback = new JavaUci(this);
        send("setoption name MultiPV value " + multiPv);
        send("isready");
    }

    /** Parse output only after the source has been checked. */
    private void handleLine(String line) {
        tr("<= " + line);
        if (line.startsWith("id name ")) {
            nativeIdentity = line.substring("id name ".length()).trim();
        } else if (line.startsWith("uciok")) {
            if (nativeIdentity != null && !nativeIdentity.contains(build.version)) {
                activateJavaUci("皮卡鱼版本不匹配：" + nativeIdentity);
                return;
            }
            send("setoption name EvalFile value " + nnue.getAbsolutePath());
            send("setoption name Threads value " + threads);
            send("setoption name Hash value " + hash);
            send("setoption name MultiPV value " + multiPv);
            send("setoption name Use NNUE value true");
            send("isready");
        } else if (line.startsWith("readyok")) {
            ready = true;
            if (listener != null) listener.onReady();
        } else if (line.startsWith("info")) {
            if (draining || !thinking) return;
            UciInfo info = UciInfo.parse(line);
            if (phase == Phase.GUARD) {
                Line g = fromInfo(info);
                if (g.mate) {
                    guardMate = g.score;
                    guardHasScore = true;
                } else if (info.hasScore()) {
                    guardScore = g.score;
                    guardHasScore = true;
                }
                return;
            }
            multiPvLines.accept(info);
            if (info.hasScore() && !info.pv().isEmpty()) {
                Line parsed = fromInfo(info);
                parsed.scale = cpPerPoint();
                lastNodes = parsed.nodes;
                if (listener != null) listener.onInfo(parsed);
            }
        } else if (line.startsWith("bestmove")) {
            if (draining) {
                draining = false;
                cancelDrainTimeout();
                Runnable next = nextSearch;
                nextSearch = null;
                if (next != null) next.run();
                return;
            }
            if (!thinking) return;
            thinking = false;
            long spent = System.currentTimeMillis() - phaseStartMs;
            if (phase == Phase.SECONDARY) secondMs = spent; else mainMs = spent;
            phaseStartMs = System.currentTimeMillis();
            String[] p = line.split("\\s+");
            String best = p.length > 1 ? p[1] : "";
            String ponder = p.length > 3 ? p[3] : "";
            if (phase == Phase.GUARD) {
                String move = finishGuard();
                if (move != null && listener != null) listener.onBestMove(move, guardPonder);
                return;
            }
            if (twoPhase && chaosPicker.enabled() && best.length() == 4) {
                if (phase == Phase.SECONDARY) {
                    phase = Phase.MAIN;
                    String chosen = finishSecondary();
                    if (chosen != null && listener != null) listener.onBestMove(chosen, mainPonder);
                    return;
                }
                mainBest = best;
                mainPonder = ponder;
                List<Candidate> cands = multiPvLines.candidates();
                if (!cands.isEmpty()) {
                    Candidate c = cands.get(0);
                    mainScore = c.scoreCp();
                    mainMate = c.mateIn();
                    mainDepth = c.depth();
                } else {
                    mainScore = 0;
                    mainMate = 0;
                    mainDepth = 0;
                }
                startSecondary();
                return;
            }
            String chosen = chaosPicker.pick(multiPvLines.candidates(), best);
            if (listener != null) {
                listener.onBestMove(chosen, ponder);
            }
        }
    }

    /**
     * 切到内置纯 Java 引擎。用于 arm64 皮卡鱼二进制在本机执行不了的情况
     * （典型：x86_64 模拟器上 exec arm64 静态 ELF 直接 SIGSEGV）。
     * 切换后 UCI 命令全部交给 JavaUci，输出仍走 handleLine，上层无感。
     */
    synchronized void activateJavaUci(String why) {
        if (closed || javaMode) return;
        Runnable next = nextSearch;
        resetSearch();
        javaMode = true;
        closeNative();
        fallback = new JavaUci(this);
        send("setoption name MultiPV value " + multiPv);
        if (why != null && listener != null) {
            listener.onError(why + "，已切换到内置引擎（纯本地计算，无需联网）");
        }
        send("isready");
        if (next != null) next.run();
    }

    private void closeNative() {
        Process previous = proc;
        proc = null;
        in = null;
        if (previous != null) previous.destroy();
    }

    boolean isJavaMode() { return javaMode; }

    String displayName() {
        return javaMode ? "内置 Java" : build.label();
    }

    String nativeIdentity() { return nativeIdentity; }

    public static Line parse(String info) {
        return fromInfo(UciInfo.parse(info));
    }

    private static Line fromInfo(UciInfo info) {
        Line line = new Line();
        if (info == null) return line;
        line.depth = info.depth();
        line.seldepth = info.seldepth();
        line.multipv = info.multipv();
        line.mate = info.isMate();
        line.score = line.mate ? info.mateIn() : info.scoreCp();
        line.nodes = info.nodes();
        line.nps = info.nps();
        line.ttPercent = info.ttPercent();
        line.pv.addAll(info.pv());
        return line;
    }

    public boolean isReady() { return ready; }

    public boolean isThinking() { return thinking; }
    /** 当前这一阶段已经跑了多久（毫秒）。 */
    public long elapsedMs() {
        return System.currentTimeMillis() - phaseStartMs;
    }

    /** 分阶段耗时文字：主 1.2s / 主 1.2s · 次 0.8s；没有数据返回空串。 */
    /** 二次候选已耗时（0 = 还在主搜索）。 */
    public long secondPhaseMs() { return secondMs; }

    public String phaseText() {
        return PhaseText.of(mainMs, secondMs);
    }

    /** 最近一条 info 的节点数（0 = 还没有）；给"是否重复分析"的判断用。 */
    public long lastNodes() { return lastNodes; }

    private volatile long lastNodes;
    /** 分阶段耗时（毫秒）：主搜索 / 二次候选。 */
    private volatile long mainMs, secondMs;
    private long phaseStartMs = System.currentTimeMillis();

    public synchronized void send(String cmd) {
        if (closed) return;
        tr("=> " + cmd);
        if (javaMode) {
            JavaUci f = fallback;
            if (f != null) f.onCommand(cmd);
            return;
        }
        try {
            if (in == null) return;
            in.write((cmd + "\n").getBytes("UTF-8"));
            in.flush();
        } catch (Exception ignored) {
        }
    }

    /**
     * 同时给「时长上限」和「深度上限」，谁先到就停（`go movetime X depth D`）。
     *
     * <p>外部引擎（皮卡鱼）算得动 20+ 层：纯按深度会跑几十秒，纯按时长又浪费它的深度能力；
     * UCI 允许两个约束并存，取先满足者。`movetimeMs<=0` 表示不限时长，`maxDepth<=0` 表示不限深度。
     *
     * <p>**必须重置 `mainMs/secondMs/phaseStartMs`**——第 2 轮真机发现「主 23.2s」就是这里没重置，
     * 计时从进程启动一直累加。
     */
    public void analyzeLimit(String fen, int movetimeMs, int maxDepth) {
        submitSearch(() -> startLimit(fen, movetimeMs, maxDepth));
    }

    private void startLimit(String fen, int movetimeMs, int maxDepth) {
        mainMs = 0;
        secondMs = 0;
        phaseStartMs = System.currentTimeMillis();
        cancelGuardTimeout();
        twoPhase = false;
        phase = Phase.MAIN;
        thinking = true;
        multiPvLines.reset();
        setMultiPvInternal(3);
        send("position fen " + fen);
        StringBuilder go = new StringBuilder("go");
        if (movetimeMs > 0) go.append(" movetime ").append(movetimeMs);
        if (maxDepth > 0) go.append(" depth ").append(maxDepth);
        tr("analyzeLimit " + go);
        send(go.toString());
    }

    /**
     * 训练/补库用：直搜 {@code topK} 条主变，不走两段式（第 578 轮）。
     *
     * <p>两段式分析固定只回 3 条（主搜 1 + 短搜 2），补库想一次拿 4–6 条时
     * 必须先 {@code setoption name MultiPV value topK}，再单段 go。
     */
    public void analyzeTop(String fen, int movetimeMs, int maxDepth, int topK) {
        submitSearch(() -> startTop(fen, movetimeMs, maxDepth, topK));
    }

    private void startTop(String fen, int movetimeMs, int maxDepth, int topK) {
        mainMs = 0;
        secondMs = 0;
        phaseStartMs = System.currentTimeMillis();
        cancelGuardTimeout();
        twoPhase = false;
        phase = Phase.MAIN;
        thinking = true;
        multiPvLines.reset();
        dbgInfoLeft = 8;   // 第 1186 轮：这次搜索把前 8 条带 multipv 的 info 打到日志
        setMultiPvInternal(Math.max(1, Math.min(8, topK)));
        send("position fen " + fen);
        StringBuilder go = new StringBuilder("go");
        if (movetimeMs > 0) go.append(" movetime ").append(movetimeMs);
        if (maxDepth > 0) go.append(" depth ").append(maxDepth);
        tr("analyzeTop k=" + topK + " " + go);
        send(go.toString());
    }

    /** 纯深度搜索（无限时长）。内部委托给 {@link #analyzeLimit}，顺带拿到正确的计时起点。 */
    public void analyzeDepth(String fen, int depth) {
        analyzeLimit(fen, 0, depth);
    }

    /**
     * 只给当前局面（FEN 已含走子方，是完整描述）。
     *
     * <p>为什么不再带 moves：{@code position fen <当前局面> moves <全局着法串>} 是**双重应用**——
     * 引擎会在已经走过 6 步的局面上一路重放这 6 步。重放时 {@code sq[from]==0} 只是碰巧挡住一部分，
     * 剩下的会把盘面改成另一个局面（还翻错走子方），于是"分析"出来的着法在真棋盘上不合法，
     * 界面显示成「?」。要用 moves 必须给**根局面**的 FEN，而不是当前局面的 FEN。
     */
    public void analyzeMoves(String fen, int movetimeMs) {
        analyzeMoves(fen, null, movetimeMs);
    }

    public void analyzeMoves(String fen, List<String> moves, int movetimeMs) {
        analyzeMoves(fen, moves, movetimeMs, 0);
    }

    /**
     * 连续分析用：{@code maxDepth>0} 时同时给深度上限（第 540 轮，让「搜索上限」口径对连续分析也生效）。
     */
    /** 粗略校验：每方最多 16 子、且双方都有将帅。 */
    private static boolean looksLikeRealPosition(String fen) {
        if (fen == null || fen.isEmpty()) return false;
        String board = fen.split(" ")[0];
        String[] rows = board.split("/");
        if (rows.length != 10) return false;
        int red = 0, black = 0, redKing = 0, blackKing = 0;
        for (String row : rows) {
            for (int i = 0; i < row.length(); i++) {
                char c = row.charAt(i);
                if (c >= '1' && c <= '9') continue;
                if (Character.isUpperCase(c)) {
                    red++;
                    if (c == 'K') redKing++;
                } else {
                    black++;
                    if (c == 'k') blackKing++;
                }
            }
        }
        return red <= 16 && black <= 16 && redKing == 1 && blackKing == 1;
    }

    public void analyzeMoves(String fen, List<String> moves, int movetimeMs, int maxDepth) {
        List<String> snapshot = moves == null ? null : new ArrayList<>(moves);
        submitSearch(() -> startMoves(fen, snapshot, movetimeMs, maxDepth));
    }

    private void startMoves(String fen, List<String> moves, int movetimeMs, int maxDepth) {
        mainMs = 0; secondMs = 0; phaseStartMs = System.currentTimeMillis();
        tr("analyze fen=" + fen + " moves=" + (moves == null ? 0 : moves.size())
                + " ms=" + movetimeMs + " phase=" + phase);
        // 第 746 轮：FEN 不合法就别发——引擎会回 "Invalid FEN. More than 32 pieces"，
        // 然后永远不回 bestmove，上层就卡在"引擎在算"里（实测卡了十几分钟）
        if (!looksLikeRealPosition(fen)) {
            tr("analyze 拒绝：FEN 不像真实局面，跳过（" + fen + "）");
            thinking = false;
            if (listener != null) listener.onError("识别局面不合法，已跳过这一步");
            return;
        }
        cancelGuardTimeout();
        currentFen = fen;
        currentMoves = moves == null ? new ArrayList<String>() : new ArrayList<String>(moves);
        currentMovetime = movetimeMs;
        mainBest = null;
        phase = Phase.MAIN;
        twoPhase = chaosPicker.enabled();
        thinking = true;
        multiPvLines.reset();
        // 主搜索 MultiPV=1 保住正着；第二/第三由短搜索补。
        setMultiPvInternal(twoPhase ? 1 : 5);   // 第 822 轮：多要两条，保证界面至少 3 条候选
        send(positionCommand(fen, moves));
        StringBuilder go = new StringBuilder("go");
        if (movetimeMs > 0) go.append(" movetime ").append(movetimeMs);
        if (maxDepth > 0) go.append(" depth ").append(maxDepth);
        tr("analyzeMoves " + go);
        send(go.toString());
    }

    private void startSecondary() {
        phase = Phase.SECONDARY;
        multiPvLines.reset();
        int topK = chaosPicker.config() == null ? 3 : chaosPicker.config().topK();
        setMultiPvInternal(topK);
        send(positionCommand(currentFen, currentMoves));
        long ms = Math.max(200L, Math.min(800L, currentMovetime / 4L));
        tr("startSecondary topK=" + topK + " ms=" + ms);   // 两段式是否真的发生，看日志最快
        thinking = true;
        send("go movetime " + ms);
    }

    private String finishSecondary() {
        List<Candidate> secondary = multiPvLines.candidates();
        // 主搜索分数与短搜索不可比；第二/第三必须来自包含正着的同一次短搜索。
        Candidate mainInSecondary = null;
        for (Candidate c : secondary) {
            if (c.uci().equals(mainBest)) {
                mainInSecondary = c;
                break;
            }
        }
        if (mainInSecondary == null) {
            Candidate only = Candidate.builder(mainBest)
                    .scoreCp(mainScore).mateIn(mainMate).depth(mainDepth).rank(1).build();
            return chaosPicker.pick(Collections.singletonList(only), mainBest);
        }
        List<Candidate> pool = new ArrayList<>();
        pool.add(Candidate.builder(mainBest)
                .scoreCp(mainInSecondary.scoreCp())
                .mateIn(mainInSecondary.mateIn())
                .depth(mainInSecondary.depth())
                .rank(1).build());
        int rank = 2;
        int topK = chaosPicker.config() == null ? 3 : chaosPicker.config().topK();
        for (Candidate c : secondary) {
            if (c.uci().equals(mainBest) || rank > topK) continue;
            pool.add(Candidate.builder(c.uci())
                    .scoreCp(c.scoreCp()).mateIn(c.mateIn())
                    .depth(c.depth()).pv(c.pv()).rank(rank++).build());
        }
        String chosen = chaosPicker.pick(pool, mainBest);
        ChaosDecision decision = chaosPicker.lastDecision();
        if (chosen.equals(mainBest) || decision == null || !decision.guardSuggested()) {
            return chosen;
        }
        startGuard(chosen, mainInSecondary.effectiveScore());
        return null;
    }

    private void startGuard(String chosen, int mainEffective) {
        phase = Phase.GUARD;
        guardChosen = chosen;
        guardBest = mainBest;
        guardPonder = mainPonder;
        guardMainScore = mainEffective;
        guardHasScore = false;
        guardScore = 0;
        guardMate = 0;
        setMultiPvInternal(1);
        List<String> moves = new ArrayList<>(currentMoves);
        moves.add(chosen);
        send(positionCommand(currentFen, moves));
        thinking = true;
        send("go movetime " + currentMovetime);
        scheduleGuardTimeout();
    }

    private synchronized String finishGuard() {
        if (phase != Phase.GUARD) return null;
        phase = Phase.MAIN;
        cancelGuardTimeout();
        boolean accept = true;
        if (guardHasScore) {
            int our = -effectiveScore(guardScore, guardMate);
            accept = our >= guardMainScore - GUARD_THRESHOLD_CP;
        }
        if (!accept) chaosPicker.stats().recordGuardFallback();
        setMultiPvInternal(chaosPicker.config() == null ? 3 : chaosPicker.config().topK());
        return accept ? guardChosen : guardBest;
    }

    private static int effectiveScore(int cp, int mate) {
        if (mate > 0) return Candidate.MATE_BASE - Math.min(mate, Candidate.MATE_BASE - 1);
        if (mate < 0) return -Candidate.MATE_BASE + Math.min(-mate, Candidate.MATE_BASE - 1);
        return cp;
    }

    private ScheduledExecutorService timers() {
        if (guardTimer == null) {
            guardTimer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "engine-watchdog");
                t.setDaemon(true);
                return t;
            });
        }
        return guardTimer;
    }

    private void scheduleGuardTimeout() {
        cancelGuardTimeout();
        long generation = guardGeneration;
        guardFuture = timers().schedule(() -> {
            synchronized (Engine.this) {
                if (generation != guardGeneration) return;
                String move = finishGuard();
                if (move != null) {
                    drainSearch();
                    if (listener != null) listener.onBestMove(move, guardPonder);
                }
            }
        }, currentMovetime + 3000L, TimeUnit.MILLISECONDS);
    }

    private void cancelGuardTimeout() {
        guardGeneration++;
        if (guardFuture != null) {
            guardFuture.cancel(false);
            guardFuture = null;
        }
    }

    private void setMultiPvInternal(int n) {
        int v = Math.max(1, Math.min(10, n));
        if (v == multiPv) return;
        multiPv = v;
        send("setoption name MultiPV value " + v);
    }

    private static String positionCommand(String fen, List<String> moves) {
        StringBuilder sb = new StringBuilder("position fen ").append(fen);
        if (moves != null && !moves.isEmpty()) {
            sb.append(" moves");
            for (String m : moves) sb.append(' ').append(m);
        }
        return sb.toString();
    }

    private synchronized void submitSearch(Runnable start) {
        if (closed) return;
        if (thinking || draining) {
            nextSearch = start;
            drainSearch();
        } else {
            start.run();
        }
    }

    private void drainSearch() {
        cancelGuardTimeout();
        if (!thinking) return;
        thinking = false;
        draining = true;
        if (phase == Phase.GUARD) phase = Phase.MAIN;
        long generation = ++drainGeneration;
        drainFuture = timers().schedule(() -> recoverDrain(generation), 3, TimeUnit.SECONDS);
        send("stop");
    }

    private synchronized void recoverDrain(long generation) {
        if (closed || !draining || generation != drainGeneration) return;
        if (!javaMode) {
            activateJavaUci("皮卡鱼停止搜索超时");
            return;
        }
        Runnable next = nextSearch;
        restartJavaUci();
        if (next != null) next.run();
    }

    private void cancelDrainTimeout() {
        drainGeneration++;
        if (drainFuture != null) {
            drainFuture.cancel(false);
            drainFuture = null;
        }
    }

    private void resetSearch() {
        nextSearch = null;
        thinking = false;
        draining = false;
        phase = Phase.MAIN;
        cancelGuardTimeout();
        cancelDrainTimeout();
    }

    public synchronized void stop() {
        nextSearch = null;
        drainSearch();
    }

    public synchronized void quit() {
        if (closed) return;
        resetSearch();
        send("quit");
        closed = true;
        ready = false;
        listener = null;
        fallback = null;
        if (guardTimer != null) guardTimer.shutdownNow();
        closeNative();
    }
}

class EngineStarter implements Runnable {
    private final Engine e;
    private final android.content.Context ctx;

    EngineStarter(Engine e, android.content.Context ctx) {
        this.e = e;
        this.ctx = ctx;
    }

    public void run() {
        if (e.isClosed()) return;
        if (e.bin == null) {
            e.activateJavaUci(null);
            return;
        }
        try {
            if (!e.nativeEngine) {
                Engine.copyAsset(ctx, "pikafish-armv8", e.bin);
                e.bin.setExecutable(true, true);
            }
            Engine.copyAsset(ctx, e.build.network, e.nnue);
            if (e.isClosed()) return;
            ProcessBuilder pb = new ProcessBuilder(e.bin.getAbsolutePath());
            pb.directory(e.dir);
            Process process = pb.start();
            if (!e.attachNative(process)) return;
            Thread reader = new Thread(() -> e.readLoop(process), "engine-reader");
            reader.setDaemon(true);
            reader.start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
            while (System.nanoTime() - deadline < 0) {
                if (e.ready || e.isClosed() || !process.isAlive()) return;
                Thread.sleep(200L);
            }
            if (!e.ready) e.activateJavaUci("皮卡鱼启动超时");
        } catch (Exception ex) {
            e.activateJavaUci("皮卡鱼无法执行");
        }
    }
}
