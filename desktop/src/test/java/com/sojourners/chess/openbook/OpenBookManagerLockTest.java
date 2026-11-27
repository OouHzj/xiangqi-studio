package com.sojourners.chess.openbook;

import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.openbook.MoveRule;
import com.sojourners.chess.model.BookData;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证开局库查询的锁粒度：不同书之间并行，同一本书内部串行。
 *
 * <p>原来是整把管理器大锁，云端一次超时（{@code CloudBookTimeout} 默认 2000ms）会把所有
 * 本地查询一起堵住。收窄成按库锁之后，必须同时保住两件事——
 * ① 不同书可并行（收益），② 同一本书不可并发（SQLite 连接不是线程安全的，
 * 这条是收窄之后唯一还保护它的东西，松了就从"慢"变成"错")。
 */
class OpenBookManagerLockTest {

    /** 每次查询都睡一会儿，并记录同时在里面的线程数。 */
    private static final class SlowBook implements OpenBook {
        private final long sleepMillis;
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicInteger maxActive = new AtomicInteger();
        private final boolean failIfConcurrent;

        SlowBook(long sleepMillis, boolean failIfConcurrent) {
            this.sleepMillis = sleepMillis;
            this.failIfConcurrent = failIfConcurrent;
        }

        @Override
        public List<BookData> get(char[][] board, boolean redGo) {
            int now = active.incrementAndGet();
            maxActive.accumulateAndGet(now, Math::max);
            if (failIfConcurrent && now > 1) {
                throw new IllegalStateException("同一本书被并发查询了");
            }
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                active.decrementAndGet();
            }
            BookData bd = new BookData();
            bd.setMove("b0c2");
            bd.setScore(1);
            // 必须是可变的：接口默认的 query 会就地 sort 返回值（Bh/Pf 给的正是 ArrayList），
            // 这里图省事写 List.of() 会抛 UnsupportedOperationException，第一次查询就断在书 A 之后。
            List<BookData> out = new java.util.ArrayList<>();
            out.add(bd);
            return out;
        }

        @Override
        public List<BookData> get(String fenCode, boolean onlyFinalPhase) {
            return null;
        }

        @Override
        public void close() {
        }
    }

    private static boolean savedCloud;
    private static boolean savedLocalFirst;
    private static MoveRule savedRule;

    @BeforeAll
    static void pinFlags() {
        Properties prop = Properties.getInstance();
        savedCloud = prop.getUseCloudBook();
        savedLocalFirst = prop.getLocalBookFirst();
        savedRule = prop.getMoveRule();
        prop.setUseCloudBook(false);
        prop.setLocalBookFirst(true);
        prop.setMoveRule(MoveRule.BEST_SCORE);
    }

    /** Properties 是全 JVM 单例，不还原就会污染后面的测试。 */
    @AfterAll
    static void restoreFlags() {
        Properties prop = Properties.getInstance();
        prop.setUseCloudBook(savedCloud);
        prop.setLocalBookFirst(savedLocalFirst);
        prop.setMoveRule(savedRule);
        OpenBookManager.getInstance().replaceBooksForTest(List.of());
    }

    @Test
    void differentBooksDoNotBlockEachOther() throws Exception {
        SlowBook a = new SlowBook(300, true);
        SlowBook b = new SlowBook(300, true);
        OpenBookManager.getInstance().replaceBooksForTest(List.of(a, b));

        long took = runTwoQueries();

        // 全局大锁下是 4×300=1200ms；按库锁下两个线程各查两本书，交错后约 600ms。
        assertTrue(took < 1100, "两本书仍被一把锁串在一起：耗时 " + took + "ms");
        assertEquals(1, a.maxActive.get(), "书 A 被并发查询");
        assertEquals(1, b.maxActive.get(), "书 B 被并发查询");
    }

    @Test
    void theSameBookIsStillSerialized() throws Exception {
        SlowBook only = new SlowBook(300, true);
        OpenBookManager.getInstance().replaceBooksForTest(List.of(only));

        long took = runTwoQueries();

        assertTrue(took >= 550,
                "同一本书被并发了（总耗时 " + took + "ms，两次 300ms 没串行）——SQLite 连接不是线程安全的");
        assertEquals(1, only.maxActive.get());
    }

    /** 两个线程各跑一次 queryBook，返回墙钟耗时。 */
    private static long runTwoQueries() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        char[][] cells = new char[10][9];
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Runnable task = () -> {
                try {
                    go.await();
                    OpenBookManager.getInstance().queryBook(cells, true, false);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };
            pool.submit(task);
            pool.submit(task);
            long start = System.nanoTime();
            go.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS), "查询没在 10s 内返回");
            return (System.nanoTime() - start) / 1_000_000;
        }
    }
}
