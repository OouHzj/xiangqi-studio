package hsh.ou.zz;

import com.sojourners.chess.manual.ChessManual;
import com.sojourners.chess.manual.ChessManualService;
import com.sojourners.chess.model.ManualRecord;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Adapter between TChess's variation tree and Android's native game format. */
public final class HshManual implements ChessManualService {
    @Override public ChessManual openChessManual(File file) {
        try {
            String body = new String(ChessManualService.readManualBytes(file), StandardCharsets.UTF_8);
            if (body.startsWith("\uFEFF")) body = body.substring(1);
            GameTree tree = new GameTree();
            String header = body.lines().findFirst().orElse("");
            boolean hasFen = header.startsWith("#fen|");
            if (hasFen && !new Board().fromFen(header.substring(5))) throw new IOException("起始局面无效");
            long rows = body.lines().filter(line -> !line.isBlank()).count() - (hasFen ? 1 : 0);
            if ((!hasFen && rows == 0) || tree.importText(body) != rows) throw new IOException("棋谱含无效着法或分支");
            ChessManual manual = new ChessManual();
            manual.setFenCode(tree.rootFen());
            ManualRecord root = new ManualRecord(0, "开始局面", 0);
            manual.setHead(root);
            record Pair(GameTree.Node source, ManualRecord target) {}
            Deque<Pair> pending = new ArrayDeque<>();
            pending.add(new Pair(tree.root, root));
            while (!pending.isEmpty()) {
                Pair pair = pending.remove();
                for (GameTree.Node node : pair.source.children) {
                    ManualRecord record = new ManualRecord(node.depth(), Notation.packedToUci(node.packed), node.san);
                    record.setRemark(node.comment);
                    record.setBookData(node.flag, node.score);
                    pair.target.getList().add(record);
                    pending.add(new Pair(node, record));
                }
            }
            return manual;
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    @Override public void saveChessManual(ChessManual manual, File file) {
        GameTree tree = new GameTree();
        if (!tree.board.fromFen(manual.getFenCode())) throw new IllegalArgumentException("起始局面无效");
        tree.syncRoot();
        Deque<Iterator<ManualRecord>> levels = new ArrayDeque<>();
        levels.push(manual.getHead().getList().iterator());
        Set<ManualRecord> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        while (!levels.isEmpty()) {
            Iterator<ManualRecord> siblings = levels.peek();
            if (!siblings.hasNext()) {
                levels.pop();
                tree.back();
                continue;
            }
            ManualRecord record = siblings.next();
            int move = Notation.uciToPacked(record.getMove());
            if (!seen.add(record) || tree.childWith(move) != null || !tree.play(move))
                throw new IllegalArgumentException("无法保存着法 " + record.getMove());
            tree.cur.comment = Objects.toString(record.getRemark(), "");
            tree.cur.flag = record.getBookFlag();
            tree.cur.score = record.getBookScore();
            levels.push(record.getList().iterator());
        }
        write(tree, file);
    }

    static void write(GameTree tree, File file) {
        Path target = file.toPath().toAbsolutePath();
        try {
            Path tmp = Files.createTempFile(target.getParent(), ".study-", ".tmp");
            try {
                Files.writeString(tmp, tree.export(), StandardCharsets.UTF_8);
                if (Files.size(tmp) > 16L * 1024 * 1024) throw new IOException("手机棋谱上限为 16 MiB");
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
