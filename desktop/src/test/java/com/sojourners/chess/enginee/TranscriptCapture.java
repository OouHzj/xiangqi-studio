package com.sojourners.chess.enginee;

import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.model.ThinkData;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 把现实现的 {@link Engine} 接到 {@link FakeEngine} 上，录下它发出的每一行命令。
 *
 * <p>用途是给阶段 2 的协议层重构提供【改之前】的基准转录。执行顺序有讲究：
 * 必须先跑通本类的测试确立基线，再去动 Engine 的实现。
 *
 * <p>为什么中间要隔一层 {@code .cmd}：{@code Engine:72} 用的是
 * {@code Runtime.exec(String, null, PathUtils.getParentDir(path))}，而后者是
 * {@code new File(path).getParentFile()} —— 拿整条字符串的"最后一个分隔符之前"当工作目录。
 * 直接把 {@code java.exe -cp <长classpath> FakeEngine ...} 塞进 path 里，那段前缀
 * 含空格与分号，不是合法目录，CreateProcess 报 error=267。
 * 把参数收进一个 {@code .cmd} 就只剩一个不含空格的 token，父目录真实存在（已实测可启动）。
 */
public final class TranscriptCapture implements EngineCallBack, AutoCloseable {

    private static final Path DIR = Path.of("target", "fake-engine").toAbsolutePath();

    private final List<String> bestMoves = new CopyOnWriteArrayList<>();
    private final List<ThinkData> details = new CopyOnWriteArrayList<>();
    private final List<List<BookData>> bookResults = new CopyOnWriteArrayList<>();
    private final Path commandLog;
    /**
     * 非 final：Engine 的回调必须在构造它时就传进来，而回调对象就是本类自己，
     * 于是形成构造顺序上的环。这里先以 null 构造本类、再回填 engine。
     * 三个回调只写线程安全的列表，早于回填被调到也无害。
     */
    private Engine engine;

    private TranscriptCapture(Path commandLog) {
        this.commandLog = commandLog;
    }

    public static TranscriptCapture start(String... cannedReplies) throws Exception {
        Files.createDirectories(DIR);
        Files.deleteIfExists(DIR.resolve("proven.txt"));
        Path log = Files.createTempFile(DIR, "cmds", ".txt");
        Path reply = Files.createTempFile(DIR, "reply", ".txt");
        List<String> replies = cannedReplies.length == 0
                ? List.of("info depth 12 seldepth 18 score cp 34 nodes 12345 nps 67890 "
                        + "time 300 multipv 1 pv b0c2 h7g7",
                        "bestmove b0c2 ponder h7g7")
                : List.of(cannedReplies);
        Files.write(reply, replies, StandardCharsets.UTF_8);

        String javaExe = ProcessHandle.current().info().command()
                .orElseThrow(() -> new IllegalStateException("拿不到当前 JVM 路径"));
        Path wrapper = DIR.resolve("fake-engine.cmd");
        Files.writeString(wrapper, """
                @echo off
                "%s" -cp "%s" %s "%s" "%s"
                """.formatted(javaExe, System.getProperty("java.class.path"),
                FakeEngine.class.getName(), log.toAbsolutePath(), reply.toAbsolutePath()),
                StandardCharsets.UTF_8);

        // Engine 只看得到这一个 token，且不含空格；它的父目录确实存在。
        String oneTokenCommand = wrapper.toString().replace('\\', '/');
        EngineConfig ec = new EngineConfig("fake", oneTokenCommand, "uci", new LinkedHashMap<>());
        TranscriptCapture cap = new TranscriptCapture(log);
        cap.engine = new Engine(ec, cap);
        return cap;
    }

    public Engine engine() {
        return engine;
    }

    /** 假引擎收到的命令行，顺序即发出顺序。 */
    public List<String> commandsReceived() throws IOException {
        if (!Files.exists(commandLog)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(commandLog, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                out.add(line);
            }
        }
        return Collections.unmodifiableList(out);
    }

    public List<String> awaitCommands(long timeoutMillis) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        List<String> commands = commandsReceived();
        while (commands.isEmpty() && System.nanoTime() - deadline < 0) {
            Thread.sleep(25);
            commands = commandsReceived();
        }
        return commands;
    }

    /** 轮询直到出现第一个 bestmove，或超时。返回是否等到。 */
    public boolean awaitBestMove(long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline && bestMoves.isEmpty()) {
            Thread.sleep(25);
        }
        return !bestMoves.isEmpty();
    }

    public List<String> bestMoves() {
        return Collections.unmodifiableList(bestMoves);
    }

    public List<ThinkData> details() {
        return Collections.unmodifiableList(details);
    }

    public List<List<BookData>> bookResults() {
        return Collections.unmodifiableList(bookResults);
    }

    @Override
    public void bestMove(String first, String second) {
        bestMoves.add(first + "|" + second);
    }

    @Override
    public void thinkDetail(ThinkData td) {
        details.add(td);
    }

    @Override
    public void showBookResults(List<BookData> list) {
        bookResults.add(list);
    }

    @Override
    public void close() {
        if (engine != null) {
            engine.close();
        }
    }
}
