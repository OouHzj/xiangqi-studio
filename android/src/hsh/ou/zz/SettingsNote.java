package hsh.ou.zz;

/**
 * 设置项的"内置引擎下是否生效"说明（纯逻辑，宿主机可测）。
 *
 * <p>本版默认跑内置 Java 引擎：它是**单线程、固定置换表、按时长搜**。
 * 于是「线程数」「Hash」「即时分析深度」这几项在它身上根本不生效——
 * 界面上如果不说，用户改完发现没变化，只会以为是自己操作错了。
 */
public final class SettingsNote {

    private SettingsNote() {
    }

    /**
     * @param key      设置键
     * @param javaMode 是否内置引擎
     * @return 需要显示在行尾的短说明；不需要返回空串
     */
    public static String note(String key, boolean javaMode) {
        if (!javaMode) return "";
        if ("threads".equals(key) || "hash".equals(key)) return "内置引擎不用";
        if ("maxDepth".equals(key)) return "内置引擎按时长";
        return "";
    }

    /** 把说明拼到值后面：`2 · 内置引擎不用`。 */
    public static String decorate(String value, String key, boolean javaMode) {
        String n = note(key, javaMode);
        return n.isEmpty() ? value : value + " · " + n;
    }
}
