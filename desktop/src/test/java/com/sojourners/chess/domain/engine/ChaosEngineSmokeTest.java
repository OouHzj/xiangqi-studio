package com.sojourners.chess.domain.engine;

import com.sojourners.chess.enginee.EngineCallBack;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.model.ThinkData;
import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosContext;
import com.xiangqi.studio.shared.chaos.ChaosProfile;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真 Pikafish + 乱走棋的端到端冒烟：MultiPV 被切到 3，bestmove 经过选择器，
 * 最后落到一个合法 ICCS 坐标。
 *
 * <p>依赖仓库外二进制，默认被 surefire 排除；开跑：
 * {@code mvn -o test -Pengine-smoke -Dtest=ChaosEngineSmokeTest}
 */
@Tag("engine-smoke")
class ChaosEngineSmokeTest {

    private static final String INITIAL_FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    private static Path engine() {
        String p = System.getProperty("tchess.engine");
        if (p == null || p.isEmpty()) {
            p = "E:/tchess_V1.9/皮卡鱼 20260131/pikafish-avx2.exe";
        }
        return Path.of(p).toAbsolutePath();
    }

    @Test
    void multiPvThreeFeedsChaosPicker() throws Exception {
        Path exe = engine();
        Assumptions.assumeTrue(Files.isRegularFile(exe), "找不到引擎二进制，跳过：" + exe);
        // 引擎路径可能含中文；setoption 用平台默认编码发送，中文绝对路径会乱码。
        // 因此要求 ASCII 路径的 NNUE 副本（默认 E:/deepseek/pikafish-test/pikafish.nnue），
        // 找不到就跳过，避免在中文路径上制造假失败。
        Path nnue = Path.of(System.getProperty("tchess.nnue",
                "E:/deepseek/pikafish-test/pikafish.nnue"));
        Assumptions.assumeTrue(Files.isRegularFile(nnue),
                "找不到 ASCII 路径 NNUE，跳过：" + nnue);

        LinkedHashMap<String, String> options = new LinkedHashMap<String, String>();
        options.put("Threads", "1");
        options.put("Hash", "16");
        options.put("MultiPV", "1");
        options.put("EvalFile", nnue.toString());
        EngineConfig ec = new EngineConfig("pikafish", exe.toString(), "uci", options);

        final CountDownLatch done = new CountDownLatch(1);
        final AtomicReference<String> move = new AtomicReference<String>();
        EngineCallBack cb = new EngineCallBack() {
            @Override
            public void bestMove(String first, String second) {
                move.set(first);
                done.countDown();
            }

            @Override
            public void thinkDetail(ThinkData td) {
            }

            @Override
            public void showBookResults(List<BookData> list) {
            }
        };

        GamePolicy policy = new GamePolicy(
                (board, redGo, finalPhase) -> new ArrayList<BookData>(),
                millis -> {
                },
                (origin, bound) -> origin,
                () -> new GamePolicy.Settings(false, 0, 0, 0, 0, 0));

        Engine engine = new Engine(ec, cb, policy);
        try {
            ChaosConfig chaos = ChaosConfig.builder(ChaosProfile.BALANCED)
                    .maxLossCp(40)
                    .bestFloor(0.0d)
                    .dynamic(false)
                    .openingBoost(false)
                    .antiRepeat(false)
                    .seed(42L)
                    .build();
            engine.setChaos(chaos);
            engine.setChaosContext(ChaosContext.of(0, 0));
            engine.setAnalysisModel(Engine.AnalysisModel.FIXED_TIME, 800);

            // 给进程一点时间吃掉 uci/setoption；随后 analysis 会发 stop/position/go。
            Thread.sleep(1200);
            engine.analysis(INITIAL_FEN, new ArrayList<String>(), (List<String>) null);

            assertTrue(done.await(20, TimeUnit.SECONDS), "20s 内没收到 bestmove");
            String chosen = move.get();
            assertTrue(chosen != null && chosen.matches("[a-i][0-9][a-i][0-9]"),
                    "bestmove 不是合法 ICCS：" + chosen);
            assertEquals(3, engine.getMultiPV(), "乱走棋开启后 MultiPV 应为 3");
            assertTrue(engine.getChaosPicker().stats().total() >= 1,
                    "选择器没有记录任何决策：" + engine.getChaosPicker().stats().summary());
            assertTrue(engine.getChaosPicker().lastDecision() != null
                            && engine.getChaosPicker().lastDecision().hasMove(),
                    "lastDecision 为空");
            System.out.println("chaos-smoke: " + engine.getChaosPicker().lastDecision().describe());
        } finally {
            engine.close();
        }
    }
}
