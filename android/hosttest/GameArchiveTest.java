package hsh.ou.zz;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class GameArchiveTest {
    public static void main(String[] args) throws Exception {
        Path dir = java.nio.file.Files.createTempDirectory(Path.of("out").toAbsolutePath(), "archive-test-");
        try {
            String root = "#fen|" + new Board().fen();
            String body = root + "\n1|0|h2e2|炮二平五|验证注释|0|0\n";
            String pgn = "[Event \"测试\"]\n\n1. h2e2 h9g7 *\n";
            File game = GameArchive.save(dir.toFile(), "棋谱.hsh", body);
            File pgnFile = GameArchive.save(dir.toFile(), "棋局.pgn", pgn);
            File archive = GameArchive.backup(dir.toFile(), "棋谱.zip", List.of(game, pgnFile));
            byte[] before = java.nio.file.Files.readAllBytes(archive.toPath());

            Set<String> namesBeforeFailure = new HashSet<>(Arrays.asList(dir.toFile().list()));
            try {
                GameArchive.backup(dir.toFile(), "棋谱.zip", List.of(game, dir.resolve("missing.hsh").toFile()));
                throw new AssertionError("source read should fail");
            } catch (IOException expected) {
                check("backup-failure-no-partial", namesBeforeFailure.equals(
                        new HashSet<>(Arrays.asList(dir.toFile().list()))));
                check("backup-failure-keeps-original", Arrays.equals(before,
                        java.nio.file.Files.readAllBytes(archive.toPath())));
            }

            check("zip-restores-both", GameArchive.restore(dir.toFile(), archive) == 2);
            check("hsh-keeps-data", body.equals(java.nio.file.Files.readString(dir.resolve("棋谱-2.hsh"))));
            check("pgn-keeps-format", pgn.equals(java.nio.file.Files.readString(dir.resolve("棋局-2.pgn"))));
            check("original-keeps-data", body.equals(java.nio.file.Files.readString(game.toPath())));
            File legacy = dir.resolve("旧备份.txt").toFile();
            java.nio.file.Files.writeString(legacy.toPath(), body + "\n\n" + body);
            check("legacy-restores", GameArchive.restore(dir.toFile(), legacy) == 2
                    && body.trim().equals(java.nio.file.Files.readString(dir.resolve("恢复-2.hsh"))));

            String longNote = body + "注释".repeat(500_000);
            File large = GameArchive.save(dir.toFile(), "大型.hsh", longNote);
            File largeZip = GameArchive.backup(dir.toFile(), "大型.zip", List.of(large));
            check("large-round-trip", GameArchive.restore(dir.toFile(), largeZip) == 1
                    && longNote.equals(java.nio.file.Files.readString(dir.resolve("大型-2.hsh"))));
            rejectsOversizedLegacyLine(dir);
            try {
                GameArchive.save(dir.toFile(), "过大.hsh", "注".repeat(5_600_000));
                throw new AssertionError("UTF-8 byte limit");
            } catch (IOException expected) {
                check("utf8-size-limit", !java.nio.file.Files.exists(dir.resolve("过大.hsh")));
            }
            System.out.println("GAME_ARCHIVE_OK");
        } finally {
            try (var files = java.nio.file.Files.list(dir)) {
                for (Path file : files.toArray(Path[]::new)) {
                    if (!file.normalize().getParent().equals(dir) || !java.nio.file.Files.isRegularFile(file))
                        throw new IOException("Unexpected test entry " + file);
                    java.nio.file.Files.delete(file);
                }
            }
            java.nio.file.Files.delete(dir);
        }
    }

    private static void rejectsOversizedLegacyLine(Path dir) throws IOException {
        Path legacy = dir.resolve("超长文本.txt");
        byte[] chunk = new byte[256 * 1024];
        Arrays.fill(chunk, (byte) 'a');
        try (var out = java.nio.file.Files.newOutputStream(legacy)) {
            for (int i = 0; i <= 64; i++) out.write(chunk);
        }
        Set<String> before = new HashSet<>(Arrays.asList(dir.toFile().list()));
        try {
            GameArchive.restore(dir.toFile(), legacy.toFile());
            throw new AssertionError("unbounded legacy line");
        } catch (IOException expected) {
            check("legacy-line-bounded", expected.getMessage().contains("棋谱行")
                    && before.equals(new HashSet<>(Arrays.asList(dir.toFile().list()))));
        }
    }

    private static void check(String name, boolean pass) {
        if (!pass) throw new AssertionError(name);
        System.out.println("PASS " + name);
    }
}
