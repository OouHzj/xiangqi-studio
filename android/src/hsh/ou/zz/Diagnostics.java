package hsh.ou.zz;

/**
 * 诊断信息（纯逻辑，宿主机可测）。
 *
 * <p>用户反馈"卡 / 闪退 / 分析不动"时，一问三不知最麻烦。这里把关键事实拼成一段可复制的文本：
 * ABI 与外部引擎闸门、当前引擎模式、分析参数、版本号。
 */
public final class Diagnostics {

    private Diagnostics() {
    }

    public static String report(String[] abis, boolean javaMode, String engineTag,
                                int thinkMs, int threads, int hashMb, String version) {
        return report(abis, javaMode, engineTag, thinkMs, threads, hashMb, version, true);
    }

    /**
     * @param nativeLibPresent 随包的 arm64 外部引擎（libpikafish.so）是否存在
     */
    public static String report(String[] abis, boolean javaMode, String engineTag,
                                int thinkMs, int threads, int hashMb, String version,
                                boolean nativeLibPresent) {
        StringBuilder sb = new StringBuilder();
        sb.append("版本：").append(version == null ? "?" : version).append('\n');
        sb.append("ABI：").append(join(abis)).append('\n');
        sb.append("外部引擎：").append(AbiGate.nativeAllowed(abis) ? "允许" : "禁用（x86/未知）")
                .append(" · ").append(AbiGate.reason(abis)).append('\n');
        // engineTag 优先：它能带上"（用户强制）"这类限定词，比二选一的枚举更有信息量
        sb.append("当前引擎：").append(engineTag == null ? (javaMode ? "内置 Java" : "外部") : engineTag).append('\n');
        sb.append("外部引擎文件：").append(nativeLibPresent ? "已打包（libpikafish.so）" : "缺失").append('\n');
        sb.append("单步时长：").append(thinkMs).append(" ms\n");
        sb.append("线程 / 置换：").append(threads).append(" / ").append(hashMb).append(" MB\n");
        sb.append("提示：若分析不动，先看这行的引擎是否为「内置 Java」；x86 模拟器只跑内置引擎。");
        return sb.toString();
    }

    static String join(String[] abis) {
        if (abis == null || abis.length == 0) return "?";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < abis.length; i++) {
            if (i > 0) sb.append(", ");
            sb.append(abis[i]);
        }
        return sb.toString();
    }
}
