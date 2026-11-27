import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * ⑥「清单 ↔ 代码」交叉检查（宿主机，不需要真机）。
 *
 * 断言（读 android/AndroidManifest.xml + android/src 下所有 .java）：
 *   1. 不声明 INTERNET 权限（本应用"无联网"是设计约束，OS 层面拒绝 socket）；
 *   2. 不声明 debuggable=true；
 *   3. 每条 uses-permission 都能在代码里找到**对应调用点**（关键词表见下）；
 *   4. 每个 activity/service/receiver 的 android:name 都能找到对应 .java 文件；
 *   5. 每个组件都显式写了 android:exported（Android 12+ 硬要求，漏写会装不上）；
 *   6. allowBackup 必须是 false（防"备份带出数据"）。
 *
 * 末行：MANIFEST_CODE_SYNC_OK 或 FAILURES n
 */
public class ManifestCodeSyncTest {

    static int fails;

    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS " : "FAIL ") + name + (cond ? "" : "  " + detail));
        if (!cond) fails++;
    }

    /** 权限 → 代码里应出现的关键词（任一命中即可）。 */
    static String[] keywordsFor(String perm) {
        switch (perm) {
            case "android.permission.SYSTEM_ALERT_WINDOW":
                return new String[]{"TYPE_APPLICATION_OVERLAY", "canDrawOverlays"};
            case "android.permission.FOREGROUND_SERVICE":
                return new String[]{"startForeground", "FOREGROUND_SERVICE"};
            case "android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION":
                return new String[]{"mediaProjection", "MediaProjection"};
            case "android.permission.VIBRATE":
                return new String[]{"Vibrator", "vibrate("};
            default:
                return new String[]{perm};
        }
    }

    public static void main(String[] args) throws IOException {
        Path root = Paths.get(args.length > 0 ? args[0] : ".").toAbsolutePath();
        Path man = root.resolve("android/AndroidManifest.xml");
        Path srcDir = root.resolve("android/src");

        check("manifest-exists", Files.isRegularFile(man), man.toString());
        check("src-dir-exists", Files.isDirectory(srcDir), srcDir.toString());
        if (!Files.isRegularFile(man) || !Files.isDirectory(srcDir)) {
            System.out.println("FAILURES " + fails);
            System.exit(1);
        }

        String xml = new String(Files.readAllBytes(man), StandardCharsets.UTF_8);

        StringBuilder code = new StringBuilder();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> s = Files.walk(srcDir)) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(files::add);
        }
        for (Path p : files) code.append(new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).append('\n');
        String all = code.toString();

        check("no-internet-permission", !xml.contains("android.permission.INTERNET"),
                "清单里声明了 INTERNET（本应用设计为无联网）");
        check("not-debuggable", !xml.matches("(?s).*android:debuggable\\s*=\\s*\"true\".*"),
                "清单里 debuggable=true");
        check("allow-backup-false", xml.matches("(?s).*android:allowBackup\\s*=\\s*\"false\".*"),
                "没有 allowBackup=false");

        // 3) 权限 ↔ 调用点
        Matcher pm = Pattern.compile("uses-permission\\s+android:name=\"([^\"]+)\"").matcher(xml);
        int perms = 0, permMiss = 0;
        while (pm.find()) {
            perms++;
            String perm = pm.group(1);
            boolean hit = false;
            for (String k : keywordsFor(perm)) if (all.contains(k)) { hit = true; break; }
            if (!hit) {
                permMiss++;
                System.out.println("  PERM-NO-CODE " + perm);
            }
        }
        check("permissions-have-code", permMiss == 0, "缺调用点的权限 " + permMiss + " 个（共 " + perms + "）");

        // 4) 组件 ↔ 源文件
        Matcher cm = Pattern.compile("(activity|service|receiver)\\s+android:name=\"([^\"]+)\"").matcher(xml);
        int comps = 0, compMiss = 0, noExported = 0;
        while (cm.find()) {
            comps++;
            String fq = cm.group(2).trim();
            if (fq.startsWith(".")) fq = "hsh.ou.zz" + fq;
            String rel = "android/src/" + fq.replace('.', '/') + ".java";
            if (!Files.isRegularFile(root.resolve(rel))) {
                compMiss++;
                System.out.println("  COMP-NO-FILE " + fq + " → " + rel);
            }
            // exported：取该组件标签内是否有 android:exported
            int at = xml.indexOf("android:name=\"" + cm.group(2) + "\"");
            int close = xml.indexOf('>', at);
            String tag = at < 0 || close < 0 ? "" : xml.substring(at, close);
            if (!tag.contains("android:exported")) noExported++;
            if (fq.equals("hsh.ou.zz.MainActivity") || fq.equals("hsh.ou.zz.connect.ProbeReceiver")) {
                check("protect-" + fq, tag.contains("android:permission=\"android.permission.DUMP\""),
                        "诊断入口缺少 DUMP 权限");
            }
        }
        check("components-have-java", compMiss == 0, "找不到源文件的组件 " + compMiss + " 个（共 " + comps + "）");
        check("components-exported-explicit", noExported == 0, "缺 android:exported 的组件 " + noExported + " 个");

        System.out.println("  统计：权限 " + perms + " 条、组件 " + comps + " 个、源码 " + files.size() + " 个 .java");
        System.out.println(fails == 0 ? "MANIFEST_CODE_SYNC_OK" : ("FAILURES " + fails));
        if (fails != 0) System.exit(1);
    }
}
