package com.sojourners.chess.config;

import com.xiangqi.studio.shared.chaos.ChaosConfig;
import com.xiangqi.studio.shared.chaos.ChaosProfile;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

/**
 * 乱走棋设置的独立存储（chaos.properties）。
 *
 * <p>刻意不塞进 {@code Properties}：后者是 Java 原生序列化，字段增删会直接影响
 * 老用户磁盘格式；乱走棋是新功能，用独立的文本配置最安全。
 */
public final class ChaosSettings {

    private final File file;
    private ChaosConfig config;

    public ChaosSettings(File file) {
        this.file = file;
        this.config = load();
    }

    public ChaosConfig config() {
        return config;
    }

    public void save(ChaosConfig config) {
        this.config = config;
        if (file == null) {
            return;
        }
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        Properties p = new Properties();
        p.setProperty("enabled", Boolean.toString(config.enabled()));
        p.setProperty("profile", config.profile().id());
        p.setProperty("topK", Integer.toString(config.topK()));
        p.setProperty("maxLossCp", Integer.toString(config.maxLossCp()));
        p.setProperty("temperature", Double.toString(config.temperature()));
        p.setProperty("bestFloor", Double.toString(config.bestFloor()));
        p.setProperty("guard", Boolean.toString(config.guard()));
        p.setProperty("dynamic", Boolean.toString(config.dynamic()));
        p.setProperty("openingBoost", Boolean.toString(config.openingBoost()));
        p.setProperty("antiRepeat", Boolean.toString(config.antiRepeat()));
        p.setProperty("seed", Long.toString(config.seed()));
        try (OutputStream out = new FileOutputStream(file)) {
            p.store(out, "Xiangqi Studio chaos settings");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private ChaosConfig load() {
        ChaosConfig fallback = ChaosConfig.builder(ChaosProfile.BALANCED)
                .enabled(false)
                .seed(System.nanoTime())
                .build();
        if (file == null || !file.isFile()) {
            return fallback;
        }
        Properties p = new Properties();
        try (InputStream in = new FileInputStream(file)) {
            p.load(in);
        } catch (IOException e) {
            return fallback;
        }
        try {
            ChaosProfile profile = ChaosProfile.fromId(p.getProperty("profile", "balanced"));
            return ChaosConfig.builder(profile)
                    .enabled(Boolean.parseBoolean(p.getProperty("enabled", "false")))
                    .topK(Integer.parseInt(p.getProperty("topK", "3")))
                    .maxLossCp(Integer.parseInt(p.getProperty("maxLossCp",
                            Integer.toString(profile.maxLossCp()))))
                    .temperature(Double.parseDouble(p.getProperty("temperature",
                            Double.toString(profile.temperature()))))
                    .bestFloor(Double.parseDouble(p.getProperty("bestFloor",
                            Double.toString(profile.bestFloor()))))
                    .guard(Boolean.parseBoolean(p.getProperty("guard",
                            Boolean.toString(profile.guard()))))
                    .dynamic(Boolean.parseBoolean(p.getProperty("dynamic", "true")))
                    .openingBoost(Boolean.parseBoolean(p.getProperty("openingBoost", "true")))
                    .antiRepeat(Boolean.parseBoolean(p.getProperty("antiRepeat", "true")))
                    .seed(Long.parseLong(p.getProperty("seed", Long.toString(System.nanoTime()))))
                    .build();
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
