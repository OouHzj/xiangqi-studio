package hsh.ou.zz;

/**
 * 棋谱文件名规则（纯逻辑，宿主机可测）。
 *
 * <p>重命名时用户可能输入空白、路径分隔符、或者忘写 `.hsh`。这里统一处理：
 * 去掉路径分隔符与控制字符、裁掉首尾空白、补扩展名、长度上限 48；处理后为空返回 null。
 */
public final class FileName {

    private FileName() {
    }

    public static String sanitize(String raw) {
        if (raw == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' || c == '"'
                    || c == '<' || c == '>' || c == '|' || c < 0x20) {
                continue;
            }
            sb.append(c);
        }
        String s = sb.toString().trim();
        while (s.startsWith(".")) s = s.substring(1).trim();   // 别让名字变成隐藏文件
        if (s.isEmpty()) return null;
        boolean hasSuffix = s.toLowerCase(java.util.Locale.US).endsWith(".hsh");
        String suffix = hasSuffix ? s.substring(s.length() - 4) : ".hsh";
        String stem = hasSuffix ? s.substring(0, s.length() - 4) : s;
        if (stem.length() > 44) stem = stem.substring(0, 44).trim();
        return stem + suffix;
    }

    /** 展示用：去掉扩展名。 */
    public static String pretty(String name) {
        if (name == null) return "";
        return name.toLowerCase(java.util.Locale.US).endsWith(".hsh")
                ? name.substring(0, name.length() - 4) : name;
    }
}
