package hsh.ou.zz;

/** Bundled ARM64 Pikafish releases and their matching evaluation networks. */
enum PikafishBuild {
    SEPTEMBER_25("2026-09-25", "libpikafish.so", "pikafish.nnue"),
    SEPTEMBER_06("2026-09-06", "libpikafish_20260906.so", "pikafish.nnue"),
    JANUARY_02("2026-01-02", "libpikafish_20260102.so", "pikafish-20260102.nnue");

    static final PikafishBuild DEFAULT = SEPTEMBER_25;
    final String version;
    final String library;
    final String network;

    PikafishBuild(String version, String library, String network) {
        this.version = version;
        this.library = library;
        this.network = network;
    }

    static PikafishBuild fromVersion(String version) {
        for (PikafishBuild build : values()) {
            if (build.version.equals(version)) return build;
        }
        return DEFAULT;
    }

    String label() { return "皮卡鱼 " + version; }
}
