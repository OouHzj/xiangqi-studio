package hsh.ou.zz;

import android.content.Context;
import android.content.SharedPreferences;

import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosProfile;

/** 全部本地设置。没有云端，没有账号，只有一个 xml。 */
public final class Prefs {
    private final SharedPreferences p;

    public Prefs(Context c) {
        p = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** 复盘历史（每行一次复盘的关键数字，见 ReportHistory）。 */
    public String reportHistory() { return p.getString("reportHistory", ""); }
    public void reportHistory(String v) { p.edit().putString("reportHistory", v == null ? "" : v).apply(); }

    /** 上次崩溃摘要（诊断页显示）。 */
    public String lastCrash() { return p.getString("lastCrash", ""); }
    public void lastCrash(String v) { p.edit().putString("lastCrash", v == null ? "" : v).apply(); }

    /** 崩溃路径专用：必须同步落盘（apply 是异步的，进程马上会死，写不进去）。 */
    public void lastCrashSync(String v) { p.edit().putString("lastCrash", v == null ? "" : v).commit(); }

    /** 分析质量档位（0 快速 / 1 标准 / 2 精细）。 */
    public int quality() { return p.getInt("quality", 1); }
    public void quality(int v) { p.edit().putInt("quality", Math.max(0, Math.min(2, v))).apply(); }

    /** 开局库是否只显示推荐分支（胜率 ≥30%）。 */
    public boolean bookOnlyStrong() { return p.getBoolean("bookOnlyStrong", false); }
    /** 自动对走：轮到自己就替走一手，走完继续分析，形成自对弈。 */
    public boolean autoLoop() { return p.getBoolean("autoLoop", false); }
    public void autoLoop(boolean v) { p.edit().putBoolean("autoLoop", v).apply(); }

    /** 引擎选择：0=自动（arm 用皮卡鱼，x86 用内置），1=只用内置 Java。 */
    PikafishBuild pikafishBuild() {
        return PikafishBuild.fromVersion(p.getString("pikafishBuild", null));
    }

    void pikafishBuild(PikafishBuild build) {
        p.edit().putString("pikafishBuild", build.version).apply();
    }

    public int engineChoice() { return p.getInt("engineChoice", 0); }
    public void engineChoice(int v) { p.edit().putInt("engineChoice", Math.max(0, Math.min(1, v))).apply(); }

    /** 开局库顺序使用 BookCompare 的模式编号，其中 0 为默认胜率降序。 */
    public int bookOrder() {
        int mode = p.getInt("bookOrder", BookCompare.WIN_RATE);
        return mode >= BookCompare.WIN_RATE && mode <= BookCompare.SCORE ? mode : BookCompare.WIN_RATE;
    }
    public void bookOrder(int v) { p.edit().putInt("bookOrder", v).apply(); }

    public boolean bookSortByDelta() { return p.getBoolean("bookSortByDelta", false); }
    public void bookSortByDelta(boolean v) { p.edit().putBoolean("bookSortByDelta", v).apply(); }
    public void bookOnlyStrong(boolean v) { p.edit().putBoolean("bookOnlyStrong", v).apply(); }

    /** 首次启动引导是否已看过。 */
    public boolean firstRunDone() { return p.getBoolean("firstRunDone", false); }
    public void firstRunDone(boolean v) { p.edit().putBoolean("firstRunDone", v).apply(); }

    // 第 1053 轮：默认皮肤改成 flat —— 它的 board.png 已按 Pro 实测色重做（#EFD6A6 底 + #8B6541 线），最接近原版观感。老用户已存的偏好不受影响（只是首次安装的默认值变了）。
        /** 第 1056 轮：分数单位——true=cp 整数（Pro 口径），false=兵（两位小数）。 */
    public boolean scoreCp() { return p.getBoolean("scoreCp", true); }
    public void scoreCp(boolean v) { p.edit().putBoolean("scoreCp", v).apply(); }

    public String skin() { return p.getString("skin", "flat"); }
    public void skin(String v) { p.edit().putString("skin", v).apply(); }

        /** 引擎日志（logcat -s XQ）：排障用，默认关。 */
    public boolean trace() { return p.getBoolean("trace", false); }
    public void trace(boolean v) { p.edit().putBoolean("trace", v).apply(); }

    public boolean bookOn() { return p.getBoolean("bookOn", true); }
    public void bookOn(boolean v) { p.edit().putBoolean("bookOn", v).apply(); }

    public int bookStrategy() { return p.getInt("bookStrategy", OpeningBook.PICK_BEST); }
    public void bookStrategy(int v) { p.edit().putInt("bookStrategy", v).apply(); }

    /** 默认值与 <code>PrefsSpec</code> 表保持一致（原写死 2000，与表的 5000 冲突）。 */
    public int thinkMs() { return p.getInt("thinkMs", PrefsSpec.defaultOf("thinkMs")); }
    public void thinkMs(int v) { p.edit().putInt("thinkMs", PrefsSpec.clamp("thinkMs", v)).apply(); }

    /** 搜索上限口径：0=时长优先（时长+深度双限，谁先到停），1=仅按步数，2=仅按时长。 */
    public int limitMode() { return p.getInt("limitMode", 0); }
    public void limitMode(int v) { p.edit().putInt("limitMode", v < 0 || v > 2 ? 0 : v).apply(); }

    public int maxDepth() { return p.getInt("maxDepth", PrefsSpec.defaultOf("maxDepth")); }
    public void maxDepth(int v) { p.edit().putInt("maxDepth", PrefsSpec.clamp("maxDepth", v)).apply(); }

    public int threads() { return p.getInt("threads", 2); }
    public void threads(int v) { p.edit().putInt("threads", PrefsSpec.clamp("threads", v)).apply(); }

    public int hash() { return p.getInt("hash", 128); }
    public void hash(int v) { p.edit().putInt("hash", PrefsSpec.clamp("hash", v)).apply(); }

    /** 0 亚洲棋规 1 中国棋规 2 天天棋规。 */
    public int rule() { return p.getInt("rule", PrefsSpec.defaultOf("rule")); }
    public void rule(int v) { p.edit().putInt("rule", v).apply(); }

    public int animMs() { return p.getInt("animMs", PrefsSpec.defaultOf("animMs")); }
    public void animMs(int v) { p.edit().putInt("animMs", v).apply(); }

    public int introDir() { return p.getInt("introDir", GameView.INTRO_CENTER); }
    public void introDir(int v) { p.edit().putInt("introDir", v).apply(); }

    public float sizeRatio() { return p.getFloat("sizeRatio", 1f); }
    public void sizeRatio(float v) { p.edit().putFloat("sizeRatio", v).apply(); }

    public boolean sound() { return p.getBoolean("sound", true); }
    public void sound(boolean v) { p.edit().putBoolean("sound", v).apply(); }

    public boolean ring() { return p.getBoolean("ring", true); }
    public void ring(boolean v) { p.edit().putBoolean("ring", v).apply(); }

    /** 棋盘朝向：true = 黑方在下（翻转）。重启后保持。 */
    public boolean flipped() { return p.getBoolean("flipped", false); }
    public void flipped(boolean v) { p.edit().putBoolean("flipped", v).apply(); }

    public boolean arrows() { return p.getBoolean("arrows", true); }
    public void arrows(boolean v) { p.edit().putBoolean("arrows", v).apply(); }

    public boolean backgroundThink() { return p.getBoolean("bgThink", true); }
    public void backgroundThink(boolean v) { p.edit().putBoolean("bgThink", v).apply(); }

    public int awaySteps() { return p.getInt("awaySteps", 0); }
    public void awaySteps(int v) { p.edit().putInt("awaySteps", v).apply(); }

    public boolean simpleMode() { return p.getBoolean("simple", false); }
    public void simpleMode(boolean v) { p.edit().putBoolean("simple", v).apply(); }


    /** 第三方画风：识别只靠学下来的签名，不用自带皮肤模板。 */
    public boolean learnedOnly() { return p.getBoolean("learnedOnly", false); }
    public void learnedOnly(boolean v) { p.edit().putBoolean("learnedOnly", v).apply(); }


    // ---------- 乱走棋 ----------
    public boolean chaosOn() { return p.getBoolean("chaosOn", false); }
    public void chaosOn(boolean v) { p.edit().putBoolean("chaosOn", v).apply(); }

    public String chaosProfile() { return p.getString("chaosProfile", "balanced"); }
    public void chaosProfile(String v) { p.edit().putString("chaosProfile", v).apply(); }

    public int chaosTopK() { return p.getInt("chaosTopK", 3); }
    public void chaosTopK(int v) { p.edit().putInt("chaosTopK", v).apply(); }

    public int chaosMaxLoss() { return p.getInt("chaosMaxLoss", 40); }
    public void chaosMaxLoss(int v) { p.edit().putInt("chaosMaxLoss", v).apply(); }

    public float chaosTemperature() { return p.getFloat("chaosTemperature", 22f); }
    public void chaosTemperature(float v) { p.edit().putFloat("chaosTemperature", v).apply(); }

    public float chaosBestFloor() { return p.getFloat("chaosBestFloor", 0.75f); }
    public void chaosBestFloor(float v) { p.edit().putFloat("chaosBestFloor", v).apply(); }

    public boolean chaosGuard() { return p.getBoolean("chaosGuard", true); }
    public void chaosGuard(boolean v) { p.edit().putBoolean("chaosGuard", v).apply(); }

    public boolean chaosDynamic() { return p.getBoolean("chaosDynamic", true); }
    public void chaosDynamic(boolean v) { p.edit().putBoolean("chaosDynamic", v).apply(); }

    public boolean chaosOpening() { return p.getBoolean("chaosOpening", true); }
    public void chaosOpening(boolean v) { p.edit().putBoolean("chaosOpening", v).apply(); }

    public boolean chaosAntiRepeat() { return p.getBoolean("chaosAntiRepeat", true); }
    public void chaosAntiRepeat(boolean v) { p.edit().putBoolean("chaosAntiRepeat", v).apply(); }

    public long chaosSeed() { return p.getLong("chaosSeed", System.nanoTime()); }
    public void chaosSeed(long v) { p.edit().putLong("chaosSeed", v).apply(); }

    public ChaosConfig chaosConfig() {
        return ChaosConfig.builder(ChaosProfile.fromId(chaosProfile()))
                .enabled(chaosOn())
                .topK(chaosTopK())
                .maxLossCp(chaosMaxLoss())
                .temperature(chaosTemperature())
                .bestFloor(chaosBestFloor())
                .guard(chaosGuard())
                .dynamic(chaosDynamic())
                .openingBoost(chaosOpening())
                .antiRepeat(chaosAntiRepeat())
                .seed(chaosSeed())
                .build();
    }

    public void saveChaos(ChaosConfig c) {
        chaosOn(c.enabled());
        chaosProfile(c.profile().id());
        chaosTopK(c.topK());
        chaosMaxLoss(c.maxLossCp());
        chaosTemperature((float) c.temperature());
        chaosBestFloor((float) c.bestFloor());
        chaosGuard(c.guard());
        chaosDynamic(c.dynamic());
        chaosOpening(c.openingBoost());
        chaosAntiRepeat(c.antiRepeat());
        chaosSeed(c.seed());
    }

    // ---------- 连线 ----------
    public String connectSide() { return p.getString("connectSide", "red"); }
    public void connectSide(String v) { p.edit().putString("connectSide", v).apply(); }

    public int connectThinkMs() { return p.getInt("connectThinkMs", PrefsSpec.defaultOf("connectThinkMs")); }
    public void connectThinkMs(int v) { p.edit().putInt("connectThinkMs", v).apply(); }

    public String connectGesture() { return p.getString("connectGesture", "swipe"); }
    public void connectGesture(String v) { p.edit().putString("connectGesture", v).apply(); }

    /** 连线识别皮肤；空 = 跟随棋盘皮肤。 */
    public String connectSkin() { return p.getString("connectSkin", ""); }
    public void connectSkin(String v) { p.edit().putString("connectSkin", v).apply(); }

    // ---------- 局域网桌面分析 ----------
    /** "ip:port"，空 = 未配置。只连用户填的局域网地址，不做外网请求。 */

}
