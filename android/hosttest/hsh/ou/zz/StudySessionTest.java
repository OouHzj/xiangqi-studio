package hsh.ou.zz;

import java.util.List;

public final class StudySessionTest {
    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    private static void puzzles() {
        for (int i = 0; i < StudySession.PUZZLES; i++) {
            StudySession study = StudySession.mate(i);
            Board board = study.work.board;
            String start = board.fen();
            check(board.redToMove == (i % 2 == 0), "side");
            check(!board.kingsFacing() && !board.attacked(board.kingSq(!board.redToMove), board.redToMove), "invalid diagram " + i);
            int hint = study.answer();
            check(hint >= 0 && board.fen().equals(start), "no solution or hint changed position " + i);
            int wins = 0, misses = 0;
            for (int move : board.legalMoves()) {
                Board probe = new Board();
                probe.fromFen(start);
                probe.make(move);
                boolean mate = probe.kingSq(probe.redToMove) >= 0 &&
                        probe.attacked(probe.kingSq(probe.redToMove), !probe.redToMove) && probe.legalMoves().isEmpty();
                if (mate) {
                    wins++;
                    check(study.play(move) == StudySession.Result.ADVANCED && study.complete() && study.firstTry == 1, "reject mate");
                } else {
                    misses++;
                    check(study.play(move) == StudySession.Result.RETRY && board.fen().equals(start), "accepted nonmate");
                    check(study.play(hint) == StudySession.Result.ADVANCED && study.firstTry == 0, "retry credit");
                }
                study.restart();
            }
            check(wins > 0 && misses > 0, "degenerate puzzle");
            System.out.println("Puzzle " + (i+1) + ": " + wins + " mating moves, " + misses + " alternatives");
        }
    }

    private static void recallAndAnalysis() {
        GameTree game = new GameTree();
        game.board.redToMove = false;
        game.syncRoot();
        List<Integer> starts = game.board.legalMoves();
        game.play(starts.get(0));
        game.back();
        int selected = starts.get(1);
        game.play(selected);
        int redReply = game.board.legalMoves().get(0);
        game.play(redReply);
        int blackNext = game.board.legalMoves().get(0);
        game.play(blackNext);
        game.back();
        String original = game.export();
        GameTree.Node cursor = game.cur;
        StudySession red = StudySession.recall(game, true);
        check(red.work.plies() == 1 && red.answer() == redReply, "black start or selected branch");
        check(red.play(redReply) == StudySession.Result.ADVANCED && red.complete() && red.work.plies() == 3, "automatic reply");
        StudySession black = StudySession.recall(game, false);
        check(black.play(starts.get(0)) == StudySession.Result.RETRY && black.answer() == selected, "wrong branch");
        check(black.play(selected) == StudySession.Result.ADVANCED && black.answer() == blackNext, "next question");
        black.assisted = true;
        black.play(blackNext);
        check(black.complete() && black.firstTry == 0 && black.attempted == 2, "score");
        black.restart();
        check(black.attempted == 0 && black.answer() == selected && !black.assisted, "restart");
        StudySession analysis = StudySession.analysis(game.board);
        List<Integer> options = analysis.work.board.legalMoves();
        analysis.play(options.get(0));
        analysis.work.back();
        analysis.play(options.get(1));
        GameTree saved = new GameTree();
        saved.importText(analysis.work.export());
        check(saved.root.children.size() == 2 && saved.rootFen().equals(game.board.fen()), "saved branches");
        check(game.cur == cursor && game.export().equals(original), "main game changed");
    }

    public static void main(String[] args) {
        puzzles();
        recallAndAnalysis();
        System.out.println("STUDY_OK");
    }
}
