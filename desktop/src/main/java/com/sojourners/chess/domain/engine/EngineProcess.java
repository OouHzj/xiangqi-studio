package com.sojourners.chess.domain.engine;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 引擎进程与它的三条管道。唯一职责：把命令写进 stdin、把 stdout 解析成事件投递出去、
 * 把 stderr 抽走。
 *
 * <p>相对旧 {@code Engine} 的构造与 close，这里修了三件事，都不改变发给引擎的字节：
 * <ol>
 *   <li><b>stderr 被持续读走。</b>旧实现拿到进程后从不读 stderr，引擎往 stderr 写满
 *       管道缓冲（Windows 上约 4KB）就会整体卡死。现实现里引擎只在 stdout 上说话，
 *       所以任何走 stderr 的报错都是静默死锁。
 *   <li><b>close() 不再 interrupt reader。</b>阻塞在 {@code readLine()} 上的线程
 *       对 interrupt 没有反应，旧代码那一句只会让线程泄漏；改成 quit → waitFor →
 *       destroy → destroyForcibly。
 *   <li><b>quit 只在进程还活着时发。</b>与旧行为一致，但把"发完就撤"的顺序固定下来。
 * </ol>
 *
 * <p><b>为什么沿用 {@code Runtime.exec(String)} 而不改 {@code ProcessBuilder}</b>：
 * 看着像该改——单字符串按空白切 token 是公认的老坑。实测推翻了改动的两个前提
 * （两条事实都由 {@code EngineProcessTest} 钉住，换 JDK 或 Windows 版本会红）：
 * <ul>
 *   <li>路径含空格：两种 API <b>都</b>能启动，"旧实现用不了空格路径"是错的；</li>
 *   <li>路径里内嵌参数：{@code Runtime.exec} 能启动，单元素 {@code ProcessBuilder}
 *       反而 {@code CreateProcess error=2}。</li>
 * </ul>
 * 也就是说换过去只会减少能力、零收益。{@code engineAdd.fxml} 的 {@code pathText}
 * 是可编辑 TextField，内嵌参数这条路用户真能敲出来，所以保留原调用。
 */
public final class EngineProcess implements AutoCloseable {

    private static final long QUIT_GRACE_SECONDS = 2L;

    private final Process process;
    private final BufferedWriter writer;
    private final Charset charset;
    private final Consumer<List<EngineEvent>> sink;
    private final Consumer<String> rawStdoutLine;
    private final Consumer<String> stderrLine;
    private final Thread stdoutPump;
    private final Thread stderrPump;
    private volatile boolean closed;

    /**
     * @param rawStdoutLine 每一行引擎原始输出。旧 {@code Engine:79} 会把它们全部
     *                      {@code System.out.println} 出来；那是可观测行为，
     *                      在阶段 4 的日志统一收编之前必须原样保留，所以这里开一个口子。
     */
    public EngineProcess(String commandLine, File workingDir, Charset charset,
                         Consumer<List<EngineEvent>> sink, Consumer<String> rawStdoutLine,
                         Consumer<String> stderrLine)
            throws IOException {
        this.charset = charset;
        this.sink = sink;
        this.rawStdoutLine = rawStdoutLine;
        this.stderrLine = stderrLine;
        this.process = EngineConfig.BUILTIN_PATH.equals(commandLine) ? startBuiltIn() : startLegacy(commandLine, workingDir);
        this.writer = new BufferedWriter(
                new OutputStreamWriter(process.getOutputStream(), charset));
        this.stdoutPump = Thread.ofVirtual().name("engine-stdout").start(this::pumpStdout);
        this.stderrPump = Thread.ofVirtual().name("engine-stderr").start(this::pumpStderr);
    }

    /**
     * 与旧 {@code Engine:72} 同一个调用，一字未改。{@code Runtime.exec(String)} 自 18 起
     * 标记弃用，弃用理由正是本类上方实测过的那两条语义——在这里它们是要保留的行为。
     */
    @SuppressWarnings("deprecation")
    private static Process startLegacy(String commandLine, File workingDir) throws IOException {
        return Runtime.getRuntime().exec(commandLine, null, workingDir);
    }

    private static Process startBuiltIn() throws IOException {
        try {
            File code = new File(hsh.ou.zz.LocalEngineMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File java = new File(System.getProperty("java.home"), File.separatorChar == '\\' ? "bin/java.exe" : "bin/java");
            return new ProcessBuilder(java.getAbsolutePath(), "-cp", code.getAbsolutePath(), "hsh.ou.zz.LocalEngineMain").start();
        } catch (java.net.URISyntaxException e) { throw new IOException(e); }
    }

    private void pumpStdout() {
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(process.getInputStream(), charset))) {
            // 只以 EOF 收尾，不看 closed：子进程退出后管道里已写入的字节仍然可读，
            // 提前退出会把 uciok/readyok 这类临死前的应答丢掉。旧实现的 reader 线程
            // 也读不到 interrupt（阻塞在 readLine 上），实际行为就是读到 EOF，
            // 所以这样反而更贴近旧行为。
            String line;
            while ((line = in.readLine()) != null) {
                rawStdoutLine.accept(line);
                List<EngineEvent> events = EngineLineParser.parse(line);
                if (!events.isEmpty()) {
                    sink.accept(events);
                }
            }
        } catch (IOException e) {
            if (!closed) {
                stderrLine.accept("stdout 读取中断: " + e);
            }
        }
    }

    private void pumpStderr() {
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(process.getErrorStream(), charset))) {
            String line;
            while ((line = in.readLine()) != null) {
                stderrLine.accept(line);
            }
        } catch (IOException e) {
            // 进程退出后读 stderr 抛异常属正常收尾
        }
    }

    /** 一行命令。行分隔符由 UciCodec 决定，与旧实现发到 stdin 的字节保持一致。 */
    public void send(String command) throws IOException {
        writer.write(command + UciCodec.lineSeparator());
        writer.flush();
    }

    public boolean isAlive() {
        return process.isAlive();
    }

    public long pid() {
        return process.pid();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (process.isAlive()) {
                send(UciCodec.quit());
            }
        } catch (IOException ignored) {
            // 管道已断，直接进销毁
        }
        try {
            if (!process.waitFor(QUIT_GRACE_SECONDS, TimeUnit.SECONDS)) {
                process.destroy();
                if (!process.waitFor(QUIT_GRACE_SECONDS, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        closeQuietly(writer);
        // 不 interrupt 两个 pump：它们阻塞在 readLine 上，interrupt 无效；
        // 进程死后 readLine 会拿到 EOF 自然退出。
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (IOException ignored) {
            // 收尾阶段的关闭异常没有可操作意义
        }
    }
}
