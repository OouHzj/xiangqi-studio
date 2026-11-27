import hsh.ou.zz.FileName;

/** 棋谱文件名规则闸门：去危险字符、补扩展名、限长、空名拒绝。 */
public class FileNameTest {

    static int fails = 0;

    static void checkEq(String name, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        System.out.println((ok ? "PASS " : "FAIL ") + name + (ok ? "" : "  want=" + want + " got=" + got));
        if (!ok) fails++;
    }

    static void check(String name, boolean cond) {
        check(name, cond, "");
    }
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    public static void main(String[] args) {
        checkEq("plain", "开局.hsh", FileName.sanitize("开局"));
        checkEq("keeps-suffix", "开局.hsh", FileName.sanitize("开局.hsh"));
        checkEq("case-suffix", "A.HSH", FileName.sanitize("A.HSH"));
        checkEq("trims-space", "红先.hsh", FileName.sanitize("  红先  "));
        checkEq("strips-slash", "etcpasswd.hsh", FileName.sanitize("../../etc/passwd"));
        checkEq("strips-colon", "C盘备份.hsh", FileName.sanitize("C:盘/备份"));
        checkEq("empty", null, FileName.sanitize("   "));
        checkEq("null", null, FileName.sanitize(null));

        String longName = new String(new char[80]).replace('\0', 'a');
        String s = FileName.sanitize(longName);
        check("length-limit", s != null && s.length() <= 48, "len=" + (s == null ? "null" : s.length()));
        checkEq("long-name-keeps-suffix", s, FileName.sanitize(longName + ".hsh"));

        checkEq("pretty", "回放-1104", FileName.pretty("回放-1104.hsh"));
        checkEq("pretty-no-suffix", "abc", FileName.pretty("abc"));
        checkEq("pretty-null", "", FileName.pretty(null));

        // 备份拆分：两份拼在一起能切回两份；空文本得空表
        String two = "#fen|A w - - 0 1\n1|0|h2e2|甲||0|0\n\n#fen|B b - - 0 1\n1|0|b2e2|乙||0|0";
        java.util.List<String> parts = hsh.ou.zz.BackupSplit.split(two);
        checkEq("split-two", 2, parts.size());
        check("split-first", parts.size() > 0 && parts.get(0).startsWith("#fen|A"), parts.isEmpty() ? "empty" : parts.get(0));
        check("split-second", parts.size() > 1 && parts.get(1).startsWith("#fen|B"), "");
        checkEq("split-empty", 0, hsh.ou.zz.BackupSplit.split("").size());
        checkEq("split-null", 0, hsh.ou.zz.BackupSplit.split(null).size());

        // 恢复序号：跳过已存在的号，不会覆盖也不会丢数据
        java.util.Set<Integer> taken = new java.util.HashSet<>(java.util.Arrays.asList(1, 2, 4));
        checkEq("next-index-3", 3, hsh.ou.zz.BackupSplit.nextIndex(taken::contains, 1));
        taken.add(3);
        checkEq("next-index-5", 5, hsh.ou.zz.BackupSplit.nextIndex(taken::contains, 1));
        checkEq("next-index-empty", 1, hsh.ou.zz.BackupSplit.nextIndex(k -> false, 1));

        if (fails > 0) {
            System.out.println("FILENAME_FAILED fails=" + fails);
            System.exit(1);
        }
        System.out.println("FILENAME_PASS");
    }
}
