package com.sojourners.chess.diff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** 差异落盘成 JSON，供人工逐条审阅并在 BC 台账里引用。 */
public final class DiffReport {

    public static final Path DEFAULT_PATH = Path.of("target", "diff", "findings.json");

    private DiffReport() {
    }

    public static void write(Path path, List<String> findings) throws IOException {
        if (path.getParent() != null) {
            Files.createDirectories(path.getParent());
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"count\": ").append(findings.size()).append(",\n  \"findings\": [\n");
        for (int i = 0; i < findings.size(); i++) {
            sb.append("    \"").append(escape(findings.get(i)));
            sb.append(i == findings.size() - 1 ? "\"\n" : "\",\n");
        }
        sb.append("  ]\n}\n");
        Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
}
