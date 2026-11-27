package hsh.ou.zz;

/**
 * 棋谱列表的展示信息（纯逻辑，宿主机可测）。
 *
 * <p>只显示字节数对用户没意义——他关心的是"这份棋谱多少手、什么时候存的"。
 */
public final class FilesMeta {

    private FilesMeta() {
    }

    /** `刚刚` / `3 分钟前` / `今天 14:05` / `11-03 14:05`；时间异常（未来/0）给 `—`。 */
    public static String when(long modifiedMs, long nowMs) {
        if (modifiedMs <= 0) return "—";
        long diff = nowMs - modifiedMs;
        if (diff < 0) return "—";
        if (diff < 60_000L) return "刚刚";
        if (diff < 3600_000L) return (diff / 60_000L) + " 分钟前";
        java.util.Calendar a = java.util.Calendar.getInstance();
        java.util.Calendar b = java.util.Calendar.getInstance();
        a.setTimeInMillis(modifiedMs);
        b.setTimeInMillis(nowMs);
        String hm = String.format(java.util.Locale.US, "%02d:%02d",
                a.get(java.util.Calendar.HOUR_OF_DAY), a.get(java.util.Calendar.MINUTE));
        boolean sameDay = a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR)
                && a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR);
        if (sameDay) return "今天 " + hm;
        String md = String.format(java.util.Locale.US, "%02d-%02d",
                a.get(java.util.Calendar.MONTH) + 1, a.get(java.util.Calendar.DAY_OF_MONTH));
        return md + " " + hm;
    }

    /** `151 B` / `12.3 KB`。 */
    public static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        return String.format(java.util.Locale.US, "%.1f KB", bytes / 1024f);
    }

    /** 是不是复盘导出的报告（`.md`）；批量清理只碰这一类。 */
    public static boolean isReport(String name) {
        return name != null && name.toLowerCase(java.util.Locale.US).endsWith(".md");
    }

    /** 类型标签：`.hsh/.pgn` 是棋谱，`.md` 是复盘导出的报告。 */
    public static String typeLabel(String name) {
        if (name == null) return "";
        String n = name.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".hsh") || n.endsWith(".pgn")) return "棋谱";
        if (n.endsWith(".md")) return "报告";
        return "";
    }

    /** 列表面板那一行：棋谱给手数，报告没有手数概念就给"报告"+时间。 */
    public static String rowFor(String name, int plies, long modifiedMs, long nowMs) {
        String type = typeLabel(name);
        if ("报告".equals(type)) return "报告 · " + when(modifiedMs, nowMs);
        String hands = Math.max(0, plies) + " 手 · " + when(modifiedMs, nowMs);
        return type.isEmpty() ? hands : type + " · " + hands;
    }

    /** 列表右侧那一行：`12 手 · 3 分钟前`。 */
    public static String row(int plies, long modifiedMs, long nowMs) {
        return Math.max(0, plies) + " 手 · " + when(modifiedMs, nowMs);
    }

    /** 棋谱文本里的手数：第一行是 `#fen|…` 头，其余每行一手；空行与坏行不计。 */
    public static int pliesFromText(String text) {
        if (text == null || text.trim().isEmpty()) return 0;
        int n = 0;
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            String s = line.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            if (s.indexOf('|') > 0) n++;
        }
        return n;
    }

    /** 列表为空时说的那句话。 */
    public static String emptyHint() {
        return "还没有棋谱：走几手后点底部「保存棋谱」，或从别处分享过来";
    }
}
