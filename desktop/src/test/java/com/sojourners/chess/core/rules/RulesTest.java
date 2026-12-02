package com.sojourners.chess.core.rules;

import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.core.model.Square;
import com.sojourners.chess.diff.SnapshotCorpus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * core 自身的不变量。
 *
 * <p>与旧 isJiang/isSha/validateChessBoard 的逐点等价原先由本类的 oracle 断言承担，
 * 旧实现删除后那份职责移交给 {@code GoldenSnapshotTest}（对着删除前导出的
 * golden.tsv 比）。这里只留不依赖旧代码的性质 —— 它们独立有价值：
 * 能抓住"legalMoves 把送将棋放行"那类自洽但错误的实现。
 */
class RulesTest {

    @Test
    void flyingGeneralIsCheckForBothSides() {
        Position p = Position.builder()
                .put(Square.ofRowCol(0, 4), 'k')
                .put(Square.ofRowCol(9, 4), 'K')
                .side(Side.RED).build();
        assertTrue(Rules.inCheck(p));
        assertTrue(Rules.inCheck(p.withSide(Side.BLACK)));
    }

    @Test
    void kingOffTheFacingFileIsNotInCheck() {
        Position p = Position.builder()
                .put(Square.ofRowCol(0, 4), 'k')
                .put(Square.ofRowCol(9, 3), 'K')
                .side(Side.RED).build();
        assertFalse(Rules.inCheck(p));
    }

    @Test
    void pieceBetweenTheKingsBreaksTheFacing() {
        Position p = Position.builder()
                .put(Square.ofRowCol(0, 4), 'k')
                .put(Square.ofRowCol(9, 4), 'K')
                .put(Square.ofRowCol(5, 4), 'P')
                .side(Side.RED).build();
        assertFalse(Rules.inCheck(p));
    }

    @Test
    @org.junit.jupiter.api.Tag("local-fixtures")
    void legalMovesAreSubsetOfPseudoLegalAndNeverWalkIntoCheck() throws IOException {
        int checked = 0;
        for (Position p : SnapshotCorpus.positions()) {
            List<Move> pseudo = MoveGenerator.pseudoLegal(p);
            Side mover = p.sideToMove();
            for (Move m : Rules.legalMoves(p)) {
                assertTrue(pseudo.contains(m), "legal move not pseudo-legal: " + m.iccs());
                // 必须问走子方自己：play 之后 sideToMove 已经换边，用 inCheck(after)
                // 会判成对手是否被将，把所有送将着法放行（本测试的前一版就中招过）。
                assertFalse(Rules.isAttacked(p.play(m), mover),
                        m.iccs() + " walks into check @ " + p);
                checked++;
            }
        }
        assertTrue(checked > 20_000, "快照语料产出的合法走法过少，测试可能空洞: " + checked);
    }

    // 曾在此另加一条 statusIsConsistentWithLegalMovesAndCheck。删掉，两个理由：
    // (1) 我把它写成了 "noMove 就必须是 CHECKMATE"，而困毙（STALEMATE）同样无子可走
    //     —— 实现是对的，断言是错的；
    // (2) 修正后发现它只是把 status() 的定义重述一遍（noMove && inCheck），
    //     同义反复、不携带任何信息。真正的行为校验在 GoldenSnapshotTest，
    //     那里比的是删除前旧实现算出的 isSha 列。
}
