package com.sojourners.chess.enginee;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 测试用假 UCI 引擎：把收到的每一行命令写进 args[0]，并按 args[1] 指向的脚本吐回固定输出。
 *
 * <p>它存在的理由是给"现实现到底往 stdin 写了什么字节"提供可对比基准。阶段 2 的
 * codec 差分全部以它录下的转录为准，而不是以谁手推的期望值为准。
 *
 * <p>必须是独立真进程：只有跨进程才拿得到逐字节的管道内容。
 */
public class FakeEngine {

    public static void main(String[] args) throws Exception {
        String commandLog = args[0];
        String replyScript = args.length > 1 ? args[1] : null;
        // 第 3 个参数起是可选开关，位置不固定（EngineProbe 的参数化测试要从命令行外面传进来）。
        boolean spamStderr = false;
        boolean ucciOnly = false;
        for (int i = 2; i < args.length; i++) {
            if ("--spam-stderr".equals(args[i])) {
                spamStderr = true;
            } else if ("--ucci-only".equals(args[i])) {
                ucciOnly = true;
            }
        }

        PrintWriter log = new PrintWriter(
                new OutputStreamWriter(new FileOutputStream(commandLog), StandardCharsets.UTF_8), true);
        PrintWriter out = new PrintWriter(
                new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true);

        if (spamStderr) {
            // 灌满 stderr。Windows 的管道缓冲约 4KB，没人读的话这一句就永久阻塞——
            // 正是旧 Engine 从不读 stderr 时会死锁的场景。灌完之后才说话。
            StringBuilder blob = new StringBuilder(200_000);
            for (int i = 0; i < 20_000; i++) {
                blob.append("stderr line ").append(i).append('\n');
            }
            System.err.print(blob);
            System.err.flush();
            // 灌完 stderr 才说话。若没人抽 stderr，上面那句就阻塞了，这行永远到不了 stdout，
            // 测试就会超时——这就是"死锁被修好"的判据。
            out.println("bestmove b0c2");
            out.flush();
        }

        BufferedReader in = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8));

        String line;
        while ((line = in.readLine()) != null) {
            log.println(line);
            log.flush();
            if ("quit".equals(line)) {
                // 必须在这里主动退出：Engine.close() 是先 destroy() 掉中间那层 cmd.exe
                // 再关 writer，所以 stdin EOF 永远到不了。不主动退，孙进程就留着继承了
                // 测试 JVM 的 stdout 句柄，surefire 会一直等下去而整个 mvn test 卡死。
                break;
            }
            if ("uci".equals(line) && !ucciOnly) {
                out.println("id name fake");
                // 探测要收 setoption 默认值，同时要跳过 Threads / Hash（那两项由设置界面管）。
                out.println("option name MultiPV type spin default 1 min 1 max 99");
                out.println("option name Threads type spin default 1 min 1 max 64");
                out.println("option name Hash type spin default 16 min 1 max 1048576");
                out.println("option name EvalFile type string default fake.nnue");
                out.println("uciok");
            } else if ("ucci".equals(line) && ucciOnly) {
                out.println("id name fake-ucci");
                out.println("ucciok");
            } else if ("isready".equals(line)) {
                out.println("readyok");
            } else if (line.startsWith("go") && replyScript != null) {
                List<String> replies = Files.readAllLines(Path.of(replyScript), StandardCharsets.UTF_8);
                for (String reply : replies) {
                    if (!reply.isBlank()) {
                        out.println(reply);
                    }
                }
            }
        }
        log.close();
        System.exit(0);
    }
}
