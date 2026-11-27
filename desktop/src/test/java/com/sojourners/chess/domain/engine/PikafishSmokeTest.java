package com.sojourners.chess.domain.engine;

import com.sojourners.chess.domain.engine.Engine;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 拿真引擎跑一遍完整链路。只有这一条测试能证明 {@link EngineProcess} 面对的是
 * 一个<em>真的</em>会分多帧吐 info、会在 stderr 上写日志、会读 setoption 的对手；
 * 假引擎只证明了我们自己喂给它的那些字节。
 *
 * <p>依赖仓库外的二进制，所以打了 tag 默认排除。开跑：
 * {@code mvn -o test -Pengine-smoke}，或指定路径
 * {@code -Dtchess.engine=D:/engines/pikafish.exe}。找不到引擎时按 skip 处理，
 * 不算失败——否则离线机器上 verify 链就断了。
 */
@Tag("engine-smoke")
class PikafishSmokeTest {

    /** 本机正式版目录。<b>路径里带空格</b>，正好把 EngineProcess 类注释那条实测走一遍。 */
    private static final String FALLBACK = "E:/tchess_V1.9/皮卡鱼 20260131/pikafish-avx2.exe";

    private static final String INITIAL_FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    private static Path engine() {
        String fromProp = System.getProperty("tchess.engine");
        if (fromProp == null || fromProp.isBlank()) {
            fromProp = System.getenv("TCHESS_ENGINE");
        }
        return Path.of(fromProp == null || fromProp.isBlank() ? FALLBACK : fromProp)
                .toAbsolutePath();
    }

    @Test
    void realEngineCompletesHandshakeSearchAndExit() throws Exception {
        Path exe = engine();
        Assumptions.assumeTrue(Files.isRegularFile(exe), "找不到引擎二进制，跳过：" + exe);

        List<EngineEvent> events = new CopyOnWriteArrayList<>();
        List<String> raw = new CopyOnWriteArrayList<>();
        List<String> err = new CopyOnWriteArrayList<>();
        EngineProcess p = new EngineProcess(exe.toString(), exe.getParent().toFile(),
                StandardCharsets.UTF_8, events::addAll, raw::add, err::add);
        try {
            p.send(UciCodec.handshake("uci"));
            await(() -> raw.contains("uciok"), "UCI 握手没完成，原始行=" + head(raw));
            assertTrue(raw.stream().anyMatch(s -> s.startsWith("id name")),
                    "引擎没报 id name：" + head(raw));

            p.send(UciCodec.isReady());
            await(() -> raw.contains("readyok"), "isready 没等到 readyok");

            p.send(UciCodec.position(INITIAL_FEN, List.of()));
            p.send(UciCodec.go(Engine.AnalysisModel.FIXED_TIME, 500, ""));
            await(() -> !bestMoves(events).isEmpty(), "500ms 搜索没回 bestmove");

            EngineEvent.BestMove bm = bestMoves(events).get(0);
            assertTrue(bm.first().matches("[a-i][0-9][a-i][0-9]"),
                    "bestmove 不是合法 ICCS 坐标：" + bm.first());
            List<EngineEvent.Info> infos = events.stream()
                    .filter(e -> e instanceof EngineEvent.Info)
                    .map(e -> (EngineEvent.Info) e).toList();
            assertFalse(infos.isEmpty(), "500ms 搜索一行 info 都没解析出来（原始行 " + raw.size()
                    + " 行，stderr " + err.size() + " 行）");
            assertTrue(infos.stream().anyMatch(i -> i.data().getDetail() != null
                            && !i.data().getDetail().isEmpty()),
                    "真引擎的 info 行解析出来 pv 明细为空——行解析器只喂假引擎是不够的");
            assertTrue(infos.stream().anyMatch(i -> i.data().getDepth() != null),
                    "没有一行带 depth，标志状态机可能又和真引擎的字段顺序分叉了");
        } finally {
            p.close();
        }

        await(() -> !p.isAlive(), "quit 之后引擎进程还在");
        // close() 之后不再有新行；此刻记一下 stderr 规模，供排查（真引擎确实会写）。
        System.out.println("engine-smoke: raw=" + raw.size() + " 行, stderr=" + err.size()
                + " 行, events=" + events.size() + " 个");
    }

    private static List<EngineEvent.BestMove> bestMoves(List<EngineEvent> events) {
        return events.stream().filter(e -> e instanceof EngineEvent.BestMove)
                .map(e -> (EngineEvent.BestMove) e).toList();
    }

    private static String head(List<String> raw) {
        return String.join(" / ", raw.subList(0, Math.min(8, raw.size())));
    }

    private static void await(BooleanSupplier condition, String message)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline && !condition.getAsBoolean()) {
            Thread.sleep(50);
        }
        assertTrue(condition.getAsBoolean(), message);
    }
}
