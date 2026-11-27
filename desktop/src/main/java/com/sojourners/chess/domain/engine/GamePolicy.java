package com.sojourners.chess.domain.engine;

import com.sojourners.chess.config.Properties;
import com.sojourners.chess.model.BookData;
import com.sojourners.chess.openbook.OpenBookManager;

import java.security.SecureRandom;
import java.util.List;
import java.util.function.Supplier;

/**
 * 走子策略：开局库优先出招、拟人延时。把原先散在 {@code Engine} 里对
 * {@code Properties.getInstance()} 的 6 处读取与 {@code OpenBookManager} 单例调用收进来，
 * 于是这部分逻辑第一次变得可单测。
 *
 * <p><b>设置是每次现读的</b>（{@link #settings} 是个 Supplier 而不是构造期快照）。
 * {@code Properties} 是可变单例，旧代码在每次调用时现取，所以"对局中途改时限/改开局库
 * 开关立刻生效"是既有行为；改成构造期快照就是一种静默的行为改变。
 *
 * <p><b>没有注入 Clock</b>：本类唯一用到时间的地方是一行 {@code 查询库时间} 的
 * stdout 输出，没有任何东西断言它的数值，注入时钟只是仪式。等阶段 4 换日志时一并处理。
 *
 * <p><b>延时仍然发生在调用方线程上</b>（也就是 reader 线程）。把它挪到调度器上会让
 * 延时期间到达的 info 行跑到被延时的 bestmove 之前，属于可观测的投递顺序变化，
 * 归线程契约那一轮单独做。
 */
public final class GamePolicy {

    /** 开局库查询。默认实现走 OpenBookManager 单例；测试注入假的。 */
    public interface BookProbe {
        List<BookData> probe(char[][] board, boolean redGo, boolean finalPhase);
    }

    /** 延时动作。默认是 Thread.sleep；测试注入记录器。 */
    public interface Sleeper {
        void sleep(long millis);
    }

    public interface RandomSource {
        int nextInt(int origin, int bound);
    }

    /** 一次决策所需的设置快照。 */
    public record Settings(boolean bookSwitch, int offManualSteps,
                           int engineDelayStart, int engineDelayEnd,
                           int bookDelayStart, int bookDelayEnd) {
    }

    private final BookProbe book;
    private final Sleeper sleeper;
    private final RandomSource random;
    private final Supplier<Settings> settings;

    public GamePolicy(BookProbe book, Sleeper sleeper, RandomSource random,
                      Supplier<Settings> settings) {
        this.book = book;
        this.sleeper = sleeper;
        this.random = random;
        this.settings = settings;
    }

    /** 接上真实的全局配置与开局库管理器。 */
    public static GamePolicy fromGlobalSettings() {
        return new GamePolicy(
                (board, redGo, finalPhase) ->
                        OpenBookManager.getInstance().queryBook(board, redGo, finalPhase),
                millis -> {
                    try {
                        Thread.sleep(millis);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                },
                new SecureRandom()::nextInt,
                () -> {
                    Properties p = Properties.getInstance();
                    return new Settings(p.getBookSwitch(), p.getOffManualSteps(),
                            p.getEngineDelayStart(), p.getEngineDelayEnd(),
                            p.getBookDelayStart(), p.getBookDelayEnd());
                });
    }

    public boolean bookEnabled() {
        return settings.get().bookSwitch();
    }

    /**
     * 查开局库。finalPhase 的算法保持旧式：{@code moves.size() / 2 >= offManualSteps}
     * —— 一手棋算两个半步，所以是除以 2。
     */
    public List<BookData> queryBook(char[][] board, boolean redGo, int halfMoveCount) {
        Settings s = settings.get();
        long start = System.currentTimeMillis();
        List<BookData> results = book.probe(board, redGo, halfMoveCount / 2 >= s.offManualSteps());
        System.out.println("查询库时间" + (System.currentTimeMillis() - start));
        return results;
    }

    /** 引擎给出 bestmove 之前的拟人延时。在调用方线程上睡，见类注释。 */
    public void delayBeforeEngineMove() {
        Settings s = settings.get();
        delay(s.engineDelayStart(), s.engineDelayEnd());
    }

    /** 采用开局库着法之前的拟人延时。 */
    public void delayBeforeBookMove() {
        Settings s = settings.get();
        delay(s.bookDelayStart(), s.bookDelayEnd());
    }

    /**
     * 守卫是 {@code end > 0 && end >= start}，与旧 Engine:204、Engine:241 一致。
     *
     * <p>BC-10 已修（原为待签字缺陷）：{@code end == start} 能通过这个守卫，而
     * {@code Random.nextInt(origin, bound)} 要求 {@code origin < bound}，于是旧实现直接抛
     * {@code IllegalArgumentException} —— 用户在时间设置里把起止填成同一个值就会撞上。
     * 填相同两个数的意思是"固定延时"，所以这里不再抽签，直接睡那个值。
     * 守卫本身一个字没改，其余分支行为不变。
     */
    private void delay(int start, int end) {
        if (end > 0 && end >= start) {
            sleeper.sleep(start == end ? start : random.nextInt(start, end));
        }
    }
}
