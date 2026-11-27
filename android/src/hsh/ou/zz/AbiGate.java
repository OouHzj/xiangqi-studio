package hsh.ou.zz;

/**
 * ABI 闸门（纯逻辑，宿主机可测）。
 *
 * <p>背景：x86 模拟器上跑 arm64 皮卡鱼会**反复 native crash**（tombstone 里是
 * `houdini64 + libpikafish.so`），而 App 又会立刻回退到 Java 引擎——用户无感，
 * 但后台一直崩。所以启动外部二进制之前必须先问一句"这台机器跑得了吗"。
 */
public final class AbiGate {

    private AbiGate() {
    }

    /**
     * 能不能启动随包的 arm64 外部引擎。
     *
     * @param abis {@code Build.SUPPORTED_ABIS}
     * @return 全为 arm 系才允许；含任何 x86/x86_64 一律拒绝
     */
    public static boolean nativeAllowed(String[] abis) {
        if (abis == null || abis.length == 0) return false;
        for (String abi : abis) {
            if (abi == null) continue;
            String a = abi.trim().toLowerCase(java.util.Locale.US);
            if (a.startsWith("x86")) return false;
        }
        for (String abi : abis) {
            if (abi == null) continue;
            String a = abi.trim().toLowerCase(java.util.Locale.US);
            if (a.startsWith("arm")) return true;
        }
        return false;
    }

    /** 给设置页/日志用的一句话说明。 */
    public static String reason(String[] abis) {
        return nativeAllowed(abis) ? "arm 设备：可用外部引擎" : "x86/未知 ABI：只跑内置 Java 引擎";
    }
}
