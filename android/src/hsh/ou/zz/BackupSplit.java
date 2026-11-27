package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 备份文件拆分（纯逻辑，宿主机可测）。
 *
 * <p>「全部导出为备份文件」把多份棋谱用空行拼在一起；这里按 `#fen|` 开头切回多份，
 * 每份都是可以再导入的完整棋谱文本。
 */
public final class BackupSplit {

    private BackupSplit() {
    }

    /**
     * 找下一个可用序号：从 1 开始，第一个"不存在"的号就用它。
     *
     * <p>恢复时不能覆盖已有文件，也不能因为 1 号已存在就把这份丢掉——所以要能跳到 2、3…
     */
    public static int nextIndex(java.util.function.IntPredicate exists, int start) {
        int k = Math.max(1, start);
        while (exists.test(k)) k++;
        return k;
    }

    public static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        StringBuilder cur = new StringBuilder();
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            if (line.startsWith("#fen|") && cur.length() > 0) {
                String done = cur.toString().trim();
                if (!done.isEmpty()) out.add(done);
                cur.setLength(0);
            }
            if (line.trim().isEmpty() && cur.length() == 0) continue;
            if (cur.length() > 0) cur.append('\n');
            cur.append(line);
        }
        String last = cur.toString().trim();
        if (!last.isEmpty() && last.startsWith("#fen|")) out.add(last);
        return out;
    }
}
