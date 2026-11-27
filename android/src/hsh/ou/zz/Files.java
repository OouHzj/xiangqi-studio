package hsh.ou.zz;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import hsh.ou.zz.ios.Alert;
import hsh.ou.zz.ios.Haptics;
import hsh.ou.zz.ios.Kit;
import hsh.ou.zz.ios.Theme;

/** 本地棋谱：只读写应用自己的目录，格式 .hsh（首行起始 FEN，其后每行 id|parent|uci|着法|注释）。
 *  不含云盘、不含下载。 */
public final class Files {

    private Files() {}

    public static File dir(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File d = new File(base, "games");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void open(MainActivity a) {
        refresh(a);
    }

    /** 新的在前（最近保存/回放的棋谱通常就是用户要找的那份），同一时间再按名字。 */
    static int byTime(File x, File y) {
        if (x.isDirectory() != y.isDirectory()) return x.isDirectory() ? -1 : 1;
        int c = Long.compare(y.lastModified(), x.lastModified());
        return c != 0 ? c : x.getName().compareToIgnoreCase(y.getName());
    }

    /** 读文件数手数（棋谱都很小，几十 KB 顶天）；读不出来就按 0 显示，不让列表崩。 */
    static int pliesOf(File f) {
        try {
            byte[] buf = new byte[(int) Math.min(f.length(), 512 * 1024)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n <= 0) break;
                    off += n;
                }
                return FilesMeta.pliesFromText(new String(buf, 0, off, "UTF-8"));
            }
        } catch (Exception e) {
            Engine.tr("files: " + e);
            return 0;
        }
    }

    /** 往分组里加一行：点开按类型分派（棋谱 / PGN / 报告预览）。 */
    static void addRow(final MainActivity a, Kit.Group g, final File f) {
        String name = f.getName().toLowerCase(java.util.Locale.US);
        Kit.Row r = new Kit.Row(a, f.getName(), Kit.Row.CHEVRON, null);
        r.value(FilesMeta.rowFor(f.getName(), pliesOf(f), f.lastModified(), System.currentTimeMillis()));
        r.onClick(() -> {
            if (name.endsWith(".pgn")) loadPgn(a, f);
            else if (name.endsWith(".md")) previewText(a, f);
            else offer(a, f);
        });
        g.add(r);
    }

    private static final java.util.concurrent.ExecutorService archiveIo =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    static void runArchive(MainActivity a, java.util.concurrent.Callable<String> work) {
        a.toast("正在处理棋谱文件…");
        archiveIo.execute(() -> {
            String message;
            try {
                message = work.call();
            } catch (Exception e) {
                Engine.tr("files: " + e);
                message = "棋谱文件处理失败：" + e.getMessage();
            }
            String result = message;
            a.ui.post(() -> {
                if (!a.isFinishing() && !a.isDestroyed()) a.toast(result);
            });
        });
    }

    /** 备份保留棋谱原名和格式。文件完整写好后才出现在目录里。 */
    static void exportAll(MainActivity a, List<File> games) {
        if (games.isEmpty()) {
            a.toast("没有棋谱可导出");
            return;
        }
        File d = dir(a);
        List<File> snapshot = new ArrayList<>(games);
        runArchive(a, () -> {
            String stamp = new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(new java.util.Date());
            File out = GameArchive.backup(d, "全部棋谱-" + stamp + ".zip", snapshot);
            return "已导出 " + snapshot.size() + " 份到 " + out.getName();
        });
    }

    /** 从最新的 ZIP 或旧版纯文本备份恢复，遇到重名自动补序号。 */
    static void restoreBackup(MainActivity a) {
        File d = dir(a);
        File newest = null;
        File[] kids = d.listFiles();
        if (kids != null) {
            for (File f : kids) {
                String name = f.getName();
                if (!f.isFile() || !name.startsWith("全部棋谱-")
                        || (!name.endsWith(".zip") && !name.endsWith(".txt"))) continue;
                if (newest == null || byTime(f, newest) < 0) newest = f;
            }
        }
        if (newest == null) {
            a.toast("没有找到备份文件");
            return;
        }
        File backup = newest;
        a.dismissTop();
        runArchive(a, () -> {
            int count = GameArchive.restore(d, backup);
            return count > 0 ? "已恢复 " + count + " 份棋谱，可在棋谱文件中打开"
                    : "备份里没有可恢复的棋谱";
        });
    }

    static void refresh(final MainActivity a) {
        File d = dir(a);
        File[] kids = d.listFiles();
        List<File> files = new ArrayList<>();
        if (kids != null) {
            files.addAll(Arrays.asList(kids));
            java.util.Collections.sort(files, Files::byTime);
        }

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, (int) Theme.dp(a, 8f), 0, (int) Theme.dp(a, 8f));

        // 棋谱与报告分开列：文件一多，"哪份是棋谱、哪份是复盘报告"一眼能分清
        List<File> games = new ArrayList<>();
        List<File> reports = new ArrayList<>();
        for (File f : files) {
            String name = f.getName().toLowerCase(java.util.Locale.US);
            if (f.isDirectory()) continue;
            if (name.endsWith(".hsh") || name.endsWith(".pgn")) games.add(f);
            else if (name.endsWith(".md")) reports.add(f);
        }
        if (games.isEmpty() && reports.isEmpty()) {
            Kit.Group g0 = new Kit.Group(a, "本地棋谱", FilesMeta.emptyHint());
            Kit.Row r0 = new Kit.Row(a, "还没有棋谱，走几步后点下面的保存", Kit.Row.NONE, null).wrap();
            r0.value(null);
            g0.add(r0);
            body.addView(g0, lp(-1, -2));
        } else {
            if (!games.isEmpty()) {
                Kit.Group gg = new Kit.Group(a, "棋谱（" + games.size() + "）", null);
                for (File f : games) addRow(a, gg, f);
                // "全部导出"：把所有 .hsh 原文拼成一个备份文件（可用本 App 再导入）
                Kit.Row all = new Kit.Row(a, "全部导出为备份文件", Kit.Row.CHEVRON, null);
                all.value(games.size() + " 份");
                all.onClick(() -> exportAll(a, games));
                gg.add(all);
                body.addView(gg, lp(-1, -2));
            }
            if (!reports.isEmpty()) {
                Kit.Group gr = new Kit.Group(a, "复盘报告（" + reports.size() + "）", null);
                for (File f : reports) addRow(a, gr, f);
                body.addView(gr, lp(-1, -2));
            }
        }

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.addView(a.button("保存棋谱", () -> save(a)), lpw(-2, 0f));
        actions.addView(a.button("清理报告", a::purgeReports), lpw(-2, 0f));
        actions.addView(a.button("从备份恢复", () -> restoreBackup(a)), lpw(-2, 0f));
        actions.addView(a.button("导入 PGN", () -> a.importPgn()), lpw(-2, 0f));
        actions.addView(a.button("导出 PGN", () -> exportPgn(a)), lpw(-2, 0f));
        actions.addView(a.button("导入图片", () -> a.importImage()), lpw(-2, 0f));
        actions.addView(a.button("导出图片", () -> a.exportImage()), lpw(-2, 0f));
        Kit.Card card = new Kit.Card(a);
        card.addView(actions, new FrameLayout.LayoutParams(-1, (int) Theme.dp(a, 64f)));
        LinearLayout.LayoutParams cl = lp(-1, -2);
        cl.topMargin = (int) Theme.dp(a, 10f);
        cl.leftMargin = (int) Theme.dp(a, 16f);
        cl.rightMargin = (int) Theme.dp(a, 16f);
        body.addView(card, cl);

        ScrollView sv = new ScrollView(a);
        sv.addView(body, lp(-1, -2));
        a.showSheet("棋谱文件", sv);
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lpw(int w, float weight) {
        return new LinearLayout.LayoutParams(w, -2, weight);
    }

    static String size(long n) {
        if (n < 1024) return n + " B";
        if (n < 1024 * 1024) return String.format("%.1f KB", n / 1024f);
        return String.format("%.1f MB", n / 1048576f);
    }

    /** 纯文本预览（复盘报告 .md 用）。 */
    static void previewText(MainActivity a, File f) {
        hsh.ou.zz.ios.Sheet parent = a.current;
        archiveIo.execute(() -> {
            try {
                String text = readText(f, 2 * 1024 * 1024);
                a.ui.post(() -> {
                    if (a.current == parent && parent != null && parent.isShowing() && !a.isDestroyed()) {
                        showTextPreview(a, f.getName(), text);
                    }
                });
            } catch (java.io.IOException e) {
                a.ui.post(() -> {
                    if (!a.isDestroyed()) a.toast("读取报告失败：" + e.getMessage());
                });
            }
        });
    }

    private static void showTextPreview(MainActivity a, String name, String text) {
        android.widget.TextView tv = new android.widget.TextView(a);
        tv.setText(text);
        tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, Theme.FONT_FOOTNOTE);
        tv.setTextColor(Theme.label());
        int p = (int) Theme.dp(a, 14f);
        tv.setPadding(p, p, p, p);
        tv.setTextIsSelectable(true);
        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.addView(tv, new android.widget.LinearLayout.LayoutParams(-1, -2));
        a.showSheet(name, sc);
    }

    static void offer(final MainActivity a, final File f) {
        List<Alert.Action> acts = new ArrayList<>();
        acts.add(new Alert.Action("打开", () -> {
            load(a, f);
            a.dismissTop();   // 关掉动作菜单
            a.dismissTop();   // 再关掉棋谱列表，回到棋盘
        }));
        acts.add(new Alert.Action("重命名", () -> a.renameGame(f)));
        acts.add(Alert.destructive("删除", () -> {
            if (f.delete()) {
                a.toast("已删除 " + f.getName());
                refresh(a);
            }
        }));
        acts.add(Alert.cancel("取消", null));
        Alert.sheet(a, f.getName(), null, acts);
    }

    static void save(final MainActivity a) {
        final EditText name = new EditText(a);
        name.setHint("棋谱名称");
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, Theme.FONT_BODY);
        name.setText("棋谱" + (System.currentTimeMillis() / 1000 % 10000));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) Theme.dp(a, 14f);
        col.setPadding(pad, pad, pad, pad);
        col.addView(name, lp(-1, -2));
        col.addView(a.button("保存棋谱", () -> {
            String n = FileName.sanitize(name.getText().toString());
            String filename = n == null ? "棋谱.hsh" : n;
            File d = dir(a);
            String body = a.tree.export();
            a.dismissTop();
            runArchive(a, () -> "已保存 " + GameArchive.save(d, filename, body).getName());
        }), lp(-1, (int) Theme.dp(a, 48f)));
        Kit.Card card = new Kit.Card(a);
        card.addView(col, new FrameLayout.LayoutParams(-1, -2));
        a.showSheet("保存棋谱", card);
    }

    static void loadPgn(MainActivity a, File f) {
        try {
            importPgn(a, readRecord(f), f.getName());
        } catch (Exception e) {
            Engine.tr("files: " + e);
            a.toast("读取 PGN 失败: " + e);
        }
    }

    /**
     * 导入 PGN：着法支持两种写法——ICCS（`h2e2`）与中文记谱（`炮二平五`），逐着用 `Board.legal` 校验。
     * 遇到第一个无法解析/非法的着法就停下，并把"第几着、是什么"告诉用户，不静默截断。
     * 支持 [FEN] 起始局面；变着括号只保留主线。
     */
    static void importPgn(MainActivity a, String text, String name) {
        String fen = null;
        StringBuilder body = new StringBuilder();
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("[") && line.endsWith("]")) {
                int q1 = line.indexOf('"');
                int q2 = line.lastIndexOf('"');
                if (line.startsWith("[FEN") && q1 >= 0 && q2 > q1) {
                    fen = line.substring(q1 + 1, q2);
                }
                continue;
            }
            if (!line.isEmpty()) body.append(line).append(' ');
        }
        String moves = body.toString()
                .replaceAll("\\{[^}]*\\}", " ")
                .replaceAll("\\([^)]*\\)", " ")
                .replaceAll(";[^\\n]*", " ");
        GameTree staged = new GameTree();
        if (fen != null && !fen.trim().isEmpty()) {
            Board probe = new Board();
            String f = fen.trim();
            if (f.split("\\s+").length < 2) f = f + " w - - 0 1";
            if (!probe.fromFen(f)) {
                a.toast("PGN 的 FEN 无法解析");
                return;
            }
            System.arraycopy(probe.sq, 0, staged.board.sq, 0, 90);
            staged.board.redToMove = probe.redToMove;
            staged.syncRoot();
        }
        int played = 0;
        for (String t : moves.split("\\s+")) {
            // 兼容 "1.炮二平五" 这种没有空格的写法
            t = t.replaceFirst("^\\d+\\.+", "");
            if (t.isEmpty() || t.matches("\\d+\\.+") || t.equals("...") || t.equals("*")
                    || t.equals("1-0") || t.equals("0-1") || t.equals("1/2-1/2")
                    || t.startsWith("$") || t.startsWith(";")) {
                continue;
            }
            int packed = 0;
            if (t.matches("[a-i][0-9][a-i][0-9]")) {
                packed = Notation.uciToPacked(t);
            } else {
                packed = ChineseMove.find(staged.board, t);
            }
            if (packed > 0 && staged.play(packed)) {
                played++;
            } else {
                a.toast("第 " + (played + 1) + " 着非法：" + t);
                break;
            }
        }
        if (played == 0) {
            a.toast("没有识别到任何着法（支持 h2e2 这种 ICCS，或 炮二平五 这种中文记谱）");
            return;
        }
        staged.first();
        a.showGame(staged);
        a.dismissTop();
        a.toast("已导入 " + name + " · " + played + " 着（已回到起点，按「下一步」逐着回看）");
    }

    static void exportPgn(MainActivity a) {
        try {
            File out = GameArchive.save(dir(a), "PGN-" + (System.currentTimeMillis() / 1000) + ".pgn", toPgn(a));
            Haptics.notify(a);
            a.toast("已导出 " + out.getName());
        } catch (Exception e) {
            Engine.tr("files: " + e);
            a.toast("导出 PGN 失败: " + e);
        }
    }

    /** 当前路径导出成 PGN；起始局面不是标准开局时带 [FEN]。 */
    static String toPgn(MainActivity a) {
        GameTree.Node save = a.tree.cur;
        a.tree.first();
        String startFen = a.tree.board.fen();
        a.tree.gotoNode(save);
        List<String> moves = a.tree.uciPath();
        StringBuilder sb = new StringBuilder();
        sb.append("[Event \"象棋分析\"]\n");
        sb.append("[Site \"local\"]\n");
        sb.append("[Date \"").append(new java.text.SimpleDateFormat("yyyy.MM.dd",
                java.util.Locale.US).format(new java.util.Date())).append("\"]\n");
        sb.append("[Round \"-\"]\n[Red \"红方\"]\n[Black \"黑方\"]\n[Result \"*\"]\n");
        if (!startFen.equals(new Board().fen())) {
            sb.append("[FEN \"").append(startFen).append("\"]\n");
        }
        sb.append('\n');
        // 着法体交给纯函数 PgnBody（宿主机可测）：ICCS + 中文注释
        java.util.List<GameTree.Node> nodes = a.tree.path();
        java.util.List<String> cn = new java.util.ArrayList<>();
        for (GameTree.Node nd : nodes) cn.add(nd.san == null ? "" : nd.san);
        sb.append(PgnBody.of(moves, cn)).append('\n');
        return sb.toString();
    }


    static String readRecord(File file) throws java.io.IOException {
        return readText(file, 16 * 1024 * 1024);
    }

    private static String readText(File file, int limit) throws java.io.IOException {
        if (file.length() > limit) throw new java.io.IOException("文件超过 " + limit / 1024 / 1024 + " MiB");
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder content = new StringBuilder();
            char[] buffer = new char[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (content.length() + n > limit) throw new java.io.IOException("文件超过读取上限");
                content.append(buffer, 0, n);
            }
            return content.toString();
        }
    }

    /** 仅在棋谱至少有一步有效着法时替换当前局面。 */
    static void load(MainActivity a, File f) {
        try {
            int n = a.openGameText(readRecord(f));
            if (n == 0) {
                a.toast("这份棋谱里没有可用着法");
                return;
            }
            Haptics.notify(a);
            a.toast("已载入 " + f.getName() + "：" + n + " 步");
        } catch (Exception e) {
            Engine.tr("files: " + e);
            a.toast("读取失败: " + e);
        }
    }
}
