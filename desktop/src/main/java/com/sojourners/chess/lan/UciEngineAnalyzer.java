package com.sojourners.chess.lan;

import com.xiangqi.studio.shared.net.LanProtocol;

import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.domain.engine.GamePolicy;
import com.sojourners.chess.enginee.EngineCallBack;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.model.ThinkData;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 用桌面端的 Pikafish 进程响应局域网请求。引擎调用串行化：
 * 同一时刻只跑一个搜索，避免手机连两台/连两次把 CPU 抢爆。
 */
public final class UciEngineAnalyzer implements LanAnalysisServer.Analyzer, EngineCallBack {

    private static final long MAX_MOVE_TIME_MS = 30_000;
    private final Engine engine;
    private final Object lock = new Object();
    private volatile ThinkData last;
    private volatile CompletableFuture<String> pending;

    public UciEngineAnalyzer(EngineConfig config) throws IOException {
        GamePolicy policy = new GamePolicy(
                (board, redGo, finalPhase) -> new ArrayList<BookData>(),
                millis -> {
                },
                (origin, bound) -> origin,
                () -> new GamePolicy.Settings(false, 0, 0, 0, 0, 0));
        engine = new Engine(config, this, policy);
    }

    @Override
    public LanProtocol.Result analyze(LanProtocol.Req req) throws Exception {
        String fen = checkedFen(req.fen);
        long movetime = Math.min(MAX_MOVE_TIME_MS, req.movetime);
        int depth = Math.max(1, Math.min(40, req.depth));
        synchronized (lock) {
            CompletableFuture<String> result = new CompletableFuture<>();
            pending = result;
            last = null;
            try {
                if (movetime > 0) {
                    engine.setAnalysisModel(Engine.AnalysisModel.FIXED_TIME, movetime);
                } else {
                    engine.setAnalysisModel(Engine.AnalysisModel.FIXED_STEPS, depth);
                }
                engine.analysis(fen, new ArrayList<String>(), (List<String>) null);
                long timeout = 15_000 + (movetime > 0 ? movetime : depth * 3_000L);
                String move = result.get(timeout, TimeUnit.MILLISECONDS);
                ThinkData td = last;
                return new LanProtocol.Result(move,
                        td == null || td.getDepth() == null ? 0 : td.getDepth(),
                        td == null ? null : td.getScore(),
                        td == null ? null : td.getMate(),
                        td == null || td.getDetail() == null
                                ? new ArrayList<String>() : new ArrayList<String>(td.getDetail()));
            } catch (TimeoutException e) {
                engine.stop();
                throw new IOException("timeout", e);
            } catch (InterruptedException e) {
                engine.stop();
                Thread.currentThread().interrupt();
                throw e;
            } finally {
                pending = null;
            }
        }
    }

    private static String checkedFen(String fen) {
        if (fen.length() > 160 || !fen.matches("[rnbakcpheRNBAKCPHE1-9/]+ +[wb](?: +- +- +[0-9]{1,9} +[0-9]{1,9})?")) {
            throw new IllegalArgumentException("invalid FEN");
        }
        String[] fields = fen.split(" +");
        String[] ranks = fields[0].split("/", -1);
        if (ranks.length != 10) throw new IllegalArgumentException("invalid FEN");
        for (String rank : ranks) {
            int squares = 0;
            for (int i = 0; i < rank.length(); i++) {
                char cell = rank.charAt(i);
                squares += cell >= '1' && cell <= '9' ? cell - '0' : 1;
            }
            if (squares != 9) throw new IllegalArgumentException("invalid FEN");
        }
        return fields.length == 2 ? String.join(" ", fields) + " - - 0 1" : String.join(" ", fields);
    }

    @Override
    public void bestMove(String first, String second) {
        CompletableFuture<String> f = pending;
        if (f != null) f.complete(first);
    }

    @Override
    public void thinkDetail(ThinkData td) {
        last = td;
    }

    @Override
    public void showBookResults(List<BookData> list) {
    }

    public void close() {
        try {
            engine.close();
        } catch (Exception ignored) {
        }
    }
}
