package com.sojourners.chess.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * spec §5 要求 core 零 UI 依赖、且不依赖任何 legacy 包。本工程不拆 Maven 模块
 * （spec §2 非目标），所以这条边界由本测试在每次 verify 时强制，而不是由编译器强制。
 */
class CoreDependencyGuardTest {

    private static final String CORE = "com.sojourners.chess.core.";

    /** core 里允许出现的命名空间：JDK 与 core 自身。其余一律越界。 */
    private static final List<String> ALLOWED_PREFIXES = List.of("java.", "javax.", "jdk.", "sun.");

    /**
     * 明确点名的禁用前缀。放在 ALLOWED 之前判，好让失败信息说清"违反的是哪一条"
     * 而不是笼统的"非 JDK 类型"。
     */
    private static final List<String> FORBIDDEN = List.of(
            "javafx.", "java.awt.", "javax.swing.", "org.sqlite.", "com.microsoft.onnxruntime.",
            "net.java.dev.jna.", "com.sojourners.chess.");

    @Test
    void coreClassesDependOnNothingButJdkAndThemselves() throws Exception {
        List<Class<?>> classes = loadCoreClasses();
        assertTrue(classes.size() >= 12,
                "core 类数量异常（只找到 " + classes.size() + " 个），守卫可能没扫到东西");

        List<String> violations = new ArrayList<>();
        for (Class<?> c : classes) {
            boolean isSeam = c.getName().startsWith(CORE + "legacy.");
            check(c.getSuperclass(), c, isSeam, violations);
            for (Class<?> i : c.getInterfaces()) {
                check(i, c, isSeam, violations);
            }
            for (Field f : c.getDeclaredFields()) {
                check(f.getType(), c, isSeam, violations);
            }
            for (Method m : c.getDeclaredMethods()) {
                check(m.getReturnType(), c, isSeam, violations);
                for (Class<?> a : m.getParameterTypes()) {
                    check(a, c, isSeam, violations);
                }
            }
        }
        if (!violations.isEmpty()) {
            fail("core 越界依赖:\n  " + String.join("\n  ", violations));
        }
    }

    /**
     * 一个从没红过的守卫等于没有守卫。这里不靠"临时往生产类里塞个 javafx 字段"来验证
     * （那会真的破坏生产代码），而是直接把被禁类型喂给判定函数，留下永久回归。
     */
    @Test
    void classifierItselfRejectsUiLegacyAndThirdPartyTypes() {
        Class<?> owner = com.sojourners.chess.core.model.Position.class;

        assertRejects(javafx.geometry.Point2D.class, owner, false, "javafx");
        assertRejects(java.awt.Rectangle.class, owner, false, "java.awt");
        assertRejects(com.sojourners.chess.util.XiangqiUtils.class, owner, false, "legacy");
        assertRejects(org.junit.jupiter.api.Test.class, owner, false, "未点名的第三方");
        // JNA 的实际包名是 com.sun.jna，前缀表里点名的 net.java.dev.jna 抓不到它，
        // 靠的就是"既非 JDK 也非 core"那条兜底。
        assertRejects(com.sun.jna.platform.win32.User32.class, owner, false, "JNA");

        assertAccepts(com.sojourners.chess.util.XiangqiUtils.class,
                com.sojourners.chess.core.legacy.LegacyBoard.class, true, "接缝包应被豁免");
        assertAccepts(com.sojourners.chess.core.model.Square.class, owner, false, "core 内部引用");
        assertAccepts(int[].class, owner, false, "原始类型数组");
        assertAccepts(void.class, owner, false, "void");
        assertAccepts(char.class, owner, false, "char");
        assertAccepts(String.class, owner, false, "java.lang");
        assertAccepts(java.util.List.class, owner, false, "java.util");
    }

    private static void assertRejects(Class<?> type, Class<?> owner, boolean isSeam, String why) {
        List<String> out = new ArrayList<>();
        check(type, owner, isSeam, out);
        assertTrue(!out.isEmpty(), "守卫没拦住 " + why + " 类型 " + type.getName());
    }

    private static void assertAccepts(Class<?> type, Class<?> owner, boolean isSeam, String why) {
        List<String> out = new ArrayList<>();
        check(type, owner, isSeam, out);
        assertTrue(out.isEmpty(), why + " 不该被拦，却被报成: " + out);
    }

    private static void check(Class<?> type, Class<?> owner, boolean isSeam, List<String> out) {
        if (type == null) {
            return;
        }
        Class<?> element = type.componentType();
        while (element != null) {
            type = element;
            element = element.componentType();
        }
        String name = type.getName();
        if (type.isPrimitive() || type == void.class) {
            return;                                   // 原始类型的 getName() 没有包前缀
        }
        if (name.startsWith(CORE)) {
            return;
        }
        if (isSeam && name.startsWith("com.sojourners.chess.")) {
            return;                                   // LegacyBoard 就是被设计来碰 legacy 的
        }
        for (String bad : FORBIDDEN) {
            if (name.startsWith(bad)) {
                out.add(owner.getName() + " -> " + name + "  (命中禁用前缀 " + bad + ")");
                return;
            }
        }
        for (String ok : ALLOWED_PREFIXES) {
            if (name.startsWith(ok)) {
                return;
            }
        }
        out.add(owner.getName() + " -> " + name + "  (既非 JDK 也非 core，属未预期的第三方依赖)");
    }

    /** 从 classpath 上的 target/classes 目录扫出 core 包的 .class，不触发静态初始化。 */
    private static List<Class<?>> loadCoreClasses()
            throws IOException, URISyntaxException, ClassNotFoundException {
        Path root = Path.of(com.sojourners.chess.core.model.Position.class
                .getProtectionDomain().getCodeSource().getLocation().toURI());
        List<Class<?>> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> classFiles = files
                    .filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().endsWith(".class"))
                    .toList();
            for (Path f : classFiles) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                rel = rel.substring(0, rel.length() - ".class".length());
                if (rel.contains("$")) {
                    continue;                          // 嵌套类：外层签名已覆盖其存在
                }
                String name = rel.replace('/', '.');
                if (!name.startsWith(CORE) || name.equals("module-info")) {
                    continue;
                }
                out.add(Class.forName(name, false, CoreDependencyGuardTest.class.getClassLoader()));
            }
        }
        return out;
    }
}
