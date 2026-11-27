package com.sojourners.chess.domain.engine;


import com.sojourners.chess.config.Properties;
import com.sojourners.chess.enginee.EngineCallBack;
import com.sojourners.chess.domain.engine.EngineEvent;
import com.sojourners.chess.domain.engine.EngineProcess;
import com.sojourners.chess.domain.engine.GamePolicy;
import com.sojourners.chess.domain.engine.UciCodec;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.model.ThinkData;
import com.sojourners.chess.util.PathUtils;
import com.sojourners.chess.util.StringUtils;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosDecision;
import com.xiangqi.studio.shared.chaos.ChaosMovePicker;
import com.xiangqi.studio.shared.uci.MultiPvCollector;
import com.xiangqi.studio.shared.uci.UciInfo;

import java.io.*;
import java.nio.charset.Charset;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 引擎封装
 */
public class Engine {

    private EngineProcess engineProcess;

    private String protocol;

    private AnalysisModel analysisModel;
    private long analysisValue;

    private volatile boolean threadNumChange;
    private int threadNum;

    private volatile boolean hashSizeChange;
    private int hashSize;

    /**
     * 停止标志位
     */
    private volatile boolean stopFlag;
    /** 是否已发 go 且尚未收到 bestmove。空闲时 analysis 不再发多余的 stop。 */
    private volatile boolean searchActive;
    private volatile long time;


    private EngineCallBack cb;

    /** 走子策略：开局库优先与拟人延时。原先是散读 Properties 单例。 */
    private GamePolicy policy;


    private int multiPV;

    /** 引擎配置里的原始 MultiPV；关闭乱走棋时恢复它。 */
    private int baseMultiPV;

    /** 最后一轮 MultiPV 候选（正着/第二/第三）。 */
    private final MultiPvCollector multiPv = new MultiPvCollector();

    /** 乱走棋选择器；默认关闭，pick 直接回退 bestmove。 */
    private final ChaosMovePicker chaosPicker = new ChaosMovePicker(null);

    /**
     * 两段式搜索：主搜索 MultiPV=1（保住正着棋力），再用短时间 MultiPV=3
     * 只求第二/第三候选。避免整局都用 MultiPV=3 把主搜索拖浅。
     */
    private enum SearchPhase { MAIN, SECONDARY, GUARD }
    private volatile SearchPhase searchPhase = SearchPhase.MAIN;
    private String guardChosen;
    private String guardBest;
    private String guardPonder;
    private int guardMainScore;
    private int guardScore;
    private int guardMate;
    private boolean guardHasScore;
    private ScheduledExecutorService guardTimer;
    private ScheduledFuture<?> guardFuture;
    private static final int GUARD_THRESHOLD_CP = 60;
    private String currentFen;
    private List<String> currentMoves = new ArrayList<String>();
    private List<String> currentTacticList;
    private String mainBest;
    private String mainPonder;
    private int mainScore;
    private int mainMate;
    private int mainDepth;

    public enum AnalysisModel {
        FIXED_TIME,
        FIXED_STEPS,
        FIXED_NODES,
        INFINITE;
    }

    public Engine(EngineConfig ec, EngineCallBack cb) throws IOException {
        this(ec, cb, GamePolicy.fromGlobalSettings());
    }

    /**
     * 可注入策略的构造。开这个口子是为了让"开局库优先出招""拟人延时"这两块
     * 第一次能被单测覆盖 —— 旧写法在方法体里直接读 Properties.getInstance()，
     * 测不到。
     */
    public Engine(EngineConfig ec, EngineCallBack cb, GamePolicy policy) throws IOException {
        this.protocol = ec.getProtocol();
        this.cb = cb;
        this.policy = policy;

        this.time = Integer.MAX_VALUE;

        if (ec.getOptions().get("MultiPV") != null) {
            multiPV = Integer.parseInt(ec.getOptions().get("MultiPV"));
        } else {
            multiPV = 1;
        }
        this.baseMultiPV = this.multiPV;

        // 命令行的切分规则沿用 Runtime.exec(String)，不自己重写：用户的引擎路径存在
        // properties 里，换一套切分就可能把既有配置切得不一样。
        engineProcess = new EngineProcess(ec.getPath(),
                PathUtils.getParentDir(ec.getPath()),
                Charset.defaultCharset(),
                this::onEvents,
                System.out::println,
                line -> System.out.println("[stderr] " + line));

        cmd(protocol);

        for (Map.Entry<String, String> entry : ec.getOptions().entrySet()) {
            if ("uci".equals(this.protocol)) {
                cmd("setoption name " + entry.getKey() + " value " + entry.getValue());
            } else if ("ucci".equals(this.protocol)) {
                cmd("setoption " + entry.getKey() + " " + entry.getValue());
            }
        }
    }

    public int getMultiPV() {
        return multiPV;
    }

    /**
     * 运行时改 MultiPV。乱走棋开启时至少 topK；关闭时恢复引擎配置里的原值。
     */
    public void setMultiPV(int n) {
        int v = Math.max(1, Math.min(10, n));
        if (v == multiPV) {
            return;
        }
        multiPV = v;
        cmd(("uci".equals(protocol) ? "setoption name MultiPV value " : "setoption MultiPV ") + v);
    }

    public void setChaos(ChaosConfig config) {
        chaosPicker.setConfig(config);
        if (config != null && config.enabled()) {
            setMultiPV(Math.max(baseMultiPV, config.topK()));
        } else {
            setMultiPV(baseMultiPV);
        }
    }

    /** 每次 analysis 前由 Controller 在 FX 线程构造，避免引擎线程读可变棋盘。 */
    public void setChaosContext(ChaosContext context) {
        chaosPicker.setContext(context);
    }

    public ChaosMovePicker getChaosPicker() {
        return chaosPicker;
    }

    public boolean isChaosEnabled() {
        return chaosPicker.enabled();
    }

    private boolean validateMove(String move) {
        if (StringUtils.isEmpty(move) || move.length() != 4) {
            return false;
        }
        if (move.charAt(0) < 'a' || move.charAt(0) > 'i' || move.charAt(2) < 'a' || move.charAt(2) > 'i') {
            return false;
        }
        if (move.charAt(1) < '0' || move.charAt(1) > '9' || move.charAt(3) < '0' || move.charAt(3) > '9') {
            return false;
        }
        return true;
    }
    private void onEvents(List<EngineEvent> events) {
        for (EngineEvent event : events) {
            if (event instanceof EngineEvent.BestMove bm) {
                onBestMove(bm);
            } else if (event instanceof EngineEvent.Info info) {
                onInfo(info);
            }
        }
    }

    private void onBestMove(EngineEvent.BestMove bm) {
        if (searchPhase == SearchPhase.GUARD) {
            if (stopFlag) {
                stopFlag = false;
                searchActive = false;
                searchPhase = SearchPhase.MAIN;
                cancelGuardTimeout();
                return;
            }
            searchActive = false;
            finishGuard();
            return;
        }
        if (stopFlag) {
            // 之前发过 stop，这拍回来的 bestmove 要丢弃而不是走给棋盘
            stopFlag = false;
            searchActive = false;
            return;
        }
        searchActive = false;

        if (searchPhase == SearchPhase.SECONDARY) {
            finishSecondary(bm);
            return;
        }

        // 两段式：先把 MultiPV=1 的正着拿稳，再单独跑一次短 MultiPV=3。
        if (chaosPicker.enabled() && analysisModel != AnalysisModel.INFINITE
                && bm.first() != null && validateMove(bm.first())) {
            mainBest = bm.first();
            mainPonder = bm.ponder();
            List<com.xiangqi.studio.shared.chaos.Candidate> cands = multiPv.candidates();
            if (!cands.isEmpty()) {
                com.xiangqi.studio.shared.chaos.Candidate c = cands.get(0);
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

        // 拟人延时是用户可见的节奏特性，仍睡在调用方（reader）线程上；
        // 挪到投递线程会改变 info 与 bestmove 的到达顺序，属线程契约那一轮。
        String move = chaosPicker.pick(multiPv.candidates(), bm.first());
        policy.delayBeforeEngineMove();
        cb.bestMove(move, bm.ponder());
    }

    private void startSecondary() {
        searchPhase = SearchPhase.SECONDARY;
        int topK = chaosPicker.config() == null ? 3 : chaosPicker.config().topK();
        setMultiPV(Math.max(1, topK));
        multiPv.reset();
        cmd(UciCodec.position(currentFen, currentMoves));
        String suffix = UciCodec.searchMoves(currentTacticList);
        searchActive = true;
        // 第二段必须和主搜索同强度，否则 2nd/3rd 的分数不可信。
        if (analysisModel == AnalysisModel.FIXED_STEPS) {
            cmd(UciCodec.go(AnalysisModel.FIXED_STEPS, analysisValue, suffix));
        } else if (analysisModel == AnalysisModel.FIXED_NODES) {
            cmd(UciCodec.go(AnalysisModel.FIXED_NODES, analysisValue, suffix));
        } else {
            cmd(UciCodec.go(AnalysisModel.FIXED_TIME, secondaryMovetime(), suffix));
        }
    }

    private void finishSecondary(EngineEvent.BestMove bm) {
        searchPhase = SearchPhase.MAIN;
        List<com.xiangqi.studio.shared.chaos.Candidate> secondary = multiPv.candidates();
        // 关键：第二/第三的分数必须来自“包含正着”的同一次短搜索。
        // 主搜索的分数与短搜索不可比；若正着不在短搜索 topK 里，就不冒险，直接走正着。
        com.xiangqi.studio.shared.chaos.Candidate mainInSecondary = null;
        for (com.xiangqi.studio.shared.chaos.Candidate c : secondary) {
            if (c.uci().equals(mainBest)) {
                mainInSecondary = c;
                break;
            }
        }
        if (mainInSecondary == null) {
            // 正着不在短搜索 topK：不冒险，走正着；仍走一次 picker 以记录统计。
            com.xiangqi.studio.shared.chaos.Candidate only =
                    com.xiangqi.studio.shared.chaos.Candidate.builder(mainBest)
                            .scoreCp(mainScore)
                            .mateIn(mainMate)
                            .depth(mainDepth)
                            .rank(1)
                            .build();
            String chosen = chaosPicker.pick(Collections.singletonList(only), mainBest);
            policy.delayBeforeEngineMove();
            cb.bestMove(chosen, mainPonder);
            return;
        }
        List<com.xiangqi.studio.shared.chaos.Candidate> pool =
                new ArrayList<com.xiangqi.studio.shared.chaos.Candidate>();
        pool.add(com.xiangqi.studio.shared.chaos.Candidate.builder(mainBest)
                .scoreCp(mainInSecondary.scoreCp())
                .mateIn(mainInSecondary.mateIn())
                .depth(mainInSecondary.depth())
                .rank(1)
                .build());
        int rank = 2;
        int topK = chaosPicker.config() == null ? 3 : chaosPicker.config().topK();
        for (com.xiangqi.studio.shared.chaos.Candidate c : secondary) {
            if (c.uci().equals(mainBest) || rank > topK) {
                continue;
            }
            pool.add(com.xiangqi.studio.shared.chaos.Candidate.builder(c.uci())
                    .scoreCp(c.scoreCp())
                    .mateIn(c.mateIn())
                    .depth(c.depth())
                    .pv(c.pv())
                    .rank(rank++)
                    .build());
        }
        String chosen = chaosPicker.pick(pool, mainBest);
        ChaosDecision decision = chaosPicker.lastDecision();
        if (chosen.equals(mainBest) || decision == null || !decision.guardSuggested()) {
            policy.delayBeforeEngineMove();
            cb.bestMove(chosen, mainPonder);
            return;
        }
        startGuard(chosen, mainInSecondary.effectiveScore());
    }

    private void startGuard(String chosen, int mainEffective) {
        searchPhase = SearchPhase.GUARD;
        guardChosen = chosen;
        guardBest = mainBest;
        guardPonder = mainPonder;
        guardMainScore = mainEffective;
        guardHasScore = false;
        guardScore = 0;
        guardMate = 0;
        setMultiPV(1);
        List<String> moves = new ArrayList<String>(currentMoves);
        moves.add(chosen);
        cmd(UciCodec.position(currentFen, moves));
        searchActive = true;
        // guard 的位置已经轮到对手，主搜索的 searchmoves 不能带过来。
        if (analysisModel == AnalysisModel.FIXED_STEPS) {
            cmd(UciCodec.go(AnalysisModel.FIXED_STEPS, analysisValue, ""));
        } else if (analysisModel == AnalysisModel.FIXED_NODES) {
            cmd(UciCodec.go(AnalysisModel.FIXED_NODES, analysisValue, ""));
        } else {
            cmd(UciCodec.go(AnalysisModel.FIXED_TIME, secondaryMovetime(), ""));
        }
        scheduleGuardTimeout();
    }

    private synchronized void finishGuard() {
        if (searchPhase != SearchPhase.GUARD) {
            return;
        }
        searchPhase = SearchPhase.MAIN;
        cancelGuardTimeout();
        boolean accept = true;
        if (guardHasScore) {
            int ourEffective = -effectiveScore(guardScore, guardMate);
            accept = ourEffective >= guardMainScore - GUARD_THRESHOLD_CP;
        }
        if (!accept) {
            chaosPicker.stats().recordGuardFallback();
        }
        if (chaosPicker.config() != null) {
            setMultiPV(chaosPicker.config().topK());
        }
        String move = accept ? guardChosen : guardBest;
        policy.delayBeforeEngineMove();
        cb.bestMove(move, guardPonder);
    }

    private static int effectiveScore(int cp, int mate) {
        if (mate > 0) {
            return com.xiangqi.studio.shared.chaos.Candidate.MATE_BASE
                    - Math.min(mate, com.xiangqi.studio.shared.chaos.Candidate.MATE_BASE - 1);
        }
        if (mate < 0) {
            return -com.xiangqi.studio.shared.chaos.Candidate.MATE_BASE
                    + Math.min(-mate, com.xiangqi.studio.shared.chaos.Candidate.MATE_BASE - 1);
        }
        return cp;
    }

    private void scheduleGuardTimeout() {
        cancelGuardTimeout();
        if (guardTimer == null) {
            guardTimer = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "chaos-guard");
                t.setDaemon(true);
                return t;
            });
        }
        long ms = analysisModel == AnalysisModel.FIXED_TIME
                ? secondaryMovetime() + 3000L : 30000L;
        guardFuture = guardTimer.schedule(() -> {
            synchronized (Engine.this) {
                finishGuard();
            }
        }, ms, TimeUnit.MILLISECONDS);
    }

    private void cancelGuardTimeout() {
        if (guardFuture != null) {
            guardFuture.cancel(false);
            guardFuture = null;
        }
    }

    private long secondaryMovetime() {
        // 与主搜索同时间；乱走棋的代价是总思考时间约翻倍。
        return Math.max(100L, analysisValue);
    }

    private void onInfo(EngineEvent.Info info) {
        if (searchPhase == SearchPhase.GUARD) {
            // guard 搜索的分数是“对手走子方”的视角，只记录，不喂 UI/选择器。
            ThinkData g = info.data();
            if (g.getMate() != null) {
                guardMate = g.getMate();
                guardHasScore = true;
            } else if (g.getScore() != null) {
                guardScore = g.getScore();
                guardHasScore = true;
            }
            return;
        }
        // 旧 Engine:274-282 有两条停止标志协商。无状态的那两条（depth<5、
        // 0<time<70）已由解析器算进 clearStopFlag；剩下这条要跟上一次报出的
        // time 比，是有状态的，只能留在这里。
        long reported = info.reportedTime();
        boolean clear = info.clearStopFlag();
        if (reported >= 0 && reported < time) {
            clear = true;
        }
        if (clear) {
            stopFlag = false;
        }
        if (reported >= 0) {
            time = reported;
        }
        ThinkData td = info.data();
        if (td.getDepth() != null && td.getDepth() > 0
                && td.getDetail() != null && !td.getDetail().isEmpty()) {
            int pv = td.getPv() == null ? 1 : td.getPv();
            int score = td.getScore() == null ? 0 : td.getScore();
            int mate = td.getMate() == null ? 0 : td.getMate();
            multiPv.accept(UciInfo.of(td.getDepth(), pv, score, mate, td.getDetail()));
        }
        cb.thinkDetail(td);
    }

    public void analysis(String fenCode, List<String> moves, char[][] board, boolean redGo) {
        Thread.startVirtualThread(() -> {
            if (policy.bookEnabled()) {
                List<BookData> results = policy.queryBook(board, redGo, moves.size());
                this.cb.showBookResults(results);
                if (results.size() > 0 && this.analysisModel != AnalysisModel.INFINITE) {
                    policy.delayBeforeBookMove();
                    this.cb.bestMove(results.get(0).getMove(), null);
                    return;
                }
            }
            this.analysis(fenCode, moves, null);
        });
    }

    public void analysis(String fenCode, List<String> moves, List<String> tacticList) {
        cancelGuardTimeout();
        searchPhase = SearchPhase.MAIN;
        // 保持既有行为：每次开新搜索前都先发 stop（TranscriptCaptureTest 钉住）。
        stop();

        if (threadNumChange) {
            cmd(("uci".equals(this.protocol) ? "setoption name Threads value " : "setoption Threads ") + threadNum);
            this.threadNumChange = false;
        }
        if (hashSizeChange) {
            cmd(("uci".equals(this.protocol) ? "setoption name Hash value " : "setoption Hash ") + hashSize);
            this.hashSizeChange = false;
        }

        currentFen = fenCode;
        currentMoves = moves == null ? new ArrayList<String>() : new ArrayList<String>(moves);
        currentTacticList = tacticList == null ? null : new ArrayList<String>(tacticList);
        searchPhase = SearchPhase.MAIN;
        mainBest = null;

        // 对局：主搜索 MultiPV=1，保住正着；分析模式：直接 MultiPV=topK 显示多线。
        if (chaosPicker.enabled() && analysisModel != AnalysisModel.INFINITE) {
            setMultiPV(1);
        } else if (chaosPicker.enabled()) {
            int topK = chaosPicker.config() == null ? 3 : chaosPicker.config().topK();
            setMultiPV(Math.max(1, topK));
        } else {
            setMultiPV(baseMultiPV);
        }

        multiPv.reset();
        cmd(UciCodec.position(fenCode, moves));

        String suffix = UciCodec.searchMoves(tacticList);
        // 旧代码用 if/else 链，analysisModel 为 null 时落到最后的 else 发 go infinite；
        // 直接 switch(null) 会 NPE，所以显式兜成 INFINITE 保持原行为。
        AnalysisModel model = analysisModel == null ? AnalysisModel.INFINITE : analysisModel;
        searchActive = true;
        cmd(UciCodec.go(model, analysisValue, suffix));
    }

    public void moveNow() {
        cmd("stop");
    }

    public void stop() {
        cancelGuardTimeout();
        if (searchPhase == SearchPhase.GUARD) {
            searchPhase = SearchPhase.MAIN;
        }
        stopFlag = true;
        cmd("stop");
    }

    private void cmd(String command) {
        System.out.println(command);
        try {
            engineProcess.send(command);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void setThreadNum(int threadNum) {
        if (threadNum != this.threadNum) {
            this.threadNum = threadNum;
            this.threadNumChange = true;
        }

    }

    public void setHashSize(int hashSize) {
        if (hashSize != this.hashSize) {
            this.hashSize = hashSize;
            this.hashSizeChange = true;
        }
    }

    public void setAnalysisModel(AnalysisModel model, long v) {
        this.analysisModel = model;
        this.analysisValue = v;
    }

    public void close() {
        cancelGuardTimeout();
        if (guardTimer != null) {
            guardTimer.shutdownNow();
        }
        if (engineProcess != null) {
            engineProcess.close();
        }
    }
}