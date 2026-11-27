package com.sojourners.chess.calibration;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.rules.Rules;
import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.domain.engine.GamePolicy;
import com.sojourners.chess.enginee.EngineCallBack;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.model.ThinkData;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 乱走棋自对弈标定：同一引擎、同一时间/步，乱走 vs 只走最优。
 *
 * <p>运行（在 desktop 目录）：
 * <pre>
 * mvn -o -B test-compile
 * java -cp "target/classes;target/test-classes;..." \
 *   com.sojourners.chess.calibration.SelfPlayCalibration 20 100 160
 * </pre>
 * 参数：局数、每步毫秒、最大半步数。也可用 -Dtchess.engine / -Dtchess.nnue 指定路径。
 *
 * <p>这不是 JUnit 测试，不参与 surefire；产物写到 ../docs/calibration/。
 */
public final class SelfPlayCalibration {

    private static final String INITIAL_FEN = FenCodec.INITIAL_FEN;

    private SelfPlayCalibration() {
    }

    public static void main(String[] args) throws Exception {
        int games = args.length > 0 ? Integer.parseInt(args[0]) : 20;
        long movetime = args.length > 1 ? Long.parseLong(args[1]) : 100L;
        int maxPlies = args.length > 2 ? Integer.parseInt(args[2]) : 160;
        // 第 4 个参数 >0 时改为固定深度，用来把“选择策略的棋力损失”和
        // “MultiPV 在相同时间下搜得更浅”这两件事分开测。
        int depth = args.length > 3 ? Integer.parseInt(args[3]) : 0;

        Path exe = Path.of(System.getProperty("tchess.engine",
                "E:/tchess_V1.9/皮卡鱼 20260131/pikafish-avx2.exe")).toAbsolutePath();
        Path nnue = Path.of(System.getProperty("tchess.nnue",
                "E:/deepseek/pikafish-test/pikafish.nnue")).toAbsolutePath();
        if (!Files.isRegularFile(exe)) {
            throw new IllegalStateException("找不到引擎: " + exe);
        }
        if (!Files.isRegularFile(nnue)) {
            throw new IllegalStateException("找不到 NNUE（需 ASCII 路径）: " + nnue);
        }

        ChaosConfig chaos = ChaosConfig.builder(ChaosProfile.BALANCED)
                .maxLossCp(40)
                .bestFloor(0.75d)
                .guard(true)
                .dynamic(true)
                .openingBoost(true)
                .antiRepeat(true)
                .seed(20261102L)
                .build();

        ThinkingCallback chaosCb = new ThinkingCallback();
        ThinkingCallback bestCb = new ThinkingCallback();
        Engine chaosEngine = newEngine(exe, nnue, chaosCb, chaos);
        Engine bestEngine = newEngine(exe, nnue, bestCb, null);

        Tally tally = new Tally();
        try {
            // 两个进程各自握手；给一点时间吃掉 uci/setoption。
            Thread.sleep(1500);
            for (int g = 0; g < games; g++) {
                boolean chaosRed = g % 2 == 0;
                GameResult r = playGame(chaosEngine, chaosCb, bestEngine, bestCb,
                        chaosRed, movetime, maxPlies, depth);
                tally.add(r);
                System.out.printf("game %02d %s: %s (plies=%d)%n",
                        g + 1, chaosRed ? "chaos=red" : "chaos=black", r.outcome, r.plies);
            }
        } finally {
            chaosEngine.close();
            bestEngine.close();
        }

        double score = tally.games() == 0 ? 0.5d
                : (tally.chaosWins + 0.5d * tally.draws) / tally.games();
        double elo = eloDiff(score);
        String stats = chaosEngine.getChaosPicker().stats().summary();

        System.out.println();
        System.out.println("games=" + tally.games()
                + " chaosWins=" + tally.chaosWins
                + " bestWins=" + tally.bestWins
                + " draws=" + tally.draws
                + " illegalChaos=" + tally.illegalChaos
                + " illegalBest=" + tally.illegalBest);
        System.out.printf("score=%.3f eloDiff=%+.1f%n", score, elo);
        System.out.println("chaosStats=" + stats);

        writeReport(exe, nnue, chaos, games, movetime, maxPlies, depth,
                tally, score, elo, stats);
    }

    private static Engine newEngine(Path exe, Path nnue, ThinkingCallback cb,
                                    ChaosConfig chaos) throws IOException {
        LinkedHashMap<String, String> options = new LinkedHashMap<String, String>();
        options.put("Threads", "1");
        options.put("Hash", "64");
        options.put("MultiPV", "1");
        options.put("EvalFile", nnue.toString());
        EngineConfig ec = new EngineConfig("pikafish", exe.toString(), "uci", options);
        GamePolicy policy = new GamePolicy(
                (board, redGo, finalPhase) -> new ArrayList<BookData>(),
                millis -> {
                },
                (origin, bound) -> origin,
                () -> new GamePolicy.Settings(false, 0, 0, 0, 0, 0));
        Engine e = new Engine(ec, cb, policy);
        if (chaos != null) {
            e.setChaos(chaos);
        }
        return e;
    }

    private static GameResult playGame(Engine chaosEngine, ThinkingCallback chaosCb,
                                       Engine bestEngine, ThinkingCallback bestCb,
                                       boolean chaosRed, long movetime, int maxPlies, int depth)
            throws Exception {
        Position p = FenCodec.parse(INITIAL_FEN);
        Map<Position, Integer> seen = new HashMap<Position, Integer>();
        seen.put(p, 1);
        int plies = 0;
        for (; plies < maxPlies; plies++) {
            Rules.GameStatus status = Rules.status(p);
            if (status != Rules.GameStatus.ONGOING) {
                boolean chaosWins = !((p.sideToMove() == Side.RED) == chaosRed);
                return new GameResult(chaosWins ? "chaos-win" : "best-win",
                        chaosWins ? 1 : 0, chaosWins ? 0 : 1, 0, plies);
            }
            List<Move> legal = Rules.legalMoves(p);
            if (legal.isEmpty()) {
                boolean chaosWins = !((p.sideToMove() == Side.RED) == chaosRed);
                return new GameResult(chaosWins ? "chaos-win" : "best-win",
                        chaosWins ? 1 : 0, chaosWins ? 0 : 1, 0, plies);
            }
            List<String> legalIccs = new ArrayList<String>();
            for (Move m : legal) {
                legalIccs.add(m.iccs());
            }
            String fen = FenCodec.write(p);
            boolean chaosTurn = (p.sideToMove() == Side.RED) == chaosRed;
            String move;
            if (chaosTurn) {
                chaosEngine.setChaosContext(ChaosContext.builder()
                        .evalCp(0)
                        .ply(plies)
                        .legalMoves(new HashSet<String>(legalIccs))
                        .build());
                move = think(chaosEngine, chaosCb, fen, movetime, depth);
            } else {
                move = think(bestEngine, bestCb, fen, movetime, depth);
            }
            if (move == null || !legalIccs.contains(move)) {
                boolean chaosIllegal = chaosTurn;
                return new GameResult(chaosIllegal ? "illegal-chaos" : "illegal-best",
                        chaosIllegal ? 0 : 1, chaosIllegal ? 1 : 0, 1, plies);
            }
            p = p.play(Move.ofIccs(move));
            Integer n = seen.get(p);
            seen.put(p, n == null ? 1 : n + 1);
            if (n != null && n + 1 >= 3) {
                return new GameResult("draw", 0, 0, 1, plies);
            }
        }
        return new GameResult("draw", 0, 0, 1, plies);
    }

    private static String think(Engine engine, ThinkingCallback cb, String fen,
                                long movetime, int depth) throws Exception {
        CompletableFuture<String> f = cb.expect();
        if (depth > 0) {
            engine.setAnalysisModel(Engine.AnalysisModel.FIXED_STEPS, depth);
        } else {
            engine.setAnalysisModel(Engine.AnalysisModel.FIXED_TIME, movetime);
        }
        engine.analysis(fen, new ArrayList<String>(), (List<String>) null);
        long timeout = depth > 0 ? 30000L : movetime + 8000L;
        try {
            return f.get(timeout, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            engine.stop();
            return null;
        }
    }

    private static double eloDiff(double score) {
        if (score <= 0.0d) {
            return -800.0d;
        }
        if (score >= 1.0d) {
            return 800.0d;
        }
        return -400.0d * Math.log10(1.0d / score - 1.0d);
    }

    private static void writeReport(Path exe, Path nnue, ChaosConfig chaos,
                                    int games, long movetime, int maxPlies, int depth,
                                    Tally tally, double score, double elo, String stats)
            throws IOException {
        Path dir = Path.of("..", "docs", "calibration").toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path file = dir.resolve("selfplay-" + stamp + ".md");
        StringBuilder sb = new StringBuilder();
        sb.append("# 乱走棋自对弈标定\n\n");
        sb.append("- 时间: ").append(LocalDateTime.now()).append('\n');
        sb.append("- 引擎: `").append(exe).append("`\n");
        sb.append("- NNUE: `").append(nnue).append("`\n");
        sb.append("- 局数: ").append(games)
          .append(depth > 0 ? "，固定深度 " + depth : "，每步 " + movetime + " ms")
          .append("，最大半步 ").append(maxPlies).append('\n');
        sb.append("- 乱走配置: profile=").append(chaos.profile().id())
          .append(", maxLoss=").append(chaos.maxLossCp())
          .append(", bestFloor=").append(chaos.bestFloor())
          .append(", guard=").append(chaos.guard())
          .append(", dynamic=").append(chaos.dynamic())
          .append(", openingBoost=").append(chaos.openingBoost())
          .append(", antiRepeat=").append(chaos.antiRepeat())
          .append(", seed=").append(chaos.seed()).append('\n');
        sb.append('\n');
        sb.append("| 指标 | 值 |\n|---|---|\n");
        sb.append("| 乱走胜 | ").append(tally.chaosWins).append(" |\n");
        sb.append("| 只走最优胜 | ").append(tally.bestWins).append(" |\n");
        sb.append("| 和棋 | ").append(tally.draws).append(" |\n");
        sb.append("| 乱走非法/超时 | ").append(tally.illegalChaos).append(" |\n");
        sb.append("| 最优非法/超时 | ").append(tally.illegalBest).append(" |\n");
        sb.append("| 得分率 | ").append(String.format(java.util.Locale.US, "%.3f", score)).append(" |\n");
        sb.append("| Elo 差（乱走 - 最优） | ")
          .append(String.format(java.util.Locale.US, "%+.1f", elo)).append(" |\n");
        sb.append('\n');
        sb.append("```\n").append(stats).append("\n```\n");
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        System.out.println("report: " + file);
    }

    private static final class ThinkingCallback implements EngineCallBack {
        private volatile CompletableFuture<String> future = new CompletableFuture<String>();

        CompletableFuture<String> expect() {
            future = new CompletableFuture<String>();
            return future;
        }

        @Override
        public void bestMove(String first, String second) {
            future.complete(first);
        }

        @Override
        public void thinkDetail(ThinkData td) {
        }

        @Override
        public void showBookResults(List<BookData> list) {
        }
    }

    private static final class GameResult {
        final String outcome;
        final int chaosWin;
        final int bestWin;
        final int draw;
        final int plies;

        GameResult(String outcome, int chaosWin, int bestWin, int draw, int plies) {
            this.outcome = outcome;
            this.chaosWin = chaosWin;
            this.bestWin = bestWin;
            this.draw = draw;
            this.plies = plies;
        }
    }

    private static final class Tally {
        int chaosWins;
        int bestWins;
        int draws;
        int illegalChaos;
        int illegalBest;

        void add(GameResult r) {
            chaosWins += r.chaosWin;
            bestWins += r.bestWin;
            draws += r.draw;
            if ("illegal-chaos".equals(r.outcome)) {
                illegalChaos++;
            }
            if ("illegal-best".equals(r.outcome)) {
                illegalBest++;
            }
        }

        int games() {
            return chaosWins + bestWins + draws;
        }
    }
}
