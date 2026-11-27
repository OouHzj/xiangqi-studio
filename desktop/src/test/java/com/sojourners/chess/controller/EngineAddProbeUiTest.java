package com.sojourners.chess.controller;

import com.sojourners.chess.enginee.FakeEngine;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BC-4 的那一次人工点击，用测试顶掉。
 *
 * <p>无头测试能证明 {@link EngineProbe} 不阻塞、认协议正确；证明不了的是
 * "异步结果回到 FX 线程之后，控件真的被更新了"。这一步原来只能靠人点一次
 * 添加引擎对话框——但那个文件选择框是模态的，脚本点不动。所以控制器留了
 * {@code probeEngineFile(File)} 这个口子，本类直接走 FXML 装载真实控件来验。
 *
 * <p>线程归属是靠在控件上挂监听器看的：值被改动的那一刻在哪个线程，就说明了谁改的。
 * 假如将来有人把 {@code fx.publish} 拿掉、让回调留在探测线程上跑，这里会先红，
 * 而不是等界面偶发炸在 JavaFX 线程检查上。
 */
class EngineAddProbeUiTest {

    private static final Path DIR = Path.of("target", "engine-add-probe").toAbsolutePath();

    @BeforeAll
    static void startToolkit() throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        try {
            Platform.startup(up::countDown);
        } catch (IllegalStateException alreadyUp) {
            up.countDown();
        }
        assertTrue(up.await(20, TimeUnit.SECONDS), "JavaFX 工具包起不来");
        EngineAddController.ec = null;
    }

    private static File fakeEngineWrapper(String... extraFlags) throws Exception {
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
        return wrapper.toFile();
    }

    @Test
    void probeResultLandsOnTheFxThreadAndFillsTheControls() throws Exception {
        File engine = fakeEngineWrapper();
        AtomicReference<Scene> loaded = new AtomicReference<>();
        runOnFx(() -> loaded.set(load()));
        Scene scene = loaded.get();

        AtomicReference<String> changedOn = new AtomicReference<>();
        runOnFx(() -> scene.protocol.textProperty().addListener(
                (o, old, neu) -> changedOn.set(Thread.currentThread().getName())));

        runOnFx(() -> scene.controller.probeEngineFile(engine));
        await(() -> "uci".equals(scene.protocol.getText()));

        assertEquals("uci", scene.protocol.getText(), "协议没落进控件");
        assertEquals("JavaFX Application Thread", changedOn.get(),
                "protocolText 是在 " + changedOn.get() + " 上被改的——异步回调没收进 FX 线程");

        AtomicReference<Integer> rowCount = new AtomicReference<>();
        runOnFx(() -> rowCount.set(scene.options.getItems().size()));
        assertTrue(rowCount.get() >= 2,
                "options 列表没被填上（只有 " + rowCount.get() + " 行）");
        AtomicReference<String> keys = new AtomicReference<>();
        runOnFx(() -> keys.set(scene.options.getItems().stream()
                .map(e -> e.getKey() + "=" + e.getValue()).reduce("", (a, b) -> a + "," + b)));
        assertTrue(keys.get().contains("MultiPV=1"), "缺 MultiPV: " + keys.get());
        assertTrue(keys.get().contains("EvalFile=fake.nnue"), "缺 EvalFile: " + keys.get());
        assertTrue(!keys.get().contains("Threads"), "Threads 不该出现在列表里: " + keys.get());
        assertTrue(!keys.get().contains("Hash"), "Hash 不该出现在列表里: " + keys.get());
    }

    /**
     * 探测这 1~2 秒里换了文件，旧结果必须作废。
     *
     * <p>用两个<b>都能探出结果</b>的引擎（一个只认 uci、一个只认 ucci），而不是"引擎 + 不存在的路径"：
     * 后者会走到 null 分支弹错误框（BC-16 之后真会 show 了），模态对话框在测试里没人点，
     * 会把 FX 线程钉死。这样写还顺带把断言变强了——结果必须是后一次的 "ucci"，
     * 而不是"看起来没变"的空值。
     *
     * <p>刻意不用 sleep 卡时序：两种到达顺序下正确答案都唯一，换机器不会随机红。
     */
    @Test
    void aStaleProbeResultIsDiscarded() throws Exception {
        File uciEngine = fakeEngineWrapper();
        File ucciEngine = fakeEngineWrapper("--ucci-only");
        AtomicReference<Scene> loaded = new AtomicReference<>();
        runOnFx(() -> loaded.set(load()));
        Scene scene = loaded.get();

        runOnFx(() -> {
            scene.controller.probeEngineFile(uciEngine);
            scene.controller.probeEngineFile(ucciEngine);
        });
        await(() -> "ucci".equals(scene.protocol.getText()));

        assertEquals(ucciEngine.getPath(), scene.path.getText());
        assertEquals("ucci", scene.protocol.getText(),
                "协议不是最后一次选择的结果——上一个引擎的迟到回音漏进了界面");
    }

    /** runLater 投递后等它真的跑过一次；跑不完就把测试判失败，而不是静默死等。 */
    private static final class CountLatch {
        private final java.util.concurrent.Semaphore sem = new java.util.concurrent.Semaphore(0);

        void release() {
            sem.release();
        }

        void awaitOrFail() {
            try {
                assertTrue(sem.tryAcquire(8, TimeUnit.SECONDS), "FX 探针没被执行");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("等待 FX 探针时被中断", e);
            }
        }
    }

    private record Scene(EngineAddController controller, TextField path, TextField protocol,
                         ListView<Map.Entry<String, String>> options) {
    }

    private static Scene load() {
        try {
            URL url = EngineAddController.class.getResource("/fxml/engineAdd.fxml");
            assertTrue(url != null, "找不到 engineAdd.fxml，本测试的装载方式随资源目录变了");
            FXMLLoader loader = new FXMLLoader(url);
            Node root = loader.load();
            EngineAddController controller = loader.getController();
            return new Scene(controller,
                    (TextField) root.lookup("#pathText"),
                    (TextField) root.lookup("#protocolText"),
                    (ListView<Map.Entry<String, String>>) root.lookup("#optionsListView"));
        } catch (Exception e) {
            // Runnable 传不出 checked 异常；包一层，让失败信息仍然说得出原因。
            throw new AssertionError("装载 engineAdd.fxml 失败", e);
        }
    }

    private static void runOnFx(Runnable work) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                work.run();
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                done.countDown();
            }
        });
        assertTrue(done.await(20, TimeUnit.SECONDS), "FX 任务没跑完");
        if (failure.get() != null) {
            throw new AssertionError("FX 任务抛异常", failure.get());
        }
    }

    /** 超时不抛，交给后面的断言报出实际状态——比"超时即失败"更容易看懂哪里没回来。 */
    private static void await(java.util.function.BooleanSupplier condition)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline && !condition.getAsBoolean()) {
            Thread.sleep(50);
        }
    }
}
