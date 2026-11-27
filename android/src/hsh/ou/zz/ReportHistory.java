package hsh.ou.zz;

/**
 * 复盘指标的历史记录（纯逻辑，宿主机可测）。
 *
 * <p>只存一行紧凑文本，用于"比上一盘"：步数、库命中、引擎吻合率、平均损失。
 * 不做数据库、不做图表——先把"有没有进步"这件事说清楚。
 */
public final class ReportHistory {

    /** 一行就是一次复盘的关键数字（+ 可选的棋谱存档，用于回放）。 */
    public static final class Entry {
        public final int plies;
        public final int bookHits;
        public final int agreePercent;
        public final int avgLossCp;
        /** 那一次的棋谱文本（{@code GameTree.export()}）；空串 = 没存。 */
        public final String record;
        /** 分析时的单步时长（毫秒）；0 = 旧记录没记。 */
        public final int stepMs;
        /** 结束时轮到谁走：`w` / `b`；空串 = 旧记录没记。 */
        public final String side;

        public Entry(int plies, int bookHits, int agreePercent, int avgLossCp) {
            this(plies, bookHits, agreePercent, avgLossCp, "");
        }

        public Entry(int plies, int bookHits, int agreePercent, int avgLossCp, String record) {
            this(plies, bookHits, agreePercent, avgLossCp, 0, "", record);
        }

        public Entry(int plies, int bookHits, int agreePercent, int avgLossCp,
                     int stepMs, String side, String record) {
            this.plies = Math.max(0, plies);
            this.bookHits = Math.max(0, bookHits);
            this.agreePercent = Math.max(0, Math.min(100, agreePercent));
            this.avgLossCp = Math.max(0, avgLossCp);
            this.stepMs = Math.max(0, stepMs);
            this.side = side == null ? "" : side;
            this.record = record == null ? "" : record;
        }

        public String encode() {
            String base = plies + "|" + bookHits + "|" + agreePercent + "|" + avgLossCp;
            // 老的四列（无存档、无单步时长）保持原样，磁盘上的旧记录按这个认
            if (record.isEmpty() && stepMs == 0 && side.isEmpty()) return base;
            return base + "|" + stepMs + "|" + side + "|" + escape(record);
        }

        /** 解析失败返回 null（历史数据坏了不该让报告打不开）。 */
        public static Entry decode(String s) {
            if (s == null) return null;
            String[] f = s.split("\\|", 7);
            if (f.length < 4) return null;
            try {
                // 六列以上是新格式（stepMs|side|record），五列是"老格式 + 存档"
                String rec;
                int step = 0;
                String side = "";
                if (f.length >= 7) {
                    step = Integer.parseInt(f[4].trim());
                    side = f[5].trim();
                    rec = unescape(f[6]);
                } else if (f.length == 6) {
                    step = Integer.parseInt(f[4].trim());
                    side = f[5].trim();
                    rec = "";
                } else {
                    rec = f.length == 5 ? unescape(f[4]) : "";
                }
                return new Entry(Integer.parseInt(f[0].trim()), Integer.parseInt(f[1].trim()),
                        Integer.parseInt(f[2].trim()), Integer.parseInt(f[3].trim()), step, side, rec);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** 棋谱里有换行和竖线，存进单行历史要转义。 */
    static String escape(String s) {
        if (s == null || s.isEmpty()) return "";
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("|", "\\p");
    }

    static String unescape(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'n') sb.append('\n');
                else if (n == 'p') sb.append('|');
                else if (n == '\\') sb.append('\\');
                else sb.append(n);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private ReportHistory() {
    }

    /** 取最近一行（最后一行）；没有返回 null。 */
    public static Entry last(String all) {
        if (all == null || all.trim().isEmpty()) return null;
        String[] lines = all.trim().split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            Entry e = Entry.decode(lines[i]);
            if (e != null) return e;
        }
        return null;
    }

    /** 全部条目（按存储顺序：旧的在前），坏行跳过。 */
    public static java.util.List<Entry> list(String all) {
        java.util.List<Entry> out = new java.util.ArrayList<>();
        if (all == null || all.trim().isEmpty()) return out;
        for (String line : all.trim().split("\n")) {
            Entry e = Entry.decode(line);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** 一行给人看的摘要。 */
    public static String line(Entry e) {
        if (e == null) return "";
        String extra = "";
        if (e.stepMs > 0) extra += " · 单步 " + (e.stepMs / 1000) + "s";
        if (!e.side.isEmpty()) extra += " · " + ("w".equals(e.side) ? "红走" : "黑走");
        return e.plies + " 手 · 库 " + e.bookHits + " · 吻合 " + e.agreePercent + "% · 均损 "
                + fmt(e.avgLossCp) + "cp" + extra;
    }

    /** 追加一行并只保留最近 max 条。 */
    public static String push(String all, Entry e, int max) {
        if (e == null) return all == null ? "" : all;
        StringBuilder sb = new StringBuilder();
        String[] lines = all == null || all.trim().isEmpty() ? new String[0] : all.trim().split("\n");
        int keep = Math.max(1, max) - 1;
        int from = Math.max(0, lines.length - keep);
        for (int i = from; i < lines.length; i++) {
            if (Entry.decode(lines[i]) == null) continue;
            sb.append(lines[i].trim()).append('\n');
        }
        sb.append(e.encode());
        return sb.toString();
    }

    /**
     * 与上一盘对比的文字；没有上一盘返回空串。
     *
     * <p>只比"越大越好/越小越好"明确的三项：库命中（越多越好）、吻合率（越高越好）、
     * 平均损失（越低越好）。步数不参与评价，只作背景。
     */
    public static String compare(Entry prev, Entry cur) {
        if (prev == null || cur == null) return "";
        return "比上次报告：库命中 " + prev.bookHits + "→" + cur.bookHits
                + "、引擎吻合 " + prev.agreePercent + "%→" + cur.agreePercent + "%"
                + "、平均损失 " + fmt(prev.avgLossCp) + "→" + fmt(cur.avgLossCp) + "cp";
    }

    /**
     * 历史列表的展示文本：新的在前，最多 {@code max} 条，并给"平均损失最大"的那条标 `← 最差`。
     *
     * <p>标最差是为了让用户一眼挑出该复盘的那盘——纯数字列表里 0.66 和 0.11 要逐行读才看得出来。
     */
    public static String[] summary(java.util.List<Entry> list, int max) {
        if (list == null || list.isEmpty()) return new String[0];
        int n = Math.min(max, list.size());
        String[] out = new String[n];
        int worstAt = -1;
        int worstLoss = Integer.MIN_VALUE;
        for (int i = 0, k = list.size() - 1; i < n; i++, k--) {
            out[i] = (i + 1) + ". " + line(list.get(k));
            if (list.get(k).avgLossCp > worstLoss) {
                worstLoss = list.get(k).avgLossCp;
                worstAt = i;
            }
        }
        // 只有一条时不标（没有比较意义），且损失为 0 也不标
        if (n > 1 && worstAt >= 0 && worstLoss > 0) {
            out[worstAt] = out[worstAt] + "  ← 最差";
        }
        return out;
    }

    static String fmt(int cp) {
        return String.format(java.util.Locale.US, "%.2f", cp / 100f);   // 与报告其它地方的两位小数保持一致
    }
}
