package com.sojourners.chess.domain.engine;

import com.sojourners.chess.model.BookData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 这些决策原先埋在 Engine 里读全局单例，没法单测。
 * 断言的是"与旧实现逐条一致"，不是"我认为应该怎样"。
 */
class GamePolicyTest {

    private static final char[][] ANY = new char[10][9];

    private static final class Recorder implements GamePolicy.BookProbe, GamePolicy.Sleeper {
        final List<Long> slept = new ArrayList<>();
        final List<Boolean> finalPhases = new ArrayList<>();
        int probeCalls;

        @Override
        public List<BookData> probe(char[][] board, boolean redGo, boolean finalPhase) {
            probeCalls++;
            finalPhases.add(finalPhase);
            return List.of();
        }

        @Override
        public void sleep(long millis) {
            slept.add(millis);
        }
    }

    private static GamePolicy policy(Recorder rec, AtomicInteger draws,
                                     java.util.function.Supplier<GamePolicy.Settings> s) {
        return new GamePolicy(rec, rec,
                (origin, bound) -> {
                    draws.incrementAndGet();
                    return origin;
                },
                s);
    }

    @Test
    void bookEnabledIsReadLiveNotSnapshotted() {
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger draws = new AtomicInteger();
        Recorder rec = new Recorder();
        GamePolicy p = policy(rec, draws, () -> {
            boolean on = calls.getAndIncrement() % 2 == 0;
            return new GamePolicy.Settings(on, 0, 0, 0, 0, 0);
        });
        assertTrue(p.bookEnabled(), "第一次应读到 true");
        assertFalse(p.bookEnabled(), "第二次应读到 false —— 设置必须每次现读");
    }

    @Test
    void finalPhaseIsHalfMoveCountOverTwoAgainstOffManualSteps() {
        Recorder rec = new Recorder();
        AtomicInteger draws = new AtomicInteger();
        GamePolicy p = policy(rec, draws,
                () -> new GamePolicy.Settings(true, 10, 0, 0, 0, 0));

        p.queryBook(ANY, true, 19);
        p.queryBook(ANY, true, 20);
        p.queryBook(ANY, true, 21);

        assertEquals(List.of(false, true, true), rec.finalPhases,
                "19/2=9 未到 10；20/2=10 到达；21/2=10 到达");
        assertEquals(3, rec.probeCalls);
    }

    @Test
    void delayIsSkippedWhenEndIsZeroOrNegative() {
        Recorder rec = new Recorder();
        AtomicInteger draws = new AtomicInteger();
        GamePolicy zero = policy(rec, draws,
                () -> new GamePolicy.Settings(true, 0, 0, 0, 0, 0));
        zero.delayBeforeEngineMove();
        zero.delayBeforeBookMove();
        assertTrue(rec.slept.isEmpty(), "end=0 不该睡");
        assertEquals(0, draws.get(), "end=0 连随机数都不该取");

        GamePolicy negative = policy(rec, draws,
                () -> new GamePolicy.Settings(true, 0, 0, -5, 0, -5));
        negative.delayBeforeEngineMove();
        negative.delayBeforeBookMove();
        assertTrue(rec.slept.isEmpty());
        assertEquals(0, draws.get());
    }

    @Test
    void delaySleepsWhenEndIsStrictlyGreaterThanStart() {
        Recorder rec = new Recorder();
        AtomicInteger draws = new AtomicInteger();
        GamePolicy p = policy(rec, draws,
                () -> new GamePolicy.Settings(true, 0, 100, 200, 50, 60));

        p.delayBeforeEngineMove();
        p.delayBeforeBookMove();

        assertEquals(List.of(100L, 50L), rec.slept, "两组延时各用自己的设置，且都要真的睡");
        assertEquals(2, draws.get());
    }

    /**
     * BC-10（已修）：起止填成同一个数时，旧实现会抛 IllegalArgumentException —— 守卫
     * {@code end >= start} 放它过去，而 {@code Random.nextInt} 要求严格小于。
     *
     * <p>随机源这里刻意用一个"origin >= bound 就抛"的实现，跟 SecureRandom 一样：
     * 若哪天有人把那个三元表达式改回无条件抽签，这里会重现崩溃而不是静默通过。
     */
    @Test
    void equalStartAndEndBecomesAFixedDelay() {
        Recorder rec = new Recorder();
        AtomicInteger draws = new AtomicInteger();
        GamePolicy p = new GamePolicy(rec, rec, (origin, bound) -> {
            draws.incrementAndGet();
            if (origin >= bound) {
                throw new IllegalArgumentException("bound must be greater than origin");
            }
            return origin;
        }, () -> new GamePolicy.Settings(true, 0, 150, 150, 150, 150));

        p.delayBeforeEngineMove();
        p.delayBeforeBookMove();

        assertEquals(List.of(150L, 150L), rec.slept,
                "起止相同应当就是固定延时 150ms");
        assertEquals(0, draws.get(), "固定延时不该再去抽签");
    }

    @Test
    void globalPolicyReadsRealPropertiesWithoutBlowingUp() {
        // 只验证默认工厂能接上真实单例并返回一个布尔；不断言具体值，
        // 那会依赖 ~/.m2 之外是否存在 properties 文件。
        GamePolicy p = GamePolicy.fromGlobalSettings();
        AtomicReference<Boolean> seen = new AtomicReference<>();
        seen.set(p.bookEnabled());
        assertTrue(seen.get() == Boolean.TRUE || seen.get() == Boolean.FALSE);
    }
}
