package hsh.ou.zz;

import java.io.IOException;
import java.nio.file.*;
import java.util.HashMap;
import java.util.Map;

final class StudyProgress {
    private final Path directory;
    private final Map<Integer, String> unsaved = new HashMap<>();

    StudyProgress(Path directory) { this.directory = directory; }

    String get(int puzzle) {
        if (unsaved.containsKey(puzzle)) return unsaved.get(puzzle);
        try {
            String value = Files.readString(file(puzzle));
            if (value.equals("已独立解出") || value.equals("待复习")) return value;
        } catch (IOException | SecurityException ignored) { }
        return "待练";
    }

    boolean put(int puzzle, String state) {
        try {
            Files.createDirectories(directory);
            Path tmp = Files.createTempFile(directory, ".mate-", ".tmp");
            try {
                Files.writeString(tmp, state);
                try { Files.move(tmp, file(puzzle), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file(puzzle), StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(tmp); }
            unsaved.remove(puzzle);
            return true;
        } catch (IOException | SecurityException e) {
            unsaved.put(puzzle, state);
            return false;
        }
    }

    private Path file(int puzzle) { return directory.resolve("mate-" + puzzle + ".txt"); }
}
