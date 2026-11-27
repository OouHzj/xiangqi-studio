package com.sojourners.chess.domain.engine;

import com.sojourners.chess.model.ThinkData;

/** 引擎一行输出的解析结果。语义逐条对应现实现的 thinkDetail / bestMove。 */
public sealed interface EngineEvent {

    /**
     * 一条 info 明细。
     *
     * @param clearStopFlag 承载现实现的停止标志协商：{@code depth<5}，或
     *                      {@code time<70} 时，旧代码会把 stopFlag 复位
     *                      （Engine.thinkDetail:274-279）。魔法常数原样保留。
     * @param reportedTime  本行报出的 time 毫秒数；没有该字段时为 -1。
     *                      旧代码用它做"时间是否往前走"的判断（Engine:277）。
     */
    record Info(ThinkData data, boolean clearStopFlag, long reportedTime) implements EngineEvent {
    }

    /**
     * 引擎给出最佳着法。
     *
     * @param swallow 现实现语义：若此前发过 stop，则这拍回来的 bestmove 要被丢弃
     *                而不是走给棋盘（Engine.bestMove:201-204）。
     *                谁来判断"此前发过 stop"由 EngineSession 持有，解析器只如实置 false。
     */
    record BestMove(String first, String ponder, boolean swallow) implements EngineEvent {
    }
}
