package com.sojourners.chess.domain.engine;

import com.sojourners.chess.enginee.FakeEngine;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link EngineProbe} 的协议探测。跑的是真子进程，所以这条同时是
 * "探测不再冻 UI" 的回归——旧实现在调用线程上睡两个 1 秒。
 */
class EngineProbeTest {

    private static final Path DIR = Path.of("target", "engine-probe").toAbsolutePath();

    private static String engineCommand(String... extraFlags) throws Exception {
        Files.createDirectories(DIR);
        Path log = Files.createTempFile(DIR, "cmds", ".txt");
        Path reply = Files.createTempFile(DIR, "reply", ".txt");
        Files.write(reply, List.of(), StandardCharsets.UTF_8);
        String javaExe = ProcessHandle.current().info().command()
                .orElseThrow(() -> new IllegalStateException("拿不到当前 JVM 路径"));
        Path wrapper = Files.createTempFile(DIR, "fake", ".cmd");
        StringBuilder flags = new StringBuilder();
        for (String f : extraFlags) {
            flags.append(' ').append(f);
        }
        Files.writeString(wrapper, """
                @echo off
                "%s" -cp "%s" %s "%s" "%s"%s
                """.formatted(javaExe, System.getProperty("java.class.path"),
                FakeEngine.class.getName(), log.toAbsolutePath(), reply.toAbsolutePath(), flags),
                StandardCharsets.UTF_8);
        return wrapper.toAbsolutePath().toString();
    }

    @Test
    void detectsUciAndCollectsOptionsWithoutBlockingTheCaller() throws Exception {
        LinkedHashMap<String, String> options = new LinkedHashMap<>();

        long start = System.nanoTime();
        var future = EngineProbe.probe(engineCommand(), options);
        long returnedAfter = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertTrue(returnedAfter < 250,
                "probe 在调用线程上等了 " + returnedAfter + "ms——BC-4 的冻 UI 又回来了");

        assertEquals("uci", future.get(15, TimeUnit.SECONDS));
        // Threads / Hash 由设置界面管，旧实现就跳过，这里照旧。
        assertTrue(options.containsKey("MultiPV"), "没收到 option 默认值: " + options);
        assertTrue(options.containsKey("EvalFile"), "字符串型 option 没收上来: " + options);
        assertEquals("1", options.get("MultiPV"));
        assertEquals("fake.nnue", options.get("EvalFile"));
        assertFalse(options.containsKey("Threads"), "Threads 应当被跳过");
        assertFalse(options.containsKey("Hash"), "Hash 应当被跳过");
    }

    /**
     * 只认 ucci 的引擎：第一拍 uci 等满 1 秒没回音，第二拍才判出来。
     * 这个"先后顺序"是可观测行为（两种协议都答的引擎会被判成 uci），所以必须留住。
     */
    @Test
    void fallsBackToUcciOnlyAfterTheFirstPhaseExpires() throws Exception {
        long start = System.nanoTime();
        String protocol = EngineProbe.probe(engineCommand("--ucci-only"), new LinkedHashMap<>())
                .get(15, TimeUnit.SECONDS);
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertEquals("ucci", protocol);
        assertTrue(took >= 1000, "uci 那一拍没等满就该判 ucci 了？耗时 " + took + "ms");
        assertTrue(took < 1900, "两拍都等满了，第二拍拿到 ucciok 后没有立刻返回：" + took + "ms");
    }

    @Test
    void unreadablePathIsReportedAsNotAnEngine() throws Exception {
        String bogus = DIR.resolve("definitely-not-here.exe").toAbsolutePath().toString();

        assertNull(EngineProbe.probe(bogus, new LinkedHashMap<>()).get(15, TimeUnit.SECONDS),
                "起不来的文件应当返回 null，而不是抛到调用方");
    }

    /**
     * 引擎只往 stderr 说话、stdout 上一个字都不回：旧实现从不读 stderr，
     * 管道填满后卡住、最后报"无效引擎"。这里灌 200KB 验证探测不再因此误判。
     */
    @Test
    void aSilentEngineThatOnlyWritesStderrStillGetsJudged() throws Exception {
        String protocol = EngineProbe.probe(engineCommand("--spam-stderr"), new LinkedHashMap<>())
                .get(20, TimeUnit.SECONDS);

        assertEquals("uci", protocol,
                "stderr 没被抽走的话，探测会超时判成 null——BC-8 在探测路径上又犯了一次");
    }
}
