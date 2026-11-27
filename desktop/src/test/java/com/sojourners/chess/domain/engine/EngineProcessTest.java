package com.sojourners.chess.domain.engine;

import com.sojourners.chess.enginee.FakeEngine;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 证明 stderr 被持续抽走。旧 {@code Engine} 拿到进程后从不读 stderr，
 * 引擎只要往 stderr 写满管道缓冲（Windows 约 4KB）就整体卡死——
 * 这里用 200KB 把它复现出来，再证明新实现不卡。
 */
class EngineProcessTest {

    private static final Path DIR = Path.of("target", "engine-process").toAbsolutePath();

    /** 本轮的命令日志文件：commandFor 负责创建，测试负责读回。 */
    private static Path currentLog;

    /**
     * 造一个假引擎的可执行路径。必须是 .cmd 包装：真正的命令行（java.exe + 含空格与分号的
     * 超长 classpath + 两个参数）没法塞进单个 token，见 {@code TranscriptCapture} 的同类说明。
     *
     * <p>末尾的 {@code %*} 是把包装自身收到的参数转发给 java——
     * {@code embeddedArgumentsReachTheEngine} 要靠它验证"引擎路径里内嵌参数"这条路。
     *
     * @param spamStderr 是否把 {@code --spam-stderr} 直接写进包装（走"路径无参数"那条路）
     */
    private static String commandFor(boolean spamStderr) throws Exception {
        return commandFor(spamStderr, DIR);
    }

    private static String commandFor(boolean spamStderr, Path dir) throws Exception {
        Files.createDirectories(dir);
        Path log = Files.createTempFile(dir, "cmds", ".txt");
        Path reply = Files.createTempFile(dir, "reply", ".txt");
        Files.write(reply, List.of(), StandardCharsets.UTF_8);
        currentLog = log;

        String javaExe = ProcessHandle.current().info().command()
                .orElseThrow(() -> new IllegalStateException("拿不到当前 JVM 路径"));
        Path wrapper = Files.createTempFile(dir, "fake", ".cmd");
        String extra = spamStderr ? " --spam-stderr" : "";
        Files.writeString(wrapper, """
                @echo off
                "%s" -cp "%s" %s "%s" "%s"%s %%*
                """.formatted(javaExe, System.getProperty("java.class.path"),
                FakeEngine.class.getName(), log.toAbsolutePath(), reply.toAbsolutePath(), extra),
                StandardCharsets.UTF_8);
        return wrapper.toAbsolutePath().toString();
    }

    @Test
    void drainsStderrSoAChattyEngineCannotDeadlock() throws Exception {
        String cmd = commandFor(true);
        AtomicInteger stderrLines = new AtomicInteger();
        List<EngineEvent> received = new CopyOnWriteArrayList<>();

        try (EngineProcess p = new EngineProcess(cmd, DIR.toFile(), StandardCharsets.UTF_8,
                received::addAll, line -> { }, line -> stderrLines.incrementAndGet())) {

            long deadline = System.currentTimeMillis() + 30_000;
            while (System.currentTimeMillis() < deadline && received.isEmpty()) {
                Thread.sleep(50);
            }
        }

        assertEquals(1, received.size(), "没收到引擎事件——要么死锁了要么解析断了。stderr 行数="
                + stderrLines.get());
        EngineEvent.BestMove bm = (EngineEvent.BestMove) received.get(0);
        assertEquals("b0c2", bm.first());
        assertTrue(stderrLines.get() > 10_000,
                "stderr 没被抽干，只读到 " + stderrLines.get() + " 行");
    }

    @Test
    void commandsReachStdinAndCloseIsIdempotent() throws Exception {
        String cmd = commandFor(false);
        List<String> raw = new CopyOnWriteArrayList<>();

        EngineProcess p = new EngineProcess(cmd, DIR.toFile(), StandardCharsets.UTF_8,
                e -> { }, raw::add, s -> { });
        p.send("uci");
        p.send("isready");
        p.close();
        p.close();                       // 二次 close 不得抛

        List<String> got = Files.readAllLines(currentLog, StandardCharsets.UTF_8).stream()
                .filter(s -> !s.isBlank()).toList();
        assertTrue(got.contains("uci"), got.toString());
        assertTrue(got.contains("isready"), got.toString());
        assertTrue(got.contains("quit"), "close() 应当先发 quit: " + got);
        assertFalse(p.isAlive(), "进程应当已退出");
        // 读管道的是一条虚拟线程，close() 不等它——那是旧行为，改成等待会在 FX 线程上
        // 引入最长 1s 的阻塞。所以这里自己给它一个有界的收尾窗口。
        await(() -> raw.contains("uciok") && raw.contains("readyok"),
                "原始行没被回显: " + raw);
    }

    /** 路径含空格的引擎能不能启动。旧 API 能，这里要求新实现同样能。 */
    @Test
    void spacedEnginePathStillLaunches() throws Exception {
        String cmd = commandFor(false, DIR.resolve("space dir"));

        List<String> raw = new CopyOnWriteArrayList<>();
        try (EngineProcess p = new EngineProcess(cmd, DIR.toFile(), StandardCharsets.UTF_8,
                e -> { }, raw::add, s -> { })) {
            p.send("uci");
            await(() -> raw.contains("uciok"), "含空格的引擎路径起不来或没回应: " + raw);
        }
    }

    /**
     * 用户往 {@code pathText} 里手敲"路径 + 空格 + 参数"时，参数必须真的送到引擎。
     * 这条同时钉住"不要改成单元素 ProcessBuilder"——见 EngineProcess 类注释。
     */
    @Test
    void embeddedArgumentsReachTheEngine() throws Exception {
        // 与 drainsStderr... 那条的唯一区别就是这个参数是从外面拼进命令行的，
        // 而那条是预先写死在包装脚本里的。
        String cmd = commandFor(false, DIR) + " --spam-stderr";
        AtomicInteger stderrLines = new AtomicInteger();

        try (EngineProcess p = new EngineProcess(cmd, DIR.toFile(), StandardCharsets.UTF_8,
                e -> { }, s -> { }, line -> stderrLines.incrementAndGet())) {
            await(() -> stderrLines.get() > 10_000,
                    "命令行里的参数没送到引擎，stderr 只读到 " + stderrLines.get() + " 行");
        }

        // 反面事实：同一串交给单元素 ProcessBuilder 就是 error=2。这正是当初误判
        // "该换成 ProcessBuilder"的地方，留在这里防止被再次"现代化"。
        IOException thrown = assertThrows(IOException.class, () -> new ProcessBuilder(cmd).start(),
                "ProcessBuilder 单元素语义若已改变，EngineProcess 类注释的实测结论要重做");
        assertTrue(thrown.getMessage().contains("CreateProcess"), thrown.getMessage());
    }

    private static void await(BooleanSupplier condition, String message) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < deadline && !condition.getAsBoolean()) {
            Thread.sleep(50);
        }
        assertTrue(condition.getAsBoolean(), message);
    }

    // 原本还想加一条 workingDirectoryIsHonoured，但它的断言（取个父目录问它在不在）
    // 恒真、什么都不验证，删掉了。工作目录确实被用上这点，已由上面两个测试
    // 把 DIR 作为 workingDir 传入并成功起进程、写到日志来覆盖。
}
