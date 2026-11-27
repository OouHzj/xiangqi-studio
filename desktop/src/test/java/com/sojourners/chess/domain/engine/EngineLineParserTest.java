package com.sojourners.chess.domain.engine;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 解析结果必须与现实现 thinkDetail:216-287 / bestMove:200-215 一致，
 * 包括那些看起来像 bug、但属于可观测行为的部分：明细为空就不回调、
 * depth&lt;5 或 time&lt;70 要复位停止标志。
 */
class EngineLineParserTest {

    @Test
    void parsesFullInfoLine() {
        List<EngineEvent> events = EngineLineParser.parse(
                "info depth 12 seldepth 18 score cp 34 nodes 12345 nps 67890 time 300 "
                        + "multipv 1 pv b0c2 h7g7");
        assertEquals(1, events.size());
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class, events.get(0));
        assertEquals(12, info.data().getDepth());
        assertEquals(34, info.data().getScore());
        assertEquals(67890L, info.data().getNps());
        assertEquals(300L, info.data().getTime());
        assertEquals(1, info.data().getPv());
        assertEquals(List.of("b0c2", "h7g7"), info.data().getDetail());
        assertEquals(300L, info.reportedTime());
        assertFalse(info.clearStopFlag(), "depth 12 / time 300 都不该复位停止标志");
    }

    @Test
    void mateScoreIsParsedAsMateNotCp() {
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class,
                EngineLineParser.parse("info depth 20 score mate 3 time 100 pv b0c2").get(0));
        assertEquals(3, info.data().getMate());
        assertNull(info.data().getScore(), "score mate 3 不应同时填 cp");
    }

    /** 旧实现只在 detail 非空时才回调；空 info 行必须继续被丢掉，否则 UI 会被刷屏。 */
    @Test
    void emptyPvProducesNoEvent() {
        assertEquals(List.of(), EngineLineParser.parse("info depth 5 score cp 10 time 20"));
    }

    @Test
    void shallowDepthResetsStopFlag() {
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class,
                EngineLineParser.parse("info depth 4 score cp 10 time 500 pv b0c2").get(0));
        assertTrue(info.clearStopFlag(), "depth<5 要清停止标志，这是现行为的既有协商");
    }

    @Test
    void shortTimeResetsStopFlag() {
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class,
                EngineLineParser.parse("info depth 9 score cp 10 time 69 pv b0c2").get(0));
        assertTrue(info.clearStopFlag(), "time<70 也要清停止标志");
    }

    @Test
    void deepDepthKeepsStopFlag() {
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class,
                EngineLineParser.parse("info depth 9 score cp 10 time 500 pv b0c2").get(0));
        assertFalse(info.clearStopFlag());
    }

    @Test
    void bestMoveCarriesPonderOnlyWhenPresent() {
        EngineEvent.BestMove withPonder = assertInstanceOf(EngineEvent.BestMove.class,
                EngineLineParser.parse("bestmove e7e6 ponder h7g7").get(0));
        assertEquals("e7e6", withPonder.first());
        assertEquals("h7g7", withPonder.ponder());

        EngineEvent.BestMove noPonder = assertInstanceOf(EngineEvent.BestMove.class,
                EngineLineParser.parse("bestmove e7e6").get(0));
        assertEquals("e7e6", noPonder.first());
        assertNull(noPonder.ponder());
    }

    @Test
    void bestMoveWithIllegalShapeIsDropped() {
        // 与旧 validateMove:188-199 一致：长度非 4、字母越界 a-i、数字越界 0-9 都丢
        assertEquals(List.of(), EngineLineParser.parse("bestmove j0k1"));
        assertEquals(List.of(), EngineLineParser.parse("bestmove b0c10"));
        assertEquals(List.of(), EngineLineParser.parse("bestmove abc"));
        assertEquals(List.of(), EngineLineParser.parse("bestmove"));
    }

    @Test
    void unrelatedLinesProduceNothing() {
        assertEquals(List.of(), EngineLineParser.parse("id name fake"));
        assertEquals(List.of(), EngineLineParser.parse("uciok"));
        assertEquals(List.of(), EngineLineParser.parse("readyok"));
        assertEquals(List.of(), EngineLineParser.parse(""));
    }

    /**
     * 旧实现 thinkDetail:255 在 token 恰好是行尾 "score" 时读 str[i+1] 会数组越界。
     * 新解析器必须安全忽略这半行。
     */
    @Test
    void trailingKeywordsDoNotThrow() {
        for (String line : List.of("info depth 8 score", "info score",
                "info depth 3 time", "info depth 2 score mate", "info depth 2 nps",
                "bestmove b0c2 ponder")) {
            try {
                EngineLineParser.parse(line);
            } catch (RuntimeException e) {
                throw new AssertionError("解析不该抛异常: [" + line + "]", e);
            }
        }
    }

    /**
     * flag 状态机会跳过非数字 token 直到遇到第一个数字 —— 这是旧实现的行为，
     * 看着不严谨，但 {@code score cp 34} 这类正常格式正依赖它，所以照搬不"修"。
     */
    @Test
    void nonNumericTokensAreSkippedUntilTheFirstNumber() {
        EngineEvent.Info info = assertInstanceOf(EngineEvent.Info.class,
                EngineLineParser.parse("info depth 9 score abc cp 5 pv b0c2").get(0));
        assertEquals(5, info.data().getScore());
        assertEquals(9, info.data().getDepth());
        // 注意：flag 停在 5 之后若再没遇到数字，后面的 "pv" 也不会被识别成 pv 关键字
        // （flag != 0 分支优先），于是明细为空、整行不产出事件 —— 由
        // emptyPvProducesNoEvent 覆盖，不在这里重复。
    }
}
