package com.sojourners.chess.enginee;

import com.sojourners.chess.domain.engine.Engine;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 阶段 2 的基线：录下【现实现】往引擎 stdin 写的每一行。
 *
 * <p>后续把协议层拆成 UciCodec/EngineProcess 时，这组断言必须一字不改地继续通过；
 * 那才是"用户看不见任何变化"的证据。改 Engine 之前先跑本测试确立基线。
 */
class TranscriptCaptureTest {

    private static final String FEN =
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w";

    @Test
    void handshakeIsFirstCommand() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            List<String> got = cap.awaitCommands(5000);
            assertTrue(!got.isEmpty(), "未收到 UCI 握手");
            assertEquals("uci", got.get(0), "实际转录: " + got);
        }
    }

    @Test
    void fixedTimeSearchEmitsPositionThenGo() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            cap.engine().setAnalysisModel(Engine.AnalysisModel.FIXED_TIME, 1234);
            cap.engine().analysis(FEN, List.of(), null);
            assertTrue(cap.awaitBestMove(5000), "没等到 bestmove");

            List<String> got = cap.commandsReceived();
            assertTrue(got.contains("position fen " + FEN), got.toString());
            assertTrue(got.contains("go movetime 1234"), got.toString());
            assertTrue(got.indexOf("position fen " + FEN) < got.indexOf("go movetime 1234"),
                    "go 必须在 position 之后: " + got);
        }
    }

    @Test
    void searchMovesIsGluedOntoTheGoLineNotSentSeparately() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            cap.engine().setAnalysisModel(Engine.AnalysisModel.FIXED_STEPS, 18);
            cap.engine().analysis(FEN, List.of("b0c2", "h7g7"), List.of("a0a1", "i9i0"));
            assertTrue(cap.awaitBestMove(5000));

            List<String> got = cap.commandsReceived();
            assertTrue(got.contains("position fen " + FEN + " moves b0c2 h7g7"), got.toString());
            assertTrue(got.contains("go depth 18 searchmoves a0a1 i9i0"), got.toString());
            assertTrue(got.stream().noneMatch(s -> s.startsWith("searchmoves")),
                    "searchmoves 不该单独成行: " + got);
        }
    }

    @Test
    void emptyTacticListOmitsTheSearchMovesClause() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            cap.engine().setAnalysisModel(Engine.AnalysisModel.INFINITE, 0);
            cap.engine().analysis(FEN, List.of("c3c4"), List.of());
            assertTrue(cap.awaitBestMove(5000));

            List<String> got = cap.commandsReceived();
            assertTrue(got.contains("go infinite"), got.toString());
            assertTrue(got.contains("position fen " + FEN + " moves c3c4"), got.toString());
        }
    }

    @Test
    void analysisCallsStopBeforeStartingANewSearch() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            cap.engine().setAnalysisModel(Engine.AnalysisModel.FIXED_NODES, 999);
            cap.engine().analysis(FEN, List.of(), null);
            assertTrue(cap.awaitBestMove(5000));

            List<String> got = cap.commandsReceived();
            assertTrue(got.contains("stop"), "现实现每次开新搜索前都先发 stop: " + got);
            assertTrue(got.indexOf("stop") < got.indexOf("go nodes 999"), got.toString());
        }
    }

    @Test
    void callbacksCarryTheCannedReply() throws Exception {
        try (TranscriptCapture cap = TranscriptCapture.start()) {
            cap.engine().setAnalysisModel(Engine.AnalysisModel.FIXED_TIME, 500);
            cap.engine().analysis(FEN, List.of(), null);
            assertTrue(cap.awaitBestMove(5000));

            assertEquals(List.of("b0c2|h7g7"), cap.bestMoves(), "ponder 字段应作为 second 传出");
            assertTrue(cap.details().size() >= 1, "没收到 info 明细");
            assertEquals(12, cap.details().get(0).getDepth());
            assertEquals(List.of("b0c2", "h7g7"), cap.details().get(0).getDetail());
        }
    }
}
