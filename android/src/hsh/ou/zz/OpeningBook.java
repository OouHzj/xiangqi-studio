package hsh.ou.zz;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 开局库：树形条目 id|parent|uci|中文着法|红胜率|红分数|局名。
 *  用着法路径（不是局面哈希）匹配，所以同一局面经不同次序到达时不会误配。 */
public final class OpeningBook {
    public static final int PICK_BEST = 0, PICK_RANDOM_BEST = 1, PICK_RANDOM = 2;

    public static final class Entry {
        public final int id;
        public final int parent;
        public final String uci;
        public final String name;
        public final float rate;
        public final float score;
        public int packed = -1;
        private boolean prefixOnly;

        Entry(int id, int parent, String uci, String name, float rate, float score) {
            this.id = id;
            this.parent = parent;
            this.uci = uci;
            this.name = name;
            this.rate = rate;
            this.score = score;
            this.packed = Notation.uciToPacked(uci);
        }
    }

    private final Map<Integer, List<Entry>> byParent = new HashMap<>();
    private final Map<Integer, Entry> byId = new HashMap<>();
    private String title = "标准开局库";
    private final Random rng = new Random(20260930L);

    /** 合并用户文件。父路径较短的行先进入树，同一层保持文件顺序。 */
    public static void withUserLines(OpeningBook book, List<String> lines) {
        if (book == null || lines == null) return;
        Map<Integer, List<String[]>> levels = new java.util.TreeMap<>();
        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String[] fields = line.split("\\|", 7);
            if (fields.length < 6) continue;
            String spec = fields[1].trim();
            fields[1] = spec;
            int depth = 0;
            if (spec.startsWith("p:") && spec.length() > 2) {
                depth = 1;
                for (int i = 2; i < spec.length(); i++) if (spec.charAt(i) == ',') depth++;
            }
            levels.computeIfAbsent(depth, ignored -> new ArrayList<>()).add(fields);
        }
        int nextId = 1000000 + book.size();
        Map<String, Integer> parents = new HashMap<>();
        parents.put("p:", 0);
        for (List<String[]> level : levels.values()) {
            for (String[] f : level) {
                float rate, score;
                try {
                    rate = Float.parseFloat(f[4].trim());
                    score = Float.parseFloat(f[5].trim());
                } catch (NumberFormatException invalid) { continue; }
                String spec = f[1];
                Integer parent = parents.get(spec);
                if (parent == null) {
                    if (spec.startsWith("p:")) {
                        parent = 0;
                        for (String token : spec.substring(2).split(",")) {
                            String move = token.trim();
                            if (move.isEmpty()) continue;
                            Entry step = book.find(parent, move);
                            if (step == null) {
                                while (book.byId.containsKey(nextId)) nextId++;
                                step = new Entry(nextId++, parent, move, "", 50f, 0f);
                                step.prefixOnly = true;
                                book.add(step);
                            }
                            parent = step.id;
                        }
                    } else {
                        try { parent = Integer.parseInt(spec); }
                        catch (NumberFormatException invalid) { continue; }
                        if (parent != 0 && !book.byId.containsKey(parent)) continue;
                    }
                    parents.put(spec, parent);
                }
                String uci = f[2].trim();
                Entry old = book.find(parent, uci);
                if (old == null) {
                    while (book.byId.containsKey(nextId)) nextId++;
                    book.add(new Entry(nextId++, parent, uci, simplifyName(f[3].trim()), rate, score));
                } else if (old.prefixOnly) {
                    // 后续文件有真实记录时，沿用中间节点的 id，保留下方的所有变化。
                    Entry real = new Entry(old.id, parent, uci, simplifyName(f[3].trim()), rate, score);
                    List<Entry> siblings = book.byParent.get(parent);
                    siblings.set(siblings.indexOf(old), real);
                    book.byId.put(real.id, real);
                }
            }
        }
    }

    /** Installed repertoire, with writable books retaining their existing precedence. */
    public static OpeningBook loadInstalled(Context context, File games) {
        OpeningBook book = load(context, "book/standard.book");
        mergeFile(book, new File(games, "user.book"));
        List<String> local = readFile(new File(games, "trained.book"));
        withUserLines(book, local);
        try {
            List<String> bundled = readLines(context.getAssets().open("book/trained.book"));
            if (!bundled.equals(local)) withUserLines(book, bundled);
        } catch (IOException e) {
            android.util.Log.w("OpeningBook", "Cannot read bundled repertoire", e);
        }
        return book;
    }

    private static void mergeFile(OpeningBook book, File file) {
        withUserLines(book, readFile(file));
    }

    private static List<String> readFile(File file) {
        if (file == null || !file.isFile()) return java.util.Collections.emptyList();
        try {
            return readLines(new FileInputStream(file));
        } catch (IOException e) {
            android.util.Log.w("OpeningBook", "Cannot read " + file.getName(), e);
            return java.util.Collections.emptyList();
        }
    }

    private static List<String> readLines(InputStream source) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(source, StandardCharsets.UTF_8))) {
            List<String> rows = new ArrayList<>();
            String line;
            while ((line = reader.readLine()) != null) rows.add(line);
            return rows;
        }
    }

    public static OpeningBook loadMerged(Context c, String assetPath, File... userFiles) {
        OpeningBook book = load(c, assetPath);
        if (userFiles == null) return book;
        for (File file : userFiles) mergeFile(book, file);
        return book;
    }

    public static OpeningBook load(Context c, String assetPath) {
        try {
            return parse(readLines(c.getAssets().open(assetPath)));
        } catch (IOException e) {
            android.util.Log.w("OpeningBook", "Cannot read " + assetPath, e);
            return new OpeningBook();
        }
    }

    /**
     * 从文本行解析开局库（不依赖 Android，宿主机可以直接单测）。
     * 格式：id|parent|uci|中文着法|红胜率%|红分数|局名，以 # 开头的行与空行忽略。
     */
    /**
     * 第 1249 轮：库文件里的中文着法存的是繁体（傌/俥/帥/車/馬/將/砲），
     * 真机上看着像「僊」这种怪字。装载时统一转成简体，界面只出现一套写法。
     */
    public static String simplifyName(String n) {
        if (n == null || n.isEmpty()) return n;
        StringBuilder sb = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            switch (c) {
                case '傌': sb.append('马'); break;
                case '俥': sb.append('车'); break;
                case '帥': sb.append('帅'); break;
                case '車': sb.append('车'); break;
                case '馬': sb.append('马'); break;
                case '將': sb.append('将'); break;
                case '砲': sb.append('炮'); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 胜率低于这个百分比就算"库内不推荐"（弱分支）。 */
    public static final float WEAK_RATE = 30f;

    /** 这一支是不是弱分支：库里写了但明显不好，界面要标出来，别让用户以为是推荐。 */
    public static boolean isWeak(float ratePercent) {
        return ratePercent < WEAK_RATE;
    }

    public static OpeningBook parse(java.util.List<String> lines) {
        OpeningBook book = new OpeningBook();
        if (lines == null) return book;
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            if (line.length() == 0 || line.charAt(0) == '#') continue;
            String[] f = line.split("\\|");
            if (f.length < 6) continue;
            try {
                Entry e = new Entry(Integer.parseInt(f[0].trim()),
                        Integer.parseInt(f[1].trim()),
                        f[2].trim(), simplifyName(f[3].trim()),
                        Float.parseFloat(f[4].trim()), Float.parseFloat(f[5].trim()));
                book.add(e);
            } catch (NumberFormatException ignored) { }
        }
        return book;
    }

    void add(Entry e) {   // 同包内允许合并用户库（第 556 轮）
        byId.put(e.id, e);
        List<Entry> kids = byParent.get(e.parent);
        if (kids == null) {
            kids = new ArrayList<>();
            byParent.put(e.parent, kids);
        }
        kids.add(e);
    }

    /** 薄节点数：有子节点但候选不足 minKids（第 607 轮，设置页展示用）。 */
    public int thinCount(int minKids) {
        int n = 0;
        for (Integer id : byId.keySet()) {
            int k = byParent.containsKey(id) ? byParent.get(id).size() : 0;
            if (k > 0 && k < minKids) n++;
        }
        return n;
    }

    /**
     * 薄节点明细：按"离根近的先列"给出「着法路径（N 变）」文本（第 656 轮）。
     * 用户在设置里看到「薄 10」时可以点开看是哪几处。
     */
    public java.util.List<String> thinList(int minKids, int limit) {
        final java.util.Map<Integer, Integer> depth = new java.util.HashMap<>();
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        queue.add(0);
        depth.put(0, 0);
        java.util.List<Integer> thin = new java.util.ArrayList<>();
        while (!queue.isEmpty()) {
            int id = queue.removeFirst();
            java.util.List<Entry> kids = at(id);
            int k = kids.size();
            if (k > 0 && k < minKids) thin.add(id);
            if (depth.get(id) >= 12) continue;          // 只看前 12 手，够用
            for (Entry e : kids) {
                if (!depth.containsKey(e.id)) { depth.put(e.id, depth.get(id) + 1); queue.add(e.id); }
            }
        }
        // 按深度、再按 id 排序，稳定可读
        thin.sort((a, b) -> {
            int da = depth.get(a), db = depth.get(b);
            return da != db ? Integer.compare(da, db) : Integer.compare(a, b);
        });
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int id : thin) {
            if (out.size() >= limit) break;
            StringBuilder path = new StringBuilder();
            int cur = id;
            while (cur != 0) {
                Entry e = byId.get(cur);
                if (e == null) break;
                if (path.length() > 0) path.insert(0, " ");
                path.insert(0, e.name);
                cur = e.parent;
            }
            out.add(path + "（" + at(id).size() + " 变）");
        }
        return out;
    }

    /** 沿"第一条候选"走，统计到多少手仍然 ≥minKids 个候选（第 618 轮，设置页展示）。 */
    public int walkDepth(String firstUci, int maxPlies, int minKids) {
        int depth = 0;
        Entry cur = null;
        for (Entry e : at(0)) {
            if (e.uci.equals(firstUci)) { cur = e; break; }
        }
        while (cur != null && depth < maxPlies) {
            java.util.List<Entry> kids = at(cur.id);
            if (kids.size() < minKids) break;
            depth++;
            cur = kids.get(0);
        }
        return depth;
    }

    /** 断点数（叶子）：库在这里终止。 */
    public int leafCount() {
        int n = 0;
        for (Integer id : byId.keySet()) {
            if (!byParent.containsKey(id) || byParent.get(id).isEmpty()) n++;
        }
        return n;
    }

    public int size() { return byId.size(); }

    public String title() { return title; }

    public OpeningBook title(String t) { title = t; return this; }

    /** 全部条目（拍平），给审计/统计用。 */
    public java.util.List<Entry> allEntries() {
        java.util.List<Entry> out = new java.util.ArrayList<>();
        for (java.util.List<Entry> bucket : byParent.values()) out.addAll(bucket);
        return out;
    }

    /**
     * 从某个节点往下追主变（每次取胜率最高的子节点），最多 {@code maxPlies} 手。
     *
     * <p>库面板里用来显示"这一步之后库推荐怎么走"，避免用户点完一手就看不到后续。
     */
    public List<Entry> mainLine(int startNode, int maxPlies) {
        List<Entry> out = new ArrayList<>();
        int node = startNode;
        for (int i = 0; i < maxPlies; i++) {
            List<Entry> kids = byParent.get(node);
            if (kids == null || kids.isEmpty()) break;
            Entry best = null;
            for (Entry e : kids) {
                if (best == null || e.rate > best.rate) best = e;
            }
            if (best == null) break;
            out.add(best);
            node = best.id;
        }
        return out;
    }

    public List<Entry> at(int nodeId) {
        List<Entry> k = byParent.get(nodeId);
        return k == null ? new ArrayList<Entry>() : k;
    }

    /** 沿路径下探，返回最深命中的节点 id（0 = 只有根）。 */
    public int descend(List<String> uciPath, List<String> matched) {
        int node = 0;
        if (matched != null) matched.clear();
        for (String u : uciPath) {
            Entry hit = find(node, u);
            if (hit == null) return node;
            if (matched != null) matched.add(hit.name);
            node = hit.id;
        }
        return node;
    }

    public int depthOf(int nodeId) {
        int d = 0;
        Entry e = byId.get(nodeId);
        while (e != null) {
            d++;
            e = byId.get(e.parent);
        }
        return d;
    }

    /** 按筛选策略从候选里挑一步；返回 null 表示脱谱。 */
    /** 在这个节点的候选里找某一手（用来标记"引擎首选"）；找不到返回 null。 */
    public Entry find(int nodeId, String uci) {
        if (uci == null) return null;
        List<Entry> kids = byParent.get(nodeId);
        if (kids == null) return null;
        for (Entry e : kids) {
            if (uci.equals(e.uci)) return e;
        }
        return null;
    }

    public Entry choose(int nodeId, int strategy, Board at) {
        List<Entry> kids = at(nodeId);
        List<Entry> legal = new ArrayList<>();
        for (Entry e : kids) {
            if (e.packed > 0 && at.legal(e.packed)) legal.add(e);
        }
        if (legal.isEmpty()) return null;
        if (strategy == PICK_RANDOM) return legal.get(rng.nextInt(legal.size()));
        float best = -1e9f;
        for (Entry e : legal) best = Math.max(best, e.score);
        List<Entry> top = new ArrayList<>();
        for (Entry e : legal) if (Math.abs(e.score - best) < 0.005f) top.add(e);
        if (strategy == PICK_RANDOM_BEST) return top.get(rng.nextInt(top.size()));
        Entry pick = top.get(0);
        for (Entry e : top) if (e.rate > pick.rate) pick = e;
        return pick;
    }
}
