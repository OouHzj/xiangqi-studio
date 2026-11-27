package com.sojourners.chess.diff;

import com.sojourners.chess.core.codec.FenCodec;
import com.sojourners.chess.core.model.Position;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 从 golden.tsv 读局面。旧实现删除后，这是测试唯一的随机局面来源 ——
 * 原先的 CorpusGenerator 靠旧 canGo/isJiang 驱动走子，已随之退役。
 */
public final class SnapshotCorpus {

    public static final Path SNAPSHOT = Path.of("src/test/resources/diff/golden.tsv");

    private SnapshotCorpus() {
    }

    public static List<String> rows() throws IOException {
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(SNAPSHOT, StandardCharsets.UTF_8)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                out.add(line);
            }
        }
        return out;
    }

    public static List<Position> positions() throws IOException {
        List<Position> out = new ArrayList<>();
        for (String row : rows()) {
            out.add(FenCodec.parse(row.split("\t", -1)[0]));
        }
        return out;
    }
}
