package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/** Independent working tree for calculation, repertoire recall and mate practice. */
final class StudySession {
    enum Mode { ANALYSIS, RECALL, MATE }
    enum Result { ILLEGAL, RETRY, ADVANCED }

    private static final String[] POSITIONS = {
        "4k4/R8/9/1R7/9/9/9/9/9/3K5",
        "4k4/9/2N3R2/9/9/9/9/9/9/3K5",
        "3aka3/R3N4/9/C8/9/9/9/9/9/3K5"
    };
    static final int PUZZLES = POSITIONS.length * 2;
    final GameTree work = new GameTree();
    final Mode mode;
    final int puzzle;
    private final String start;
    private final List<Integer> line;
    private final boolean trainRed;
    int attempted, firstTry;
    boolean assisted;

    private StudySession(Mode mode, String fen, List<Integer> line, boolean trainRed, int puzzle) {
        this.mode = mode;
        this.start = fen;
        this.line = line;
        this.trainRed = trainRed;
        this.puzzle = puzzle;
        restart();
    }

    static StudySession analysis(Board board) {
        return new StudySession(Mode.ANALYSIS, board.fen(), null, board.redToMove, -1);
    }

    static StudySession recall(GameTree source, boolean red) {
        List<Integer> moves = new ArrayList<>();
        Board replay = new Board();
        if (!replay.fromFen(source.rootFen())) throw new IllegalArgumentException("无效起始局面");
        for (GameTree.Node node : source.currentLine()) {
            if (node.isRoot()) continue;
            if (!replay.legal(node.packed)) throw new IllegalArgumentException("棋谱与局面不符");
            replay.make(node.packed);
            moves.add(node.packed);
        }
        return new StudySession(Mode.RECALL, source.rootFen(), moves, red, -1);
    }

    static StudySession mate(int index) {
        Board board = new Board();
        board.fromFen(POSITIONS[index / 2] + " w");
        if (index % 2 != 0) {
            int[] original = board.sq.clone();
            for (int i = 0; i < 90; i++) board.sq[i] = -original[89 - i];
            board.redToMove = false;
        }
        return new StudySession(Mode.MATE, board.fen(), null, board.redToMove, index);
    }

    void restart() {
        work.newGame();
        work.board.fromFen(start);
        work.syncRoot();
        attempted = firstTry = 0;
        assisted = false;
        playReply();
    }

    private void playReply() {
        if (mode == Mode.RECALL && work.plies() < line.size() && work.board.redToMove != trainRed) {
            if (!work.play(line.get(work.plies()))) throw new IllegalArgumentException("棋谱应手与局面不符");
        }
    }

    boolean complete() {
        return mode == Mode.MATE ? work.plies() > 0 : mode == Mode.RECALL && work.plies() == line.size();
    }

    int answer() {
        if (complete()) return -1;
        if (mode == Mode.RECALL) return line.get(work.plies());
        if (mode == Mode.MATE) {
            for (int move : work.board.legalMoves()) if (mates(move)) return move;
        }
        return -1;
    }

    private boolean mates(int move) {
        Board board = work.board;
        int captured = board.sq[move % 90];
        if (Math.abs(captured) == Board.K) return false;
        board.make(move);
        try {
            return board.attacked(board.kingSq(board.redToMove), !board.redToMove) && !board.hasLegalMove();
        } finally {
            board.unmake(move, captured);
        }
    }

    Result play(int move) {
        if (complete() || !work.board.legal(move)) return Result.ILLEGAL;
        if ((mode == Mode.RECALL && move != answer()) || (mode == Mode.MATE && !mates(move))) {
            assisted = true;
            return Result.RETRY;
        }
        work.play(move);
        if (mode != Mode.ANALYSIS) {
            attempted++;
            if (!assisted) firstTry++;
            assisted = false;
            playReply();
        }
        return Result.ADVANCED;
    }
}
