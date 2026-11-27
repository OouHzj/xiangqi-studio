package com.sojourners.chess.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectInputFilter;
import java.util.Set;

import com.sojourners.chess.board.ChessBoard;
import com.sojourners.chess.config.Properties;
import com.sojourners.chess.domain.engine.Engine;
import com.sojourners.chess.domain.engine.EngineConfig;
import com.sojourners.chess.domain.openbook.MoveRule;
import com.sojourners.chess.manual.ChessManual;
import com.sojourners.chess.model.ManualRecord;
import java.io.ObjectStreamClass;

/**
 * 读老配置文件时把类名翻译回来的那条流。
 *
 * <p>Java 原生序列化把类的全限定名写进字节里（见 {@code FrozenFormatProbeTest} 钉住的 9 个名字）。
 * 搬家之后老文件里的名字在本 classpath 上已经不存在，默认解析会抛
 * {@code ClassNotFoundException}；这里在读到类描述符的那一刻查 {@link FqnMap}，
 * 把整条描述符换成新类的。
 *
 * <p><b>为什么不是 {@code resolveClass}</b>：那是最直觉的落点，也是错的。实测
 * （{@code RemappingObjectInputStreamTest}）——在里面返回一个新类名的 Class 会被 JDK 拒绝：
 * {@code InvalidClassException: <新名>; local class name incompatible with stream class name "<老名>"}。
 * 它拿本地类的名字和<em>流里的</em>名字比，从子类改不掉。
 *
 * <p>换成替换描述符之后，名字、SUID、字段表都以本地新类为准，那条一致性检查自己就过了；
 * 字段是<b>按名字</b>对齐的，而搬家不动字段名，所以值能对上。
 * 这也意味着：{@link FqnMap} 只对"纯搬家"安全，改名任何字段都不在该类的保护范围内。
 */
public final class RemappingObjectInputStream extends ObjectInputStream {

    private final FqnMap fqnMap;

    public RemappingObjectInputStream(InputStream in, FqnMap fqnMap) throws IOException {
        super(in);
        this.fqnMap = fqnMap;
    }

    public enum Format {
        MANUAL(32 * 1024 * 1024, 512, Set.of(
                ChessManual.class, ManualRecord.class, String.class, Integer.class,
                Number.class, java.util.ArrayList.class, Object[].class)),
        CONFIG(4 * 1024 * 1024, 32, Set.of(
                Properties.class, Properties.ColorTheme.class, EngineConfig.class, ChessBoard.BoardSize.class,
                ChessBoard.BoardStyle.class, Engine.AnalysisModel.class, MoveRule.class,
                Enum.class, String.class, Number.class, Integer.class, Boolean.class, Double.class,
                java.util.ArrayList.class, java.util.LinkedHashMap.class, java.util.HashMap.class,
                Object[].class, java.util.Map.Entry[].class));

        final long maxBytes;
        final int maxDepth;
        final Set<Class<?>> classes;

        Format(long maxBytes, int maxDepth, Set<Class<?>> classes) {
            this.maxBytes = maxBytes;
            this.maxDepth = maxDepth;
            this.classes = classes;
        }

        ObjectInputFilter.Status check(ObjectInputFilter.FilterInfo info) {
            if (info.depth() > maxDepth || info.references() > 400_000
                    || info.arrayLength() > 100_000 || info.streamBytes() > maxBytes) {
                return ObjectInputFilter.Status.REJECTED;
            }
            Class<?> type = info.serialClass();
            if (type == null) return ObjectInputFilter.Status.UNDECIDED;
            return classes.contains(type) ? ObjectInputFilter.Status.ALLOWED : ObjectInputFilter.Status.REJECTED;
        }
    }

    public static <T> T read(java.io.File file, Format format, Class<T> root) throws IOException, ClassNotFoundException {
        try (var raw = new java.io.FileInputStream(file)) {
            if (raw.getChannel().size() > format.maxBytes) {
                throw new IOException("文件大小超过棋谱或配置读取上限");
            }
            try (var in = new RemappingObjectInputStream(raw, FqnMap.LEGACY)) {
                in.setObjectInputFilter(format::check);
                return root.cast(in.readObject());
            }
        }
    }

    @Override
    protected ObjectStreamClass readClassDescriptor()
            throws IOException, ClassNotFoundException {
        ObjectStreamClass desc = super.readClassDescriptor();
        String old = desc.getName();
        String mapped = fqnMap.map(old);
        if (mapped.equals(old)) {
            return desc;
        }
        try {
            return ObjectStreamClass.lookupAny(Class.forName(mapped, false, loader()));
        } catch (ClassNotFoundException e) {
            // 报错必须指向用户磁盘上那个真实的老名字，只报新名没法排查。
            throw (InvalidClassException) new InvalidClassException(old,
                    "配置里记的是 " + old + "，本版本已改名为 " + mapped + "，但新类也找不到")
                    .initCause(e);
        }
    }

    /**
     * 用上下文类加载器：{@code ObjectInputStream} 自己那个 {@code latestLoader()}
     * 是 java.io 包内方法，子类拿不到。
     */
    private ClassLoader loader() {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        return cl != null ? cl : RemappingObjectInputStream.class.getClassLoader();
    }
}
