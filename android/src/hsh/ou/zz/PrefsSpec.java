package hsh.ou.zz;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数值型设置项的规格表（纯逻辑，宿主机可测）。
 *
 * <p>`Prefs` 里二十来个 getter/setter 的默认值和合法区间原来散在各处：
 * 界面上给出 1~10 秒、代码里却接受 0 或 99999。这里把"默认值 + 区间"集中成一张表，
 * 写入时统一夹紧，避免坏值进偏好文件后又在下游炸开。
 */
public final class PrefsSpec {

    /** 一条规格：键名、默认值、允许区间。 */
    public static final class Spec {
        public final String key;
        public final int def;
        public final int min;
        public final int max;

        Spec(String key, int def, int min, int max) {
            this.key = key;
            this.def = def;
            this.min = min;
            this.max = max;
        }

        public int clamp(int v) {
            return v < min ? min : (v > max ? max : v);
        }

        public boolean inRange(int v) {
            return v >= min && v <= max;
        }
    }

    private static final Map<String, Spec> ALL = new LinkedHashMap<>();

    static {
        add("thinkMs", 5000, 500, 60000);      // 单步时长
        add("maxDepth", 22, 4, 64);            // 最大深度（与 Prefs 实际默认一致）
        add("threads", 2, 1, 8);
        add("hash", 128, 16, 1024);
        add("rule", 1, 0, 1);                  // 规则（0 亚规 / 1 中规；默认中规）
        add("animMs", 300, 0, 2000);           // 走子动画（与 Prefs 实际默认一致）
        add("bookStrategy", 0, 0, 2);
        add("introDir", 0, 0, 1);
        add("stepTime", 1000, 100, 60000);     // 单步间隔
        add("chaosTopK", 3, 2, 6);             // 「乱走」候选数
        add("chaosMaxLoss", 40, 0, 500);       // 「乱走」最大掉分
        add("connectThinkMs", 1500, 200, 10000);// 连线识别时的引擎时长
        add("quality", 1, 0, 2);               // 分析质量档位
        add("engineChoice", 0, 0, 1);          // 引擎选择（0 自动 / 1 仅内置）
    }

    private static void add(String key, int def, int min, int max) {
        ALL.put(key, new Spec(key, def, min, max));
    }

    private PrefsSpec() {
    }

    public static Spec of(String key) {
        return ALL.get(key);
    }

    /** 未知键原样返回（不是数值项的键不该被夹紧）。 */
    public static int clamp(String key, int v) {
        Spec s = ALL.get(key);
        return s == null ? v : s.clamp(v);
    }

    /** 未知键返回 0。 */
    public static int defaultOf(String key) {
        Spec s = ALL.get(key);
        return s == null ? 0 : s.def;
    }

    public static int size() {
        return ALL.size();
    }

    public static java.util.Collection<Spec> all() {
        return ALL.values();
    }
}
