package com.sojourners.chess.domain.engine;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 探测一个可执行文件是不是引擎、说的是哪种协议。返回 {@code "uci"} / {@code "ucci"}，
 * 认不出返回 {@code null}；<b>不在调用线程上等待</b>（BC-4）。
 *
 * <p>取代 {@code Engine.test(...)}。旧写法有三处问题，都在这里顺带解决：
 * <ol>
 *   <li>{@code Thread.sleep(1000)} 连着两次，而它被 FXML 按钮直接调用——每选一次引擎
 *       冻住界面约 2 秒（这就是 BC-4）。</li>
 *   <li>从不读 stderr：引擎若往 stderr 说话，管道填满就卡住，探测超时、报"无效引擎"。
 *       与 BC-8 同源，只是换了个地方。</li>
 *   <li>{@code finally} 里无条件 {@code h.isAlive()}，而 {@code h} 要等
 *       {@code Runtime.exec} 成功之后才赋值——启动失败时这里先抛 NPE。</li>
 * </ol>
 *
 * <p>等待窗口与旧行为一致：先 {@code uci} 等 1 秒，没有回音再 {@code ucci} 等 1 秒。
 * 这个顺序是可观测行为（两种协议都认的引擎会被判成 uci），所以没改。
 */
public final class EngineProbe {

    private static final long PHASE_MILLIS = 1000L;
    private static final long POLL_MILLIS = 25L;

    private EngineProbe() {
    }

    /**
     * @param options 非 null 时，边探测边把引擎自报的 setoption 默认值填进去。
     *                沿用旧实现的口径：跳过 {@code Threads} 与 {@code Hash}（那两项由设置界面管）。
     */
    public static CompletableFuture<String> probe(String commandLine,
                                                  LinkedHashMap<String, String> options) {
        CompletableFuture<String> future = new CompletableFuture<>();
        Thread.ofVirtual().name("engine-probe").start(() -> {
            AtomicReference<String> protocol = new AtomicReference<>();
            try (EngineProcess p = new EngineProcess(commandLine, null, StandardCharsets.UTF_8,
                    events -> { },
                    raw -> onLine(raw, options, protocol),
                    err -> { })) {
                p.send("uci");
                String found = await(protocol, PHASE_MILLIS);
                if (found != null) {
                    future.complete(found);
                    return;
                }
                p.send(UciCodec.handshake("ucci"));
                future.complete(await(protocol, PHASE_MILLIS));
            } catch (Throwable t) {
                // 起不来、读不动、超时都不算异常结果：旧实现同样是"返回 null + 打一行栈"。
                t.printStackTrace();
                future.complete(null);
            }
        });
        return future;
    }

    private static String await(AtomicReference<String> protocol, long millis)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < deadline) {
            String seen = protocol.get();
            if (seen != null) {
                return seen;
            }
            Thread.sleep(POLL_MILLIS);
        }
        return protocol.get();
    }

    /** 一行原始输出。识别握手回音，并顺手收 option 默认值。 */
    private static void onLine(String line, Map<String, String> options,
                               AtomicReference<String> protocol) {
        if ("uciok".equals(line)) {
            protocol.compareAndSet(null, "uci");
        } else if ("ucciok".equals(line)) {
            protocol.compareAndSet(null, "ucci");
        }
        collectOption(line, options);
    }

    /**
     * 逐字照旧：{@code split("name|type|default")} 取第 1、3 段，值再取第一个空格之前。
     *
     * <p>这里没做"更稳健"的改写。旧实现对畸形 option 行会抛 AIOOBE，但那是被
     * {@code catch (Exception)} 吞掉的，改成宽容解析会悄悄多出若干条 options。
     */
    private static void collectOption(String line, Map<String, String> options) {
        if (options == null || !(line.startsWith("option") && line.contains("name")
                && line.contains("type") && line.contains("default")
                && !line.contains("Threads") && !line.contains("Hash"))) {
            return;
        }
        String[] parts = line.split("name|type|default");
        options.put(parts[1].trim(), parts[3].trim().split(" ")[0]);
    }
}
