package com.sojourners.chess.controller;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link FxPublisher} 的两条契约：入队不当场执行；以及"要上 FX 线程就得走它"。
 *
 * <p>第二条用源码扫描来保证，而不是靠 code review。本工程不拆 Maven 模块（spec §2
 * 非目标），编译器管不到这条边界，所以每次 verify 时扫一遍源码。
 */
class FxPublisherTest {

    /** 唯一允许直接碰 {@code Platform.runLater} 的文件。 */
    private static final String GATEKEEPER = "FxPublisher.java";

    @Test
    void workIsQueuedNotRunInline() {
        List<Runnable> queue = new ArrayList<>();
        FxPublisher pub = new FxPublisher(queue::add);
        AtomicReference<String> ranOn = new AtomicReference<>();
        pub.publish(() -> ranOn.set(Thread.currentThread().getName()));

        assertEquals(1, queue.size(), "应当只入队，不当场执行");
        assertNull(ranOn.get(), "入队阶段不该已经跑过");
        queue.get(0).run();
        assertNotNull(ranOn.get(), "出队后必须真的跑起来");
    }

    /** 从别的线程调也不抛——Engine 的回调正是在虚拟线程上发出的。 */
    @Test
    void publishingFromABackgroundThreadStillQueues() throws Exception {
        List<Runnable> queue = new ArrayList<>();
        FxPublisher pub = new FxPublisher(queue::add);
        Thread.ofVirtual().start(() -> pub.publish(() -> {
        })).join();
        assertEquals(1, queue.size());
    }

    @Test
    void runLaterIsConfinedToThePublisher() throws IOException {
        Path root = Path.of("src", "main", "java");
        assertTrue(Files.isDirectory(root), "找不到 " + root.toAbsolutePath()
                + " —— surefire 的工作目录变了，守卫会静默退化成空扫描");

        List<String> offenders = new ArrayList<>();
        int scanned;
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> sources = files.filter(p -> p.getFileName().toString().endsWith(".java")).toList();
            scanned = sources.size();
            for (Path f : sources) {
                offenders.addAll(flagRunLaterOutside(
                        f.getFileName().toString(), Files.readAllLines(f, StandardCharsets.UTF_8)));
            }
        }
        assertTrue(scanned > 30, "只扫了 " + scanned + " 个源文件，守卫没在扫东西");
        assertTrue(offenders.isEmpty(),
                "Platform.runLater 只能出现在 " + GATEKEEPER + " 里:\n  "
                        + String.join("\n  ", offenders));
    }

    /** 一个从没红过的守卫等于没有守卫：先确认它拦得住一个已知违例。 */
    @Test
    void guardActuallyRejectsADirectRunLater() {
        List<String> hits = flagRunLaterOutside("SomeView.java", List.of(
                "    void m() {",
                "        Platform.runLater(() -> redraw());",
                "    }"));
        assertEquals(1, hits.size(), "守卫扫不出违例，等于没有守卫");
        assertTrue(hits.get(0).contains("SomeView.java"), hits.get(0));
        assertTrue(flagRunLaterOutside(GATEKEEPER, List.of("  Platform.runLater(x);")).isEmpty(),
                "守门人自己应当被豁免");
    }

    /** 纯函数：给定文件名与它的行，报出所有不该出现的 {@code Platform.runLater}。 */
    private static List<String> flagRunLaterOutside(String fileName, List<String> lines) {
        List<String> out = new ArrayList<>();
        if (GATEKEEPER.equals(fileName)) {
            return out;
        }
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).contains("Platform.runLater")) {
                out.add(fileName + ":" + (i + 1) + " " + lines.get(i).trim());
            }
        }
        return out;
    }
}
