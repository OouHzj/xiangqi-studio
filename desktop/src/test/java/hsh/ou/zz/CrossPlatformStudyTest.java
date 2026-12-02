package hsh.ou.zz;

import com.sojourners.chess.manual.ChessManual;
import com.sojourners.chess.model.ManualRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CrossPlatformStudyTest {
    @TempDir Path dir;

    @Test void androidToDesktopAndBackWithVariationsAndBackup() throws Exception {
        GameTree phone = new GameTree();
        phone.board.redToMove = false;
        phone.syncRoot();
        List<Integer> options = phone.board.legalMoves();
        assertTrue(phone.play(options.get(0)));
        phone.cur.comment = "主变";
        phone.cur.flag = GameTree.FLAG_BOOK;
        phone.cur.score = -38;
        phone.back();
        assertTrue(phone.play(options.get(1)));
        assertTrue(phone.play(phone.board.legalMoves().get(0)));
        File input = GameArchive.save(dir.toFile(), "黑先.hsh", phone.export());
        HshManual adapter = new HshManual();
        ChessManual desktop = adapter.openChessManual(input);
        assertEquals(phone.rootFen(), desktop.getFenCode());
        List<ManualRecord> alternatives = desktop.getHead().getList();
        assertEquals(2, alternatives.size());
        assertEquals(1, alternatives.get(1).getList().size());
        assertEquals(2, alternatives.get(1).getList().get(0).getId());
        File edited = dir.resolve("校订.hsh").toFile();
        adapter.saveChessManual(desktop, edited);
        assertEquals(phone.export(), Files.readString(edited.toPath()));
        alternatives.get(1).setRemark("另一路");
        adapter.saveChessManual(desktop, edited);
        File archive = GameArchive.backup(dir.toFile(), "手机.zip", List.of(edited));
        assertEquals(1, GameArchive.restore(dir.toFile(), archive));
        GameTree recovered = new GameTree();
        assertEquals(3, recovered.importText(Files.readString(dir.resolve("校订-2.hsh"))));
        assertEquals("另一路", recovered.root.children.get(1).comment);
        assertEquals(-38, recovered.root.children.get(0).score);
        alternatives.get(1).setMove("a0a0");
        String previous = Files.readString(edited.toPath());
        assertThrows(IllegalArgumentException.class, () -> adapter.saveChessManual(desktop, edited));
        assertEquals(previous, Files.readString(edited.toPath()));
    }

    @Test void allPuzzlesAndSelectedBlackLineUsePhoneRules() {
        for (int i = 0; i < StudySession.PUZZLES; i++) {
            StudySession puzzle = StudySession.mate(i);
            assertEquals(i % 2 == 0, puzzle.work.board.redToMove);
            assertEquals(StudySession.Result.ADVANCED, puzzle.play(puzzle.answer()));
            assertTrue(puzzle.complete());
            assertEquals(1, puzzle.firstTry);
        }
        GameTree tree = new GameTree();
        tree.play(tree.board.legalMoves().get(0));
        tree.play(tree.board.legalMoves().get(0));
        tree.back();
        int alternate = tree.board.legalMoves().get(1);
        tree.play(alternate);
        StudySession black = StudySession.recall(tree, false);
        assertEquals(alternate, black.answer());
        black.assisted = true;
        black.play(alternate);
        assertTrue(black.complete());
        assertEquals(0, black.firstTry);
        assertEquals(2, tree.plies());
    }

    @Test void reviewUsesMoverAndIgnoresUnscoredGaps() {
        List<ManualRecord> line = List.of(new ManualRecord(0, "开始", 0),
                new ManualRecord(1, "第一手", 50), new ManualRecord(2, "第二手", 170),
                new ManualRecord(3, "第三手", -60), new ManualRecord(4, "未评分", (Integer)null),
                new ManualRecord(5, "第五手", 500));
        var losses = com.sojourners.chess.manual.ReviewLoss.from(line, true);
        assertEquals(List.of(3, 2), losses.stream().map(com.sojourners.chess.manual.ReviewLoss::ply).toList());
        assertEquals(230, losses.get(0).loss());
        assertTrue(com.sojourners.chess.manual.ReviewLoss.from(line, false).isEmpty());
    }

    @Test void progressSurvivesReopenAndReadOnlyStorageStillAllowsPractice() throws Exception {
        StudyProgress store = new StudyProgress(dir);
        assertTrue(store.put(2, "已独立解出"));
        assertEquals("已独立解出", new StudyProgress(dir).get(2));
        Path file = Files.createFile(dir.resolve("regular-file"));
        StudyProgress blocked = new StudyProgress(file);
        assertFalse(blocked.put(1, "待复习"));
        assertEquals("待复习", blocked.get(1));
    }
}
