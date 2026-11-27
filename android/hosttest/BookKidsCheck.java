import hsh.ou.zz.Board;
import hsh.ou.zz.ChineseMove;
import hsh.ou.zz.Notation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 真机验证用：把真机面板上显示的候选中文着法，换算成 UCI 并检查是否在库内 kids 里。
 * 用法：java -Dfile.encoding=UTF-8 BookKidsCheck <FEN> "<kids逗号分隔>" <候选文本文件(UTF-8，一行一个)>
 * 末行：BOOK_KIDS_DEVICE_OK hit=X/Y 或 BOOK_KIDS_DEVICE_BAD
 *
 * 为什么要从文件读：PowerShell 把中文当命令行参数传给 java 会乱码（实测 3/3 变问号），
 * 从 UTF-8 文件读可以绕开控制台代码页。
 */
public class BookKidsCheck {
    public static void main(String[] args) throws Exception {
        Board b = new Board();
        if (!b.fromFen(args[0])) { System.out.println("FEN_BAD"); System.exit(1); }
        java.util.Set<String> kids = new java.util.HashSet<>();
        for (String s : args[1].split(",")) kids.add(s.trim());

        java.util.List<String> lines = new java.util.ArrayList<>();
        int hit = 0, total = 0;
        for (String line : Files.readAllLines(Paths.get(args[2]), StandardCharsets.UTF_8)) {
            String text = line.trim();
            if (text.isEmpty()) continue;
            // 真机面板把最佳着法加了 ★ 前缀、行尾还有 "深0  —"，先只留前 4 个汉字再解析
            StringBuilder cjk = new StringBuilder();
            for (int i = 0; i < text.length() && cjk.length() < 4; i++) {
                char c = text.charAt(i);
                if (c >= 0x4E00 && c <= 0x9FFF) cjk.append(c);
            }
            text = cjk.length() >= 4 ? cjk.toString() : text;
            int mv = ChineseMove.find(b, text);
            String uci = mv > 0 ? Notation.packedToUci(mv) : "?";
            boolean in = kids.contains(uci);
            total++;
            if (in) hit++;
            lines.add(text + "\t" + uci + "\t" + (in ? "IN-BOOK" : "off-book"));
        }
        Files.write(Paths.get("out/kids-check.txt"), lines, StandardCharsets.UTF_8);
        boolean ok = total > 0 && hit * 2 >= total;
        System.out.println((ok ? "BOOK_KIDS_DEVICE_OK hit=" : "BOOK_KIDS_DEVICE_BAD hit=") + hit + "/" + total);
        if (!ok) System.exit(1);
    }
}
