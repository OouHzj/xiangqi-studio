package com.sojourners.chess.openbook;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.legacy.LegacyBoard;
import com.sojourners.chess.core.model.Move;
import com.sojourners.chess.core.model.Position;
import com.sojourners.chess.core.model.Side;
import com.sojourners.chess.model.BookData;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Position lookup for the repertoire shipped with both applications. */
final class BundledRepertoire implements OpenBook {
    private record Choice(String move, float redRate, float redScore) {}

    private final Map<Position, Map<String, Choice>> positions = new HashMap<>();

    private static final class Holder {
        static final BundledRepertoire INSTANCE = read();
    }

    static BundledRepertoire instance() { return Holder.INSTANCE; }

    @Override
    public List<BookData> get(char[][] cells, boolean redGo) {
        return choices(LegacyBoard.fromCells(cells, redGo));
    }

    @Override
    public List<BookData> get(String fen, boolean onlyFinalPhase) {
        return choices(FenCodec.parse(fen));
    }

    @Override
    public void close() {}

    private List<BookData> choices(Position position) {
        var rows = positions.get(position);
        boolean redGo = position.sideToMove() == Side.RED;
        List<BookData> result = new ArrayList<>();
        if (rows == null) return result;
        for (Choice choice : rows.values()) {
            BookData data = new BookData();
            data.setMove(choice.move());
            data.setScore(Math.round(redGo ? choice.redScore() : -choice.redScore()));
            data.setWinRate(redGo ? choice.redRate() : 100.0 - choice.redRate());
            data.setSource("内置开局库");
            result.add(data);
        }
        return result;
    }

    private static BundledRepertoire read() {
        var repertoire = new BundledRepertoire();
        var root = FenCodec.parse(FenCodec.INITIAL_FEN);
        var ids = new HashMap<Integer, Position>();
        ids.put(0, root);
        var paths = new HashMap<String, Position>();
        paths.put("", root);
        try {
            repertoire.read("standard.book", ids, paths);
            repertoire.read("trained.book", ids, paths);
        } catch (IOException e) {
            System.err.println("内置开局库读取失败：" + e.getMessage());
        }
        return repertoire;
    }

    private void read(String asset, Map<Integer, Position> ids, Map<String, Position> paths) throws IOException {
        try (var stream = BundledRepertoire.class.getResourceAsStream("/book/" + asset)) {
            if (stream == null) throw new IOException(asset);
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] row = line.split("\\|", 7);
                    if (row.length < 6) continue;
                    String key = row[1].trim();
                    boolean byPath = key.startsWith("p:");
                    Position parent = byPath ? positionAt(paths, key.substring(2)) : ids.get(Integer.parseInt(key));
                    if (parent == null) continue;
                    Move move = Move.ofIccs(row[2].trim());
                    if (!byPath) ids.put(Integer.parseInt(row[0]), parent.play(move));
                    float rate = Float.parseFloat(row[4].trim());
                    float score = Float.parseFloat(row[5].trim());
                    positions.computeIfAbsent(parent, ignored -> new LinkedHashMap<>())
                            .putIfAbsent(move.iccs(), new Choice(move.iccs(), rate, score));
                }
            }
        }
    }

    private static Position positionAt(Map<String, Position> paths, String path) {
        Position known = paths.get(path);
        if (known != null) return known;
        int split = path.lastIndexOf(',');
        Position parent = positionAt(paths, split < 0 ? "" : path.substring(0, split));
        Position position = parent.play(Move.ofIccs(path.substring(split + 1)));
        paths.put(path, position);
        return position;
    }
}
