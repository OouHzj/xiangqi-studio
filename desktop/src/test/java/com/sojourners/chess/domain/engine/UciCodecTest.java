package com.sojourners.chess.domain.engine;

import com.sojourners.chess.domain.engine.Engine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 逐字节对照现实现。{@code TranscriptCaptureTest} 从真进程那一侧钉同一批字符串，
 * 两边必须一致。
 */
class UciCodecTest {

    private static final String FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    @Test
    void positionHasNoMovesClauseWhenMovesEmptyOrNull() {
        assertEquals("position fen " + FEN, UciCodec.position(FEN, List.of()));
        assertEquals("position fen " + FEN, UciCodec.position(FEN, null));
    }

    @Test
    void positionAppendsMovesWithLeadingKeyword() {
        assertEquals("position fen " + FEN + " moves b0c2 h7g7",
                UciCodec.position(FEN, List.of("b0c2", "h7g7")));
    }

    @Test
    void searchMovesIsEmptyStringWhenNoTactics() {
        assertEquals("", UciCodec.searchMoves(List.of()));
        assertEquals("", UciCodec.searchMoves(null));
        assertEquals(" searchmoves b0c2 a0a1", UciCodec.searchMoves(List.of("b0c2", "a0a1")));
    }

    @Test
    void goPlacesSearchMovesSuffixAtTheEnd() {
        assertEquals("go depth 12", UciCodec.go(Engine.AnalysisModel.FIXED_STEPS, 12, ""));
        assertEquals("go movetime 5000", UciCodec.go(Engine.AnalysisModel.FIXED_TIME, 5000, ""));
        assertEquals("go nodes 1000", UciCodec.go(Engine.AnalysisModel.FIXED_NODES, 1000, ""));
        assertEquals("go infinite", UciCodec.go(Engine.AnalysisModel.INFINITE, 0, ""));
        assertEquals("go movetime 5000 searchmoves b0c2",
                UciCodec.go(Engine.AnalysisModel.FIXED_TIME, 5000, " searchmoves b0c2"));
    }

    @Test
    void setOptionDiffersBetweenUciAndUcci() {
        assertEquals("setoption name Threads value 8", UciCodec.setOption("uci", "Threads", "8"));
        assertEquals("setoption Threads 8", UciCodec.setOption("ucci", "Threads", "8"));
    }

    @Test
    void handshakeJustEchoesTheProtocolWord() {
        assertEquals("uci", UciCodec.handshake("uci"));
        assertEquals("ucci", UciCodec.handshake("ucci"));
    }

    /** 行分隔符跟着平台走，不许悄悄改成固定 \n。 */
    @Test
    void lineSeparatorIsThePlatformOne() {
        assertEquals(System.getProperty("line.separator"), UciCodec.lineSeparator());
        assertTrue(UciCodec.lineSeparator().contains("\n"), "至少要含换行");
    }
}
