package hsh.ou.zz;

import java.util.List;

/**
 * PGN 着法体的拼装（纯逻辑，宿主机可测）。
 *
 * <p>格式：`1. h2e2 {炮二平五} b7e7 {砲2平5} *`——ICCS 在前保证工具可解析，
 * 中文注释在后保证人能看懂。`*` 是 PGN 里"对局未终局"的写法。
 */
public final class PgnBody {

    private PgnBody() {
    }

    /**
     * @param uci 从根到当前的 ICCS 着法（如 {@code h2e2}）
     * @param cn  与 {@code uci} 一一对应的中文着法；可为 null 或更短（缺的就不写注释）
     */
    public static String of(List<String> uci, List<String> cn) {
        StringBuilder sb = new StringBuilder();
        if (uci != null) {
            int n = 1;
            for (int i = 0; i < uci.size(); i++) {
                if (i % 2 == 0) sb.append(n++).append(". ");
                sb.append(uci.get(i));
                String c = cn != null && i < cn.size() ? cn.get(i) : null;
                if (c != null && !c.isEmpty()) sb.append(" {").append(c).append('}');
                sb.append(' ');
            }
        }
        sb.append('*');
        return sb.toString();
    }
}
