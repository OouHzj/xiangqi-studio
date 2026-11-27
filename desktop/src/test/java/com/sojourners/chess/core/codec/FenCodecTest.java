package com.sojourners.chess.core.codec;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.core.legacy.LegacyBoard;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;
import com.sojourners.chess.util.XiangqiUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FenCodecTest {

    /**
     * 语料含标准开局（两侧）、残局、中局、一条 K 在 k 之前因而整盘转置的样本，
     * 以及两条专门触发 isReverse 退化分支的缺子样本。
     *
     * 缺子样本只进 isReverse 对照：旧 fenToBoard 在那种情形下会 printStackTrace 后
     * 返回半填充数组（:732-734），畸形输入不属于要锁的可观测行为。
     */
    private static final List<String> CORPUS = List.of(
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w",
            "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR b",
            "4k4/9/9/9/9/9/9/9/9/4K4 w",
            "3k5/9/9/9/9/9/9/9/9/5K3 b",
            "rnb1k-b1r/4ba3/2n1c4/p1pcp1p1p/P3P4/1N3PN2/B1P1C1P1P/1C2A4/9/RNBAKAB1R w",
            "RNBAKABNR/9/1C5C1/P1P1P1P1P/9/9/p1p1p1p1p/1c5c1/9/rnbakabnr w",
            "rnbakabnr/9/1c5c1/9/9/9/P1P1P1P1P/1C5C1/9/4KABNR w",
            "4kab1r/9/9/p1p1p1p1p/9/9/9/1C5C1/9/RNBAKABNR b");

    private static final List<String> BOARD_CORPUS = CORPUS.subList(0, 6);

    @Test
    void parseAgreesWithLegacyFenToBoard() {
        for (String fen : BOARD_CORPUS) {
            char[][] legacy = XiangqiUtils.fenToBoard(fen);
            char[][] core = LegacyBoard.toCells(FenCodec.parse(fen));
            assertArrayEquals(legacy, core, "board mismatch for " + fen);
        }
    }

    @Test
    void writeAgreesWithLegacyFenCode() {
        for (String fen : BOARD_CORPUS) {
            boolean redGo = fen.trim().endsWith(" w");
            char[][] legacy = XiangqiUtils.fenToBoard(fen);
            assertEquals(ChessBoard.fenCode(legacy, redGo),
                    FenCodec.write(FenCodec.parse(fen)), "fen write mismatch for " + fen);
        }
    }

    @Test
    void writeRowsOnlyOmitsSideSuffix() {
        Position p = FenCodec.parse(FenCodec.INITIAL_FEN);
        String rows = FenCodec.writeRowsOnly(p);
        assertFalse(rows.contains(" "));
        assertEquals(FenCodec.write(p).split(" ")[0], rows);
    }

    /**
     * 注意 write 输出的是旧实现的完整形 "… w - - 0 1"，而 INITIAL_FEN 用的是短式 "… w"，
     * 所以这里断言的不是字面往返恒等，而是【经 parse 之后的幂等】—— 那才是编解码器
     * 真正必须成立的性质。
     */
    @Test
    void writeRowsOnlyMatchesInitialFenBody() {
        assertEquals(FenCodec.INITIAL_FEN.split(" ")[0],
                FenCodec.writeRowsOnly(FenCodec.parse(FenCodec.INITIAL_FEN)));
    }

    @Test
    void parseWriteIsIdempotentOverCorpus() {
        for (String fen : BOARD_CORPUS) {
            Position once = FenCodec.parse(fen);
            Position twice = FenCodec.parse(FenCodec.write(once));
            assertEquals(once, twice, "not idempotent for " + fen);
            assertEquals(FenCodec.write(once), FenCodec.write(twice), fen);
        }
    }

    @Test
    void initialPositionHasTheExpectedShape() {
        Position p = FenCodec.parse(FenCodec.INITIAL_FEN);
        assertEquals(Side.RED, p.sideToMove());
        assertEquals('r', p.at(Square.ofRowCol(0, 0)));
        assertEquals('R', p.at(Square.ofRowCol(9, 0)));
        assertEquals('C', p.at(Square.ofRowCol(7, 1)));
        assertEquals('P', p.at(Square.ofRowCol(6, 0)));
        assertEquals('K', p.at(Square.ofRowCol(9, 4)));
        assertEquals('k', p.at(Square.ofRowCol(0, 4)));
    }

    @Test
    void isReverseMatchesLegacyOverWholeCorpus() {
        for (String fen : CORPUS) {
            assertEquals(XiangqiUtils.isReverse(fen), FenCodec.isReverse(fen), fen);
        }
    }

    /** 无空格分隔的 FEN：旧实现同样按整串处理，两边都要一致。 */
    @Test
    void isReverseAndParseHandleRowsOnlyFen() {
        String rowsOnly = "4k4/9/9/9/9/9/9/9/9/4K4";
        assertEquals(XiangqiUtils.isReverse(rowsOnly), FenCodec.isReverse(rowsOnly));
        assertEquals(Side.RED, FenCodec.parse(rowsOnly).sideToMove());
    }

    /** 以黑象 'b' 结尾的无空格 FEN 不能被误判成"黑方走子"。 */
    @Test
    void rowsOnlyFenEndingInBlackBishopIsNotMistakenForBlackToMove() {
        String rowsOnly = "9/9/9/9/9/9/9/9/9/8b";
        assertEquals(Side.RED, FenCodec.parse(rowsOnly).sideToMove());
    }

    @Test
    void parseRejectsWrongRowCount() {
        assertThrows(IllegalArgumentException.class, () -> FenCodec.parse("9/9/9 w"));
    }

    @Test
    void parseRejectsOverfullRow() {
        assertThrows(IllegalArgumentException.class,
                () -> FenCodec.parse("rnbaakabnr/9/9/9/9/9/9/9/9/4K4 w"));
    }
}
