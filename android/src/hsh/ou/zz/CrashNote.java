package hsh.ou.zz;

/**
 * 崩溃摘要（纯逻辑，宿主机可测）。
 *
 * <p>用户报"闪退"时最需要两样东西：**哪个异常**、**在哪里**。这里只做一件事：
 * 把 `Throwable` 压成一两行可读文本，存进偏好，诊断页直接显示——不用接 adb 也能自查。
 */
public final class CrashNote {

    private CrashNote() {
    }

    /** `java.lang.IllegalStateException: xxx @ 堆栈第一处本应用代码` */
    public static String summarize(Throwable t) {
        if (t == null) return "";
        String msg = t.getMessage() == null ? "" : t.getMessage().trim();
        if (msg.length() > 120) msg = msg.substring(0, 120) + "…";
        String where = firstAppFrame(t);
        StringBuilder sb = new StringBuilder(t.getClass().getName());
        if (!msg.isEmpty()) sb.append(": ").append(msg);
        if (!where.isEmpty()) sb.append(" @ ").append(where);
        return sb.toString();
    }

    /** 堆栈里第一处 `hsh.ou.zz` 的帧（`File.java:123` 这种），没有就返回空。 */
    public static String firstAppFrame(Throwable t) {
        if (t == null || t.getStackTrace() == null) return "";
        for (StackTraceElement e : t.getStackTrace()) {
            String cn = e.getClassName();
            if (cn != null && cn.startsWith("hsh.ou.zz")) {
                String file = e.getFileName() == null ? "?" : e.getFileName();
                return file + ":" + e.getLineNumber();
            }
        }
        return "";
    }

    /**
     * 只保留最近 {@code max} 条（换行分隔）：崩溃往往连着发生，只看最后一条会丢线索。
     */
    public static String push(String existing, String note, int max) {
        String base = existing == null ? "" : existing.trim();
        String add = note == null ? "" : note.trim();
        StringBuilder sb = new StringBuilder();
        if (!base.isEmpty()) sb.append(base);
        if (!add.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(add);
        }
        if (sb.length() == 0) return "";
        String[] all = sb.toString().split("\n");
        int keep = Math.max(1, max);
        int from = Math.max(0, all.length - keep);
        StringBuilder out = new StringBuilder();
        for (int i = from; i < all.length; i++) {
            if (out.length() > 0) out.append('\n');
            out.append(all[i]);
        }
        return out.toString();
    }

    /** 诊断页那一行；没记录时给"无记录"。多条时只显示条数与最后一条，避免撑爆弹层。 */
    public static String line(String saved) {
        String s = saved == null ? "" : saved.trim();
        if (s.isEmpty()) return "上次崩溃：无记录";
        String[] all = s.split("\n");
        if (all.length == 1) return "上次崩溃：" + all[0];
        return "上次崩溃（共 " + all.length + " 条，最后一条）：" + all[all.length - 1];
    }
}
