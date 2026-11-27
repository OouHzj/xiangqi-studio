package hsh.ou.zz;

import java.util.ArrayList;
import java.util.List;

/**
 * 复盘报告的分节容器（纯逻辑，宿主机可测）。
 *
 * <p>报告越写越长（抬头 + 六节），手机上一屏放不下。这里不搞花哨的折叠控件，
 * 只负责"分节"与"先给摘要、再给全文"：默认展示前几节，用户点「展开全部」再拼完整文本。
 * 这样弹层首屏永远可读，复制出去的仍是完整报告。
 */
public final class ReportSections {

    /** 一节：标题 + 正文（正文可以为空，空节会被跳过）。 */
    public static final class Section {
        public final String title;
        public final String body;

        Section(String title, String body) {
            this.title = title;
            this.body = body;
        }
    }

    private final List<Section> sections = new ArrayList<>();

    public ReportSections add(String title, String body) {
        if (title == null || title.isEmpty()) return this;
        sections.add(new Section(title, body == null ? "" : body));
        return this;
    }

    public int size() {
        return sections.size();
    }

    public List<Section> sections() {
        return sections;
    }

    /** 前 n 节拼成文本（每节自带标题；正文为空就只出标题）。 */
    /** 折叠时告诉用户"还剩几节没显示"，别让人以为报告就这么短。 */
    public static String gapHint(int total, int shown) {
        int rest = total - shown;
        if (rest <= 0) return "";
        return "……另有 " + rest + " 节未显示（点「展开全部」看完整报告）";
    }

    /** 只保留标题里带某个词的节（例如"红"），用来"只看本方失误"。没有匹配就返回空。 */
    public ReportSections only(String keyword) {
        ReportSections out = new ReportSections();
        for (Section s : sections) {
            if (s.title != null && s.title.contains(keyword)) out.add(s.title, s.body);
        }
        return out;
    }

    public String briefText(String header, int n) {
        return build(header, Math.max(0, Math.min(n, sections.size())));
    }

    /** 全部节。 */
    public String fullText(String header) {
        return build(header, sections.size());
    }

    /**
     * 从"已经拼好的整段报告"切节：用空行分隔（正文内部只用单换行，所以切得准）。
     *
     * <p>这样调用方可以继续用最简单的 StringBuilder 拼文本，分节只是展示层的事。
     */
    public static ReportSections fromText(String text) {
        ReportSections rs = new ReportSections();
        if (text == null) return rs;
        String[] chunks = text.replace("\r\n", "\n").split("\n\n");
        for (String c : chunks) {
            String s = c.trim();
            if (s.isEmpty()) continue;
            int nl = s.indexOf('\n');
            if (nl < 0) rs.add(s, "");
            else rs.add(s.substring(0, nl).trim(), s.substring(nl + 1).trim());
        }
        return rs;
    }

    private String build(String header, int count) {
        StringBuilder sb = new StringBuilder();
        if (header != null && !header.isEmpty()) sb.append(header);
        for (int i = 0; i < count; i++) {
            Section s = sections.get(i);
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(s.title);
            if (!s.body.isEmpty()) sb.append("\n").append(s.body);
        }
        return sb.toString();
    }
}
