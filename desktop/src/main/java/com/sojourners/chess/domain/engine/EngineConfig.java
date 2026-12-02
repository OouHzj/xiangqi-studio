package com.sojourners.chess.domain.engine;

import java.io.Serializable;
import java.util.LinkedHashMap;

public class EngineConfig implements Serializable {
    public static final String BUILTIN_PATH = "builtin:xiangqi-studio-java";

    public static EngineConfig builtIn() {
        LinkedHashMap<String, String> options = new LinkedHashMap<>();
        options.put("MultiPV", "3");
        return new EngineConfig("象棋工作室 · 内置 Java", BUILTIN_PATH, "uci", options);
    }

    private static final long serialVersionUID = 1323134234;

    private String name;

    private String path;

    private String protocol;

    private LinkedHashMap<String, String> options;

    public EngineConfig(String name, String path, String protocol, LinkedHashMap<String, String> options) {
        this.name = name;
        this.path = path;
        this.protocol = protocol;
        this.options = options;
    }

    public LinkedHashMap<String, String> getOptions() {
        return options;
    }

    public void setOptions(LinkedHashMap<String, String> options) {
        this.options = options;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getProtocol() {
        return protocol;
    }

    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }
}
