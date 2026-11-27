package com.sojourners.chess.diff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 读 docs/refactor/behavior-changes.md 的表格。格式见该文件自身的说明。 */
public final class BehaviorLedger {

    public static final List<String> STATUSES = List.of("APPROVED", "PENDING", "REJECTED");

    public record Entry(String id, String phenomenon, String rootCause, String impact,
                        String status, String date) {
    }

    private BehaviorLedger() {
    }

    public static Map<String, Entry> load(Path file) throws IOException {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String t = line.trim();
            if (!t.startsWith("|")) {
                continue;
            }
            String body = t;
            if (body.endsWith("|")) {
                body = body.substring(0, body.length() - 1);
            }
            if (body.startsWith("|")) {
                body = body.substring(1);
            }
            String[] c = body.split("\\|");
            if (c.length < 6) {
                continue;
            }
            String id = c[0].trim();
            if (id.equals("id") || id.matches("-+")) {
                continue;
            }
            out.put(id, new Entry(id, c[1].trim(), c[2].trim(), c[3].trim(), c[4].trim(), c[5].trim()));
        }
        return out;
    }

    public static boolean approved(Map<String, Entry> entries, String id) {
        Entry e = entries.get(id);
        return e != null && "APPROVED".equals(e.status());
    }
}
