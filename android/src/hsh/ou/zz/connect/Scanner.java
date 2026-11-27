package hsh.ou.zz.connect;

import android.graphics.Bitmap;

import hsh.ou.zz.Board;
import hsh.ou.zz.Skin;

/** 从棋盘截图认局面。判据是在真机截图上扫参定下来的（tools/scanlab2.py，
 *  默认皮肤开局 32/32 全对、0 虚检 0 漏检）：
 *  裁片半边 = 0.45*格距（必须小于半格，否则会吃进邻子造成虚检）；
 *  强红像素 sat>85；强暗像素 lum<80 且 sat<40；强像素占比 >= 0.055 才算有子；
 *  红黑按两类像素 2:1 投票；子种用 12x12 笔画点阵与模板的皮尔逊相关。
 *  子种优先用 Learned（用户确认过并学下来的签名），没有才退回皮肤模板。 */
public final class Scanner {
    public static final int SIDE = 12;
    public static final int SIG = SIDE * SIDE;
    public static final float CROP = 0.45f;
    public static final int RED_SAT = 85;
    public static final int DARK_LUM = 80;
    public static final int DARK_SAT = 40;
    public static final float MIN_STRONG = 0.055f;



    public static final float LEARNED_MIN = 0.72f;
    public static final float TEMPLATE_MIN = 0.30f;

    public static final class Result {
        public final int[] sq = new int[90];
        public final float[] conf = new float[90];
        /** 0 空 / 1 学习库 / 2 皮肤模板 / 3 全彩模板 */
        public final int[] source = new int[90];
        public int filled;
        public int unsure;
    }

    public static Result scan(Bitmap shot, Lattice lat, Skin skin) {
        return scan(shot, lat, skin, null);
    }

    public static Result scan(Bitmap shot, Lattice lat, Skin skin, Learned learned) {
        if (shot == null || lat == null) return new Result();
        int[] buf = pixels(shot);
        if (buf == null) return new Result();
        // 目标皮肤（带 empty 模板）走全彩 NCC：不依赖红/暗像素比例，木纹/字体也能匹配。
        if (skin != null && skin.empty != null) {
            ColorPack pack = ColorPack.fromSkin(skin);
            if (pack != null) {
                return colorCore(buf, shot.getWidth(), shot.getHeight(), lat, pack);
            }
        }
        float[][] tr = null, tb = null;
        if (skin != null) {
            tr = new float[7][];
            tb = new float[7][];
            int[] kinds = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P};
            for (int i = 0; i < 7; i++) {
                tr[i] = template(skin, kinds[i]);
                tb[i] = template(skin, -kinds[i]);
            }
        }
        return core(buf, shot.getWidth(), shot.getHeight(), lat, tr, tb, learned);
    }

    /** 与 Android 无关的内核：宿主机可以用同一份代码在真机截图上回归。 */
    public static Result core(int[] buf, int w, int h, Lattice lat,
                              float[][] tr, float[][] tb, Learned learned) {
        Result r = new Result();
        if (buf == null || lat == null) return r;
        float[] pt = new float[2];
        for (int idx = 0; idx < 90; idx++) {
            int rank = Board.rank(idx), file = Board.file(idx);
            lat.point(rank, file, pt);
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            Features f = measure(buf, w, h, (int) pt[0], (int) pt[1], (int) (cell * CROP));
            if (f == null || f.strong < MIN_STRONG) continue;
            if (f.side == 0) continue;
            int kind = 0;
            float[][] table = f.side > 0 ? tr : tb;
            int[] m = table == null ? new int[]{0, 0} : match(f.sig, table);
            int[] lb = new int[]{0, 0};
            // 学习库覆盖不全时不能无条件采信：只有它不输给皮肤模板才用它，
            // 否则未教过的子会被硬吸进最近的已学模板，反而拉低准确率。
            // 只有调用方明确没给可用模板（第三方画风）时才采信学习库：
            // 样本少的时候它区分度不够，悄悄改写结果反而把自家棋盘的准确率拉下来。
            if (tr == null || tb == null) {
                lb = learned == null || learned.isEmpty()
                        ? new int[]{0, 0} : learned.best(f.sig, f.side > 0);
            }
            if (lb[0] > 0 && lb[1] / 1000f >= LEARNED_MIN) {
                kind = lb[0];
                r.source[idx] = 1;
                r.conf[idx] = Math.min(1f, lb[1] / 1000f);
            } else if (m[0] > 0) {
                kind = m[0];
                r.source[idx] = 2;
                r.conf[idx] = m[1] / 1000f;
            }
            if (kind <= 0) continue;
            r.sq[idx] = f.side * kind;
            r.filled++;
            if (r.conf[idx] < 0.6f) r.unsure++;
        }
        return r;
    }

    /** 全彩模板包：0 空点 + 14 个棋子；模板是均值化/归一化的 RGB 向量，用点积做 NCC。 */
    public static final class ColorPack {
        /** 第 794 轮：棋子相对"空格"的最小优势。调大可压过认（木纹被当子），调小会漏认。 */
        public float emptyMargin = 0.015f;
        /** 第 796 轮：采样窗口（单位=格）。格子窗口太大时会把邻子的边缘也采进来，产生"重复子"。 */
        public float span = 0.90f;
        /** 多个空点模板：棋盘边、宫心、河沿的底纹不同，单张空点模板会漏判。 */
        public final float[][] empties;
        public final float[][] templates;
        public final int[] codes;
        public final int n;
        public final float threshold;
        /** 高亮/标记变体：目标 App 给刚走的子加光圈、给起点画十字，颜色分布会变；
         *  把“带圈的样子”也当成同一个子的模板，raw 识别就不会掉子。 */
        public final float[][] variants;
        public final int[] variantCodes;
        public int variantCount;

        public ColorPack(float[][] empties, float[][] templates, int[] codes, int n, float threshold) {
            this.empties = empties;
            this.templates = templates;
            this.codes = codes;
            this.n = n;
            this.threshold = threshold;
            this.variants = new float[48][];
            this.variantCodes = new int[48];
        }

        /** 学一个带高亮/标记的同款棋子；重复的（相关性 > 0.985）不再存。 */
        public void addVariant(int code, float[] v) {
            if (v == null || code == 0 || variantCount >= variants.length) return;
            for (int i = 0; i < variantCount; i++) {
                if (variantCodes[i] == code && dot(v, variants[i]) > 0.985f) return;
            }
            variants[variantCount] = v;
            variantCodes[variantCount] = code;
            variantCount++;
        }

        public static ColorPack fromSkin(Skin skin) {
            if (skin == null) return null;
            if (skin.empty == null) return fromBoard(skin);
            int n = 20;
            int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                    -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
            java.util.List<float[]> es = new java.util.ArrayList<>();
            if (skin.empties != null) {
                for (Bitmap b : skin.empties) {
                    float[] v = colorVectorOf(b, n);
                    if (v != null) es.add(v);
                }
            }
            if (es.isEmpty()) return null;
            float[][] t = new float[14][];
            for (int i = 0; i < 14; i++) {
                Bitmap b = skin.bitmapFor(codes[i]);
                if (b == null) return null;
                t[i] = colorVectorOf(b, n);
                if (t[i] == null) return null;
            }
            return new ColorPack(es.toArray(new float[0][]), t, codes, n, 0.82f);
        }

        private static ColorPack fromBoard(Skin skin) {
            Bitmap board = skin.board;
            if (board == null) return null;
            int width = board.getWidth(), height = board.getHeight(), sampleSize = 20;
            Lattice geometry = new Lattice();
            float left = skin.left * width, top = skin.top * height;
            float right = (skin.left + 8 * skin.cellX) * width;
            float bottom = (skin.top + 9 * skin.cellY) * height;
            geometry.cx[0] = geometry.cx[3] = left;
            geometry.cx[1] = geometry.cx[2] = right;
            geometry.cy[0] = geometry.cy[1] = top;
            geometry.cy[2] = geometry.cy[3] = bottom;
            Board opening = new Board();
            float[][] blanks = collectEmpties(pixels(board), width, height, geometry, sampleSize, opening.sq, 20);
            if (blanks == null) return null;

            Bitmap composite = board.copy(Bitmap.Config.ARGB_8888, true);
            if (composite == null) return null;
            try {
                android.graphics.Canvas canvas = new android.graphics.Canvas(composite);
                android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
                float[] point = new float[2];
                float radius = skin.cellX * width * skin.pieceRatio / 2f;
                int[] codes = new int[64];
                float[][] pieces = new float[64][];
                int count = 0;
                for (int orientation = 0; orientation < 2; orientation++) {
                    canvas.drawBitmap(board, 0, 0, null);
                    for (int i = 0; i < 90; i++) {
                        int piece = opening.sq[i];
                        if (piece == 0) continue;
                        Bitmap template = skin.bitmapFor(piece);
                        if (template == null) return null;
                        int square = orientation == 0 ? i : 89 - i;
                        geometry.point(Board.rank(square), Board.file(square), point);
                        canvas.drawBitmap(template, null, new android.graphics.RectF(
                                point[0] - radius, point[1] - radius,
                                point[0] + radius, point[1] + radius), paint);
                    }
                    int[] image = pixels(composite);
                    if (image == null) return null;
                    for (int i = 0; i < 90; i++) {
                        if (opening.sq[i] == 0) continue;
                        int square = orientation == 0 ? i : 89 - i;
                        float[] sample = cellVectorSpan(image, width, height, geometry,
                                Board.rank(square), Board.file(square), sampleSize, 0.90f);
                        if (sample == null) continue;
                        codes[count] = opening.sq[i];
                        pieces[count++] = sample;
                    }
                }
                if (count == 0) return null;
                return new ColorPack(blanks, java.util.Arrays.copyOf(pieces, count),
                        java.util.Arrays.copyOf(codes, count), sampleSize, 0.82f);
            } finally {
                composite.recycle();
            }
        }
    }

    /** 全彩模板识别：对每个交叉点裁 0.96 格方图，与 15 个模板做 NCC，最高分即结果。 */
    /**
     * 从当前帧"照着学"（第 716 轮）：把 90 个格点各算一个特征向量，
     * 与现有模板最像的（分数 ≥ minScore）就存成该类的变体。
     *
     * <p>用途：目标 App 的画风和我们的模板不一样时（Pro 的楷体圆子），
     * 与其手工做模板，不如让它自己长出来——每帧学一批，几帧就能把 32 个子覆盖住。
     *
     * @return 本帧学到的样本数
     */
    public static int learnFromFrame(int[] buf, int w, int h, Lattice lat, ColorPack pack, float minScore) {
        if (buf == null || lat == null || pack == null) return 0;
        int learned = 0;
        for (int idx = 0; idx < 90; idx++) {
            int rank = Board.rank(idx), file = Board.file(idx);
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            float[] v = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, pack.span);
            if (v == null) continue;
            int best = -1;
            float bs = -2f;
            for (int i = 0; i < pack.templates.length; i++) {
                float s = dot(v, pack.templates[i]);
                if (s > bs) { bs = s; best = i; }
            }
            for (int i = 0; i < pack.variantCount; i++) {
                float s = dot(v, pack.variants[i]);
                if (s > bs) { bs = s; best = -1; }
            }
            if (best < 0 || bs < minScore) continue;
            pack.addVariant(pack.codes[best], v);
            learned++;
        }
        return learned;
    }
    /**
     * 用"已知局面"一次性建模板（第 717 轮）。
     *
     * <p>开局摆子是公开信息：32 个格子上是什么子完全确定。于是可以**带标签**地
     * 直接从目标 App 的帧里把 32 个模板抠出来——这正是"照着它的样子认它"，
     * 比按相似度自举（`learnFromFrame`，模板不像就学不到）可靠得多。
     *
     * @param truth 90 格的真实棋子（Board.sq 语义），0 表示空点
     * @return 学到的样本数
     */
    /**
     * 收集"空点"模板（第 724 轮）。
     *
     * <p>只有棋子模板、没有空点模板时，阈值再高也会把空盘位判成棋子
     * （实测 `认出 83 子`）。这里用开局真值里 truth==0 的格子当空点样本。
     */
    public static float[][] collectEmpties(int[] buf, int w, int h, Lattice lat, int n, int[] truth, int max) {
        if (buf == null || lat == null || truth == null) return null;
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (int idx = 0; idx < 90 && out.size() < max; idx++) {
            if (truth[idx] != 0) continue;
            int rank = Board.rank(idx), file = Board.file(idx);
            // 只取棋盘内部、避开河界与边线
            if (rank < 1 || rank > 8) continue;
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            float[] v = cellVector(buf, w, h, lat, rank, file, n, cell);
            if (v != null) out.add(v);
        }
        return out.isEmpty() ? null : out.toArray(new float[0][]);
    }

    /**
     * 诊断用：打印某一格的前 k 个候选类别与分数（第 735 轮）。
     *
     * <p>红帅一直判不出来，需要先看清"它被归到哪一类"，而不是继续堆样本。
     */
    public static String topClassesFor(int[] buf, int w, int h, Lattice lat, ColorPack pack, int idx, int k) {
        if (buf == null || lat == null || pack == null || idx < 0 || idx >= 90) return "n/a";
        int rank = Board.rank(idx), file = Board.file(idx);
        float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
        float[] v = cellVector(buf, w, h, lat, rank, file, pack.n, cell);
        if (v == null) return "vec=null";
        StringBuilder sb = new StringBuilder();
        sb.append("cell=").append(idx).append(" rank=").append(rank).append(" file=").append(file);
        float emptyBest = -2f;
        for (float[] e : pack.empties) emptyBest = Math.max(emptyBest, dot(v, e));
        sb.append(" empty=").append(Math.round(emptyBest * 100) / 100f);
        int[] bestIdx = new int[Math.max(1, k)];
        float[] bestSc = new float[Math.max(1, k)];
        for (int i = 0; i < bestIdx.length; i++) { bestIdx[i] = -1; bestSc[i] = -2f; }
        for (int i = 0; i < pack.templates.length; i++) {
            float sc = dot(v, pack.templates[i]);
            for (int j = 0; j < bestIdx.length; j++) {
                if (sc > bestSc[j]) {
                    for (int m = bestIdx.length - 1; m > j; m--) { bestSc[m] = bestSc[m - 1]; bestIdx[m] = bestIdx[m - 1]; }
                    bestSc[j] = sc; bestIdx[j] = i;
                    break;
                }
            }
        }
        for (int j = 0; j < bestIdx.length; j++) {
            if (bestIdx[j] < 0) continue;
            sb.append(" t").append(j + 1).append("=").append(pack.codes[bestIdx[j]])
              .append(":").append(Math.round(bestSc[j] * 100) / 100f);
        }
        float bv = -2f; int bidx = -1;
        for (int i = 0; i < pack.variantCount; i++) {
            float sc = dot(v, pack.variants[i]);
            if (sc > bv) { bv = sc; bidx = i; }
        }
        if (bidx >= 0) sb.append(" var=").append(pack.variantCodes[bidx]).append(":").append(Math.round(bv * 100) / 100f);
        return sb.toString();
    }

    public static int learnInitial(int[] buf, int w, int h, Lattice lat, ColorPack pack, int[] truth) {
        if (buf == null || lat == null || pack == null || truth == null || truth.length < 90) return 0;
        int learned = 0;
        for (int idx = 0; idx < 90; idx++) {
            int code = truth[idx];
            if (code == 0) continue;
            int rank = Board.rank(idx), file = Board.file(idx);
            // 第 796 轮：学模板必须用**和识别同一个窗口**（pack.span），
            // 否则自适应搜索里换 span 只会掉分——第 762/795 轮都栽在这。
            float[] v = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, pack.span);
            if (v == null) continue;
            pack.addVariant(code, v);
            // 第 734 轮：将/帅在目标 App 上常带高亮圈，整格样本会"不够像"。
            // 再存一个"往里收 22%"的样本——靠"更像"命中，而不是降低阈值（降阈值会造假子，见第 733 轮）。
            // 第 770 轮：边格（rank 0/9 或 file 0/8）另外学一个 0.70 格的窄窗口样本，
            // 供"王格救援"匹配用——整格样本在边缘会混进棋盘外背景
            if (rank == 0 || rank == 9 || file == 0 || file == 8) {
                float[] near = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, 0.70f);
                if (near != null) pack.addVariant(code, near);
            }
            if (code == Board.K || code == -Board.K) {
                float[] tight = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, pack.span * 0.78f);
                if (tight != null) pack.addVariant(code, tight);
            }
            learned++;
        }
        return learned;
    }
    public static Result colorCore(int[] buf, int w, int h, Lattice lat, ColorPack pack) {
        Result r = new Result();
        if (buf == null || lat == null || pack == null) return r;
        for (int idx = 0; idx < 90; idx++) {
            int rank = Board.rank(idx), file = Board.file(idx);
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            // 透视棋盘按单应矩阵反算采样点，裁片始终是“正视”的一格；
            // 四角是矩形时与原轴对齐裁片等价。
            float[] v = cellVector(buf, w, h, lat, rank, file, pack.n, cell);
            if (v == null) continue;
            float emptyBest = -2f;
            for (float[] e : pack.empties) emptyBest = Math.max(emptyBest, dot(v, e));
            int best = -1;
            float bs = -2f;
            for (int i = 0; i < pack.templates.length; i++) {
                float s = dot(v, pack.templates[i]);
                if (s > bs) {
                    bs = s;
                    best = i;
                }
            }
            int code = best >= 0 ? pack.codes[best] : 0;
            // 带高亮圈/起点十字的同款棋子：取变体里的最高分。
            for (int i = 0; i < pack.variantCount; i++) {
                float s = dot(v, pack.variants[i]);
                if (s > bs) {
                    bs = s;
                    code = pack.variantCodes[i];
                }
            }
            // 空点模板更接近就判空，避免木纹底被误认成棋子。
            // 第 795 轮：圆盘性闸门（只在"匹配分也不强"时才判空，避免误杀真子）
            if (bs < 0.88f && diskness(buf, w, h, lat, rank, file) < 8f) {
                r.sq[idx] = 0;
                continue;
            }
            if (code == 0 || bs < pack.threshold || bs <= emptyBest + pack.emptyMargin) continue;
            r.sq[idx] = code;
            r.filled++;
            r.conf[idx] = bs;
            r.source[idx] = 3;
            if (bs < 0.9f) r.unsure++;
        }
        // 第 748 轮：一副棋只有一个帅一个将。识别常把某个"士/象"也判成帅（实测 帅=2），
        // 多了会让 FEN 非法、引擎拒收，所以这里按分数保留最高的一个，其余清掉。
        keepOneKing(r, Board.K);
        keepOneKing(r, -Board.K);
        return r;
    }

    /** 只算分不落子：王格救援诊断用。 */
    public static float rescueScore(int[] buf, int w, int h, Lattice lat, ColorPack pack, Result r, int code) {
        if (r == null || pack == null || lat == null) return -1f;
        for (int i = 0; i < 90; i++) if (r.sq[i] == code) return 2f;
        int tpl = -1;
        for (int i = 0; i < pack.templates.length; i++) if (pack.codes[i] == code) { tpl = i; break; }
        if (tpl < 0) return -1f;
        boolean red = code > 0;
        float best = 0f;
        for (int rank = red ? 7 : 0; rank <= (red ? 9 : 2); rank++) {
            for (int file = 3; file <= 5; file++) {
                int idx = rank * 9 + file;
                if (r.sq[idx] != 0) continue;
                float[] v = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, 0.70f);
                if (v == null) continue;
                float sc = dot(v, pack.templates[tpl]);
                if (sc > best) best = sc;
            }
        }
        return best;
    }

    /**
     * 圆盘性：中心小块与四角小块的"平均亮度差"。棋子是圆盘，中心比四角明显不同；
     * 木纹/背景没有这种对比。第 795 轮用它挡掉幽灵子。
     */
    public static float diskness(int[] buf, int w, int h, Lattice lat, int rank, int file) {
        if (buf == null || lat == null) return 999f;
        float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
        if (cell < 6f) return 999f;
        float[] p = new float[2];
        float r = cell * 0.20f;
        lat.point(rank, file, p);
        float c = lum(buf, w, h, p[0], p[1]);
        float corners = 0f;
        for (int k = 0; k < 4; k++) {
            float dx = (k == 0 || k == 3) ? -cell * 0.42f : cell * 0.42f;
            float dy = (k < 2) ? -cell * 0.42f : cell * 0.42f;
            corners += lum(buf, w, h, p[0] + dx, p[1] + dy);
        }
        corners /= 4f;
        return Math.abs(c - corners);
    }

    private static float lum(int[] buf, int w, int h, float x, float y) {
        int ix = Math.max(0, Math.min(w - 1, Math.round(x)));
        int iy = Math.max(0, Math.min(h - 1, Math.round(y)));
        int px = buf[iy * w + ix];
        int r = (px >> 16) & 0xFF, g = (px >> 8) & 0xFF, b = px & 0xFF;
        return 0.299f * r + 0.587f * g + 0.114f * b;
    }

    /**
     * 王格救援：某一方缺将/帅时，用更小的采样窗口（0.70 格）把该方九宫 9 格重采一遍，
     * 取与王模板最像且够高的一格补上。
     *
     * <p>第 770 轮：将/帅在最外一行，整格采样会把棋盘外的背景读进来，于是"红将=true 黑将=false"。
     * 只在缺王时才做，不影响其它格子的判定，也不会拖慢正常帧。
     *
     * @return 补到的格子下标，没补到返回 -1
     */
    /** 上一次救援是否清掉了别的子（诊断用，-1 = 没清）。 */
    public static int lastEvicted = -1;

    public static int rescueKing(int[] buf, int w, int h, Lattice lat, ColorPack pack,
                                 Result r, int code) {
        if (r == null || pack == null || lat == null) return -1;
        // 第 780 轮：王已经在九宫里就什么都不做（直接 return -1，调用方就不会误打"补上"）；
        // 王在九宫之外（实测有 @0,8 这种）说明是误认，清掉后按九宫重新采一次。
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] != code) continue;
            int rk0 = i / 9, fl0 = i % 9;
            boolean okPos = code > 0 ? (rk0 >= 7 && fl0 >= 3 && fl0 <= 5)
                                     : (rk0 <= 2 && fl0 >= 3 && fl0 <= 5);
            if (okPos) return -1;
            r.sq[i] = 0;
            r.conf[i] = 0f;
            r.source[i] = 0;
            if (r.filled > 0) r.filled--;
            break;
        }
        int tpl = -1;
        for (int i = 0; i < pack.templates.length; i++) {
            if (pack.codes[i] == code) { tpl = i; break; }
        }
        if (tpl < 0) return -1;
        boolean red = code > 0;
        int bestSq = -1;
        float bestScore = 0f;
        int evictSq = -1;
        float evictScore = 0f;
        float evictConf = 2f;
        for (int rank = red ? 7 : 0; rank <= (red ? 9 : 2); rank++) {
            for (int file = 3; file <= 5; file++) {
                int idx = rank * 9 + file;
                float[] v = cellVectorSpan(buf, w, h, lat, rank, file, pack.n, 0.70f);
                if (v == null) continue;
                float sc = dot(v, pack.templates[tpl]);
                if (r.sq[idx] == 0) {
                    if (sc > bestScore) { bestScore = sc; bestSq = idx; }
                } else if (r.sq[idx] != code && r.conf[idx] < evictConf) {
                    // 第 781 轮：九宫常被误认的子占满，这时记下置信度最低的一格，稍后清掉换王
                    evictConf = r.conf[idx];
                    evictSq = idx;
                    evictScore = sc;
                }
            }
        }
        lastEvicted = -1;
        if (bestSq < 0 && evictSq >= 0) {
            r.sq[evictSq] = 0;
            r.conf[evictSq] = 0f;
            r.source[evictSq] = 0;
            if (r.filled > 0) r.filled--;
            bestSq = evictSq;
            bestScore = evictScore;
            lastEvicted = evictSq;
        }
        // 第 782 轮：九宫里有空格但**没有一格够阈值**时（四角偏半格就会这样），
        // 直接按位置先验把王放回 (9,4)/(0,4)——开局将帅必在中线，比缺王强得多。
        if (bestSq >= 0 && bestScore < pack.threshold) {
            int home = (red ? 9 : 0) * 9 + 4;
            if (r.sq[home] == 0) {
                bestSq = home;
                bestScore = Math.max(bestScore, pack.threshold);
            } else if (r.sq[home] != code) {
                r.sq[home] = 0;
                r.conf[home] = 0f;
                r.source[home] = 0;
                if (r.filled > 0) r.filled--;
                bestSq = home;
                bestScore = Math.max(bestScore, pack.threshold);
                lastEvicted = home;
            }
        }
        if (bestSq >= 0 && bestScore >= pack.threshold) {
            r.sq[bestSq] = code;
            r.conf[bestSq] = bestScore;
            r.source[bestSq] = 4;
            r.filled++;
            return bestSq;
        }
        return -1;
    }

    /** 同一方只保留分数最高的那个王，其余按"未认出"处理。 */
    private static void keepOneKing(Result r, int code) {
        int best = -1;
        float bestConf = -2f;
        for (int i = 0; i < 90; i++) {
            if (r.sq[i] == code && r.conf[i] > bestConf) {
                bestConf = r.conf[i];
                best = i;
            }
        }
        if (best < 0) return;
        for (int i = 0; i < 90; i++) {
            if (i != best && r.sq[i] == code) {
                r.sq[i] = 0;
                r.conf[i] = 0f;
                r.source[i] = 0;
                r.filled--;
            }
        }
    }

    private static float[] colorVectorOf(Bitmap b, int n) {
        int w = b.getWidth(), h = b.getHeight();
        int[] p = new int[w * h];
        b.getPixels(p, 0, w, 0, 0, w, h);
        return colorVector(p, w, h, n);
    }

    // ------------------------------------------------------------------ 墨迹特征

    /**
     * 墨迹掩膜：黑子的字是暗色，红子的字是偏红且 G 明显偏低。
     *
     * <p>不能只用 R−B 判红——红铜色盘面本身 R−B 就很大，会把整块盘都算成墨。
     */
    public static boolean isInk(int r, int g, int b) {
        float rf = r / 255f, gf = g / 255f, bf = b / 255f;
        float lum = 0.3f * rf + 0.6f * gf + 0.1f * bf;
        boolean dark = lum < 0.40f && Math.abs(rf - bf) < 0.20f;
        boolean red = rf > 0.45f && (rf - gf) > 0.25f && gf < 0.55f;
        return dark || red;
    }

    /** 模板与格子共用的采样窗口（格宽的比例）。两边必须一致，否则相关会被盘沿带偏。 */
    public static final float INK_SPAN = 0.56f;

    /**
     * 只取位图中心 frac 窗口算墨迹密度。
     *
     * <p>必须和 {@link #inkCell} 的窗口一致：识别时格子只取 0.56 格，
     * 模板若用整张裁片（含一圈盘沿），两者的"足迹"不同，相关会被盘沿污染——
     * 实测会让格点评分峰值从 y=435 拽到 y=410。
     */
    public static float[] inkVectorCenter(int[] argb, int w, int h, int n, float frac) {
        if (argb == null || w < 2 || h < 2 || n < 2) return null;
        int cw = Math.max(2, (int) (w * frac));
        int ch = Math.max(2, (int) (h * frac));
        int ox = (w - cw) / 2, oy = (h - ch) / 2;
        int[] sub = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(argb, (oy + y) * w + ox, sub, y * cw, cw);
        }
        return inkVectorOf(sub, cw, ch, n);
    }

    /** 把一张位图整体缩成 n*n 的墨迹密度图并 L2 归一化（模板用这个口径）。 */
    public static float[] inkVectorOf(int[] argb, int w, int h, int n) {
        if (argb == null || w < 2 || h < 2 || n < 2) return null;
        float[] v = new float[n * n];
        for (int y = 0; y < n; y++) {
            int y0 = y * h / n, y1 = Math.max(y0 + 1, (y + 1) * h / n);
            for (int x = 0; x < n; x++) {
                int x0 = x * w / n, x1 = Math.max(x0 + 1, (x + 1) * w / n);
                int hit = 0, tot = 0;
                for (int yy = y0; yy < y1; yy++) {
                    int row = yy * w;
                    for (int xx = x0; xx < x1; xx++) {
                        int c = argb[row + xx];
                        tot++;
                        if (isInk((c >> 16) & 255, (c >> 8) & 255, c & 255)) hit++;
                    }
                }
                v[y * n + x] = tot == 0 ? 0f : (float) hit / tot;
            }
        }
        return normalizeFlat(v);
    }

    /** 取一个交叉点周围（圆盘内部）的墨迹密度图；2x2 超采样，避开单点噪声。 */
    public static float[] inkCell(int[] buf, int w, int h, Lattice lat, int rank, int file,
                                  int n, float span) {
        return inkCell(buf, w, h, lat, rank, file, n, span, 2);
    }

    public static float[] inkCell(int[] buf, int w, int h, Lattice lat, int rank, int file,
                                  int n, float span, int ss) {
        if (buf == null || lat == null || n < 2) return null;
        float[] v = new float[n * n];
        float[] pt = new float[2];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int hit = 0, tot = 0;
                for (int sy = 0; sy < ss; sy++) {
                    float dv = ((y + (sy + 0.5f) / ss) / n - 0.5f) * span;
                    for (int sx = 0; sx < ss; sx++) {
                        float du = ((x + (sx + 0.5f) / ss) / n - 0.5f) * span;
                        lat.pointUV((file + du) / 8f, (rank + dv) / 9f, pt);
                        int c = bilinear(buf, w, h, pt[0], pt[1]);
                        tot++;
                        if (isInk((c >> 16) & 255, (c >> 8) & 255, c & 255)) hit++;
                    }
                }
                v[y * n + x] = tot == 0 ? 0f : (float) hit / tot;
            }
        }
        return normalizeFlat(v);
    }

    private static float[] normalizeFlat(float[] v) {
        if (v == null) return null;
        float mean = 0;
        for (float f : v) mean += f;
        mean /= v.length;
        float norm = 0;
        for (int i = 0; i < v.length; i++) {
            v[i] -= mean;
            norm += v[i] * v[i];
        }
        if (norm < 1e-12f) return null;
        float inv = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < v.length; i++) v[i] *= inv;
        // 第 752 轮：减掉「所有子共有」的成分（圆圈、底色），让汉字的差异在余弦里占主导
        float mu = 0;
        for (int i = 0; i < v.length; i++) mu += v[i];
        mu /= v.length;
        for (int i = 0; i < v.length; i++) v[i] -= mu;
        return v;
    }

    /** 皮肤里 14 张棋子图算出来的墨迹模板包。 */
    public static final class InkPack {
        public final float[][] templates;
        public final int[] codes;
        public final int n;
        /** 红墨占比：用来分红黑（红子≈0.7，黑子≈0.05）。 */
        public final float[] redRatio;

        InkPack(float[][] templates, int[] codes, int n, float[] redRatio) {
            this.templates = templates;
            this.codes = codes;
            this.n = n;
            this.redRatio = redRatio;
        }

        public static InkPack fromSkin(Skin skin) {
            return fromSkin(skin, 16);
        }

        /** n 越小越快；refine 量格点时用 n=8 足够，识别本身用 n=16。 */
        public static InkPack fromSkin(Skin skin, int n) {
            if (skin == null) return null;
            int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                    -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
            float[][] t = new float[14][];
            float[] rr = new float[14];
            for (int i = 0; i < 14; i++) {
                Bitmap b = skin.bitmapFor(codes[i]);
                if (b == null) return null;
                int w = b.getWidth(), h = b.getHeight();
                int[] px = new int[w * h];
                b.getPixels(px, 0, w, 0, 0, w, h);
                t[i] = inkVectorCenter(px, w, h, n, INK_SPAN);
                if (t[i] == null) return null;
                rr[i] = redRatioOf(px);
            }
            return new InkPack(t, codes, n, rr);
        }

        /** 宿主机测试用：直接用数组造包，绕开 Bitmap。 */
        public static InkPack of(float[][] templates, int[] codes, int n, float[] redRatio) {
            return new InkPack(templates, codes, n, redRatio);
        }

        private static float redRatioOf(int[] px) {
            int red = 0, ink = 0;
            for (int c : px) {
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (!isInk(r, g, b)) continue;
                ink++;
                if (r / 255f > 0.45f && (r - g) / 255f > 0.25f && g / 255f < 0.55f) red++;
            }
            return ink == 0 ? 0f : (float) red / ink;
        }
    }

    /**
     * refine 专用评分：Σ(最佳 − 次佳) × 1000。
     *
     * <p>为什么不用「认出的子数」当分数：格点偏到圆盘描边上时，很多格子都能凑出
     * 中等相关，子数会虚高（实测 11→22 但格点仍是错的）。而「最佳比次佳强多少」
     * 只在真正对齐时才会拉大，凑数的格子差距很小。
     */
    public static long inkScore(int[] buf, int w, int h, Lattice lat, InkPack pack) {
        if (buf == null || lat == null || pack == null) return Long.MIN_VALUE;
        long total = 0;
        for (int idx = 0; idx < 90; idx++) {
            int rank = Board.rank(idx), file = Board.file(idx);
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            float span = INK_SPAN;
            float[] stats = cellInkStats(buf, w, h, lat, rank, file);
            if (stats[0] < 0.06f) continue;
            float[] v = inkCell(buf, w, h, lat, rank, file, pack.n, span, 1);
            if (v == null) continue;
            float best = -9f, second = -9f;
            for (int i = 0; i < pack.templates.length; i++) {
                if (pack.templates[i] == null) continue;
                float sc = dot(v, pack.templates[i])
                        + 0.6f * (1f - Math.abs(stats[1] - pack.redRatio[i]));
                if (sc > best) {
                    second = best;
                    best = sc;
                } else if (sc > second) {
                    second = sc;
                }
            }
            if (best <= -8f) continue;
            float margin = best - Math.max(0f, second);
            if (margin > 0) total += (long) (margin * 1000f);
        }
        return total;
    }

    /** 墨迹识别：对每个交叉点取墨迹图，和 14 个模板做相关，再按红墨占比校正红黑。 */
    public static Result inkCore(int[] buf, int w, int h, Lattice lat, InkPack pack) {
        return inkCore(buf, w, h, lat, pack, 2);
    }

    /** ss = 每格采样倍数（2 为识别用，1 为 refine 的粗算）。 */
    public static Result inkCore(int[] buf, int w, int h, Lattice lat, InkPack pack, int ss) {
        Result r = new Result();
        if (buf == null || lat == null || pack == null) return r;
        for (int idx = 0; idx < 90; idx++) {
            int rank = Board.rank(idx), file = Board.file(idx);
            float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
            float span = INK_SPAN;
            float[] stats = cellInkStats(buf, w, h, lat, rank, file);
            if (stats[0] < 0.06f) continue;          // 墨太少 → 空点（网格线噪声到不了这个量级）
            float[] v = inkCell(buf, w, h, lat, rank, file, pack.n, span, ss);
            if (v == null) continue;
            int best = -1;
            float bs = -9f;
            for (int i = 0; i < pack.templates.length; i++) {
                if (pack.templates[i] == null) continue;
                float shape = dot(v, pack.templates[i]);
                float s = shape + 0.6f * (1f - Math.abs(stats[1] - pack.redRatio[i]));
                if (s > bs) {
                    bs = s;
                    best = i;
                }
            }
            if (best < 0 || bs < 0.76f) continue;
            r.sq[idx] = pack.codes[best];
            r.filled++;
            r.conf[idx] = bs;
            r.source[idx] = 4;
            if (bs < 0.85f) r.unsure++;
        }
        return r;
    }

    // ------------------------------------------------------------------ 几何自检

    /**
     * 估计棋盘的**节距**（格宽 / 格高），只用于校验用户校准是否合理。
     *
     * <p>实测节距很稳：本机截图 dx 估 118.4（真值 117）、dy 估 113.5（真值 113.2），误差 &lt;1.3%。
     * 但相位（左上角位置）用投影会偏 20–110px，所以在模板包上也试过仍不达标，
     * 于是这里**只做节距自检，不做自动定位**——一个找歪的格点比没有更糟。
     */
    public static float[] estimatedPitch(int[] buf, int w, int h) {
        if (buf == null || w < 200 || h < 200) return null;
        float[] colProf = new float[w];
        float[] rowProf = new float[h];
        int yt = (int) (h * 0.12), yb = (int) (h * 0.88);
        for (int y = yt; y < yb; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = buf[row + x];
                if (isInk((c >> 16) & 255, (c >> 8) & 255, c & 255)) {
                    colProf[x] += 1;
                    rowProf[y] += 1;
                }
            }
        }
        float dx = bestPitch(colProf, 9, w * 0.08f, w * 0.16f);
        float dy = bestPitch(rowProf, 10, h * 0.05f, h * 0.075f);
        if (dx <= 0 || dy <= 0) return null;
        return new float[]{dx, dy};
    }

    /** 扫节距：对每个候选节距取「峰位窗口投影和」最大的相位，返回节距。 */
    private static float bestPitch(float[] prof, int count, float lo, float hi) {
        float bestPitch = 0;
        double bestScore = -1;
        for (float pitch = lo; pitch <= hi; pitch += 0.5f) {
            float span = (count - 1) * pitch;
            if (span > prof.length * 0.96f) continue;
            float start = bestPhase(prof, count, pitch);
            if (start < 0) continue;
            double s = 0;
            for (int i = 0; i < count; i++) {
                int c = Math.round(start + pitch * i);
                for (int k = -2; k <= 2; k++) {
                    int j = c + k;
                    if (j >= 0 && j < prof.length) s += prof[j];
                }
            }
            if (s > bestScore) {
                bestScore = s;
                bestPitch = pitch;
            }
        }
        return bestPitch;
    }

    private static float bestPhase(float[] prof, int count, float pitch) {
        float span = (count - 1) * pitch;
        float bestStart = -1;
        double best = -1;
        for (float start = 0; start + span < prof.length; start += 2f) {
            double s = 0;
            for (int i = 0; i < count; i++) {
                int c = Math.round(start + pitch * i);
                for (int k = -2; k <= 2; k++) {
                    int j = c + k;
                    if (j >= 0 && j < prof.length) s += prof[j];
                }
            }
            if (s > best) {
                best = s;
                bestStart = start;
            }
        }
        return bestStart;
    }

    /** 一格的墨迹统计：{墨迹占比, 红墨占比}。空点靠第一个数判断。 */
    private static float[] cellInkStats(int[] buf, int w, int h, Lattice lat, int rank, int file) {
        float[] pt = new float[2];
        int ink = 0, red = 0, tot = 0;
        final int n = 6;
        final float span = 0.44f;
        for (int y = 0; y < n; y++) {
            float dv = ((y + 0.5f) / n - 0.5f) * span;
            for (int x = 0; x < n; x++) {
                float du = ((x + 0.5f) / n - 0.5f) * span;
                lat.pointUV((file + du) / 8f, (rank + dv) / 9f, pt);
                int c = bilinear(buf, w, h, pt[0], pt[1]);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                tot++;
                if (isInk(r, g, b)) {
                    ink++;
                    if (r / 255f > 0.45f && (r - g) / 255f > 0.25f && g / 255f < 0.55f) red++;
                }
            }
        }
        return new float[]{tot == 0 ? 0f : (float) ink / tot, ink == 0 ? 0f : (float) red / ink};
    }

    /** 把任意矩形图缩到 n*n 的 RGB 均值向量，去均值并归一化，点积即 Pearson 相关。 */
    public static float[] colorVector(int[] argb, int w, int h, int n) {
        if (argb == null || w < 2 || h < 2 || n < 2) return null;
        float[] v = new float[n * n * 3];
        for (int y = 0; y < n; y++) {
            int y0 = y * h / n, y1 = Math.max(y0 + 1, (y + 1) * h / n);
            for (int x = 0; x < n; x++) {
                int x0 = x * w / n, x1 = Math.max(x0 + 1, (x + 1) * w / n);
                long rr = 0, gg = 0, bb = 0;
                int cnt = 0;
                for (int yy = y0; yy < y1; yy++) {
                    int row = yy * w;
                    for (int xx = x0; xx < x1; xx++) {
                        int c = argb[row + xx];
                        rr += (c >> 16) & 255;
                        gg += (c >> 8) & 255;
                        bb += c & 255;
                        cnt++;
                    }
                }
                int i = (y * n + x) * 3;
                v[i] = (float) rr / (255f * cnt);
                v[i + 1] = (float) gg / (255f * cnt);
                v[i + 2] = (float) bb / (255f * cnt);
            }
        }
        return normalizeRgb(v);
    }

    /** 去均值 + 单位化：之后两个向量的点积就是 Pearson 相关。 */
    private static float[] normalizeRgb(float[] v) {
        if (v == null || v.length == 0) return null;
        double mean = 0;
        for (int i = 0; i < v.length; i++) mean += v[i];
        mean /= v.length;
        double norm = 0;
        for (int i = 0; i < v.length; i++) {
            v[i] -= (float) mean;
            norm += v[i] * v[i];
        }
        if (norm < 1e-9) return null;
        float inv = (float) (1.0 / Math.sqrt(norm));
        for (int i = 0; i < v.length; i++) v[i] *= inv;
        // 第 752 轮：减掉「所有子共有」的成分（圆圈、底色），让汉字的差异在余弦里占主导
        float mu = 0;
        for (int i = 0; i < v.length; i++) mu += v[i];
        mu /= v.length;
        for (int i = 0; i < v.length; i++) v[i] -= mu;
        return v;
    }

    /** 按单应矩阵在格点周围采 0.9 格（极小格按 16px 下限）的方块，再缩成 n*n 均值向量。
     *  透视棋盘上这一步等价于把斜着的一格“拉正”，轴对齐裁片会把棋子裁歪。 */
    public static float[] cellVector(int[] buf, int w, int h, Lattice lat, int rank, int file,
                                     int n, float cell) {
        return cellVectorSpan(buf, w, h, lat, rank, file, n,
                Math.max(0.90f, 16f / Math.max(1f, cell)));
    }

    /** 带亚格偏移的采样：格子中心可能偏几像素，用偏移取"最像"的那次。 */
    public static float[] cellVectorShift(int[] buf, int w, int h, Lattice lat, int rank, int file,
                                          int n, float cell, float ox, float oy) {
        float span = Math.max(0.90f, 16f / Math.max(1f, cell));
        if (buf == null || lat == null || n < 2) return null;
        float[] v = new float[n * n * 3];
        float[] pt = new float[2];
        final int ss = 2;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int rr = 0, gg = 0, bb = 0;
                for (int sy = 0; sy < ss; sy++) {
                    float dv = ((y + (sy + 0.5f) / ss) / n - 0.5f) * span;
                    for (int sx = 0; sx < ss; sx++) {
                        float du = ((x + (sx + 0.5f) / ss) / n - 0.5f) * span;
                        lat.pointUV((file + du + ox) / 8f, (rank + dv + oy) / 9f, pt);
                        int c = bilinear(buf, w, h, pt[0], pt[1]);
                        rr += (c >> 16) & 255;
                        gg += (c >> 8) & 255;
                        bb += c & 255;
                    }
                }
                int i = (y * n + x) * 3;
                v[i] = rr / (float) (ss * ss * 255);
                v[i + 1] = gg / (float) (ss * ss * 255);
                v[i + 2] = bb / (float) (ss * ss * 255);
            }
        }
        return v;
    }

    /** 同 cellVector，但直接指定采样窗口边长（以格为单位），便于对比不同窗口。 */
    public static float[] cellVectorSpan(int[] buf, int w, int h, Lattice lat, int rank, int file,
                                         int n, float span) {
        if (buf == null || lat == null || n < 2) return null;
        float[] v = new float[n * n * 3];
        float[] pt = new float[2];
        // 2x2 超采样：单点取值会被笔画高频带偏，和「块均值」口径的皮肤模板对不上。
        // 实测同一格：单点相关 0.47，2x2 后 0.57，且更稳定（见 apk_re/scripts/diag_supersample.py）。
        final int ss = 2;
        final float inv = 1f / (ss * ss * 255f);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int rr = 0, gg = 0, bb = 0;
                for (int sy = 0; sy < ss; sy++) {
                    float dv = ((y + (sy + 0.5f) / ss) / n - 0.5f) * span;
                    for (int sx = 0; sx < ss; sx++) {
                        float du = ((x + (sx + 0.5f) / ss) / n - 0.5f) * span;
                        lat.pointUV((file + du) / 8f, (rank + dv) / 9f, pt);
                        int c = bilinear(buf, w, h, pt[0], pt[1]);
                        rr += (c >> 16) & 255;
                        gg += (c >> 8) & 255;
                        bb += c & 255;
                    }
                }
                int i = (y * n + x) * 3;
                v[i] = rr * inv;
                v[i + 1] = gg * inv;
                v[i + 2] = bb * inv;
            }
        }
        return normalizeRgb(v);
    }

    /** 双线性取样，越界夹到边缘。 */
    private static int bilinear(int[] buf, int w, int h, float fx, float fy) {
        if (w < 2 || h < 2) return 0;
        float x = fx < 0 ? 0 : (fx > w - 1.001f ? w - 1.001f : fx);
        float y = fy < 0 ? 0 : (fy > h - 1.001f ? h - 1.001f : fy);
        int x0 = (int) x, y0 = (int) y;
        int x1 = x0 + 1 < w ? x0 + 1 : x0;
        int y1 = y0 + 1 < h ? y0 + 1 : y0;
        float tx = x - x0, ty = y - y0;
        int c00 = buf[y0 * w + x0], c10 = buf[y0 * w + x1];
        int c01 = buf[y1 * w + x0], c11 = buf[y1 * w + x1];
        int a = mix(mix((c00 >>> 24) & 255, (c10 >>> 24) & 255, tx),
                mix((c01 >>> 24) & 255, (c11 >>> 24) & 255, tx), ty);
        int r = mix(mix((c00 >> 16) & 255, (c10 >> 16) & 255, tx),
                mix((c01 >> 16) & 255, (c11 >> 16) & 255, tx), ty);
        int g = mix(mix((c00 >> 8) & 255, (c10 >> 8) & 255, tx),
                mix((c01 >> 8) & 255, (c11 >> 8) & 255, tx), ty);
        int b = mix(mix(c00 & 255, c10 & 255, tx), mix(c01 & 255, c11 & 255, tx), ty);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, float t) {
        return (int) (a + (b - a) * t + 0.5f);
    }

    private static float[] cropVector(int[] buf, int w, int h, int cx, int cy, int half, int n) {
        int x0 = Math.max(0, cx - half), x1 = Math.min(w, cx + half);
        int y0 = Math.max(0, cy - half), y1 = Math.min(h, cy + half);
        int cw = x1 - x0, ch = y1 - y0;
        if (cw < 8 || ch < 8) return null;
        int[] crop = new int[cw * ch];
        for (int y = 0; y < ch; y++) {
            System.arraycopy(buf, (y0 + y) * w + x0, crop, y * cw, cw);
        }
        return colorVector(crop, cw, ch, n);
    }

    private static float dot(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return -2f;
        float s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    /** 取某点的 12x12 笔画签名，供「学习模板」使用；点上是空的返回 null。 */
    public static float[] signatureAt(Bitmap shot, Lattice lat, int idx) {
        int[] buf = pixels(shot);
        return buf == null ? null : signature(buf, shot.getWidth(), shot.getHeight(), lat, idx);
    }

    /** 同上，但直接吃像素数组，宿主机测试可以用。 */
    public static float[] signature(int[] buf, int w, int h, Lattice lat, int idx) {
        int rank = Board.rank(idx), file = Board.file(idx);
        float[] pt = new float[2];
        lat.point(rank, file, pt);
        float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
        Features f = measure(buf, w, h, (int) pt[0], (int) pt[1], (int) (cell * CROP));
        return f == null || f.side == 0 ? null : f.sig;
    }

    public static int[] pixels(Bitmap shot) {
        int w = shot.getWidth(), h = shot.getHeight();
        int[] buf = new int[w * h];
        try {
            shot.getPixels(buf, 0, w, 0, 0, w, h);
            return buf;
        } catch (Exception e) {
            return null;
        }
    }

    static final class Features {
        float strong;
        int side;
        final float[] sig = new float[SIG];
    }

    /** 以 (cx,cy) 为中心取边长 2*half 的方框，统计强红/强暗像素并生成签名。 */
    private static Features measure(int[] buf, int w, int h, int cx, int cy, int half) {
        if (half < 6) return null;
        int x0 = Math.max(0, cx - half), x1 = Math.min(w, cx + half);
        int y0 = Math.max(0, cy - half), y1 = Math.min(h, cy + half);
        int bw = x1 - x0, bh = y1 - y0;
        if (bw < 12 || bh < 12) return null;
        Features f = new Features();
        long red = 0, dark = 0;
        long tot = (long) bw * bh;
        for (int y = y0; y < y1; y++) {
            int row = y * w;
            for (int x = x0; x < x1; x++) {
                int c = buf[row + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int l = (r * 3 + g * 6 + b) / 9;
                int sat = r - ((g + b) >> 1);
                if (sat > RED_SAT) red++;
                else if (l < DARK_LUM && sat < DARK_SAT) dark++;
            }
        }
        f.strong = (float) (red + dark) / tot;
        if (red > 2 * dark) f.side = 1;
        else if (dark > 2 * red) f.side = -1;
        else return f;
        float[] acc = new float[SIG];
        for (int y = y0; y < y1; y++) {
            int sy = (y - y0) * SIDE / bh;
            int row = y * w;
            for (int x = x0; x < x1; x++) {
                int c = buf[row + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int l = (r * 3 + g * 6 + b) / 9;
                int sat = r - ((g + b) >> 1);
                boolean on = f.side > 0 ? sat > RED_SAT : (l < DARK_LUM && sat < DARK_SAT);
                if (!on) continue;
                acc[sy * SIDE + (x - x0) * SIDE / bw] += 1f;
            }
        }
        float max = 1f;
        for (float v : acc) if (v > max) max = v;
        for (int i = 0; i < SIG; i++) f.sig[i] = acc[i] / max;
        return f;
    }

    private static float[] template(Skin skin, int piece) {
        android.graphics.Bitmap t = skin.bitmapFor(piece);
        if (t == null) return null;
        int n = 64;
        android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(t, n, n, true);
        int[] px = new int[n * n];
        s.getPixels(px, 0, n, 0, 0, n, n);
        if (s != t) s.recycle();
        return templateFrom(px, n, n);
    }

    /** 从 64x64 的 ARGB（含 alpha）里出模板签名。宿主机测试用同一份实现。 */
    public static float[] templateFrom(int[] px, int w, int h) {
        long red = 0, dark = 0;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                if (((c >>> 24) & 255) <= 90) continue;
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int l = (r * 3 + g * 6 + b) / 9;
                int sat = r - ((g + b) >> 1);
                if (sat > RED_SAT) red++;
                else if (l < DARK_LUM && sat < DARK_SAT) dark++;
            }
        }
        boolean wantRed = red >= dark;
        float[] acc = new float[SIG];
        float max = 1f;
        for (int y = 0; y < h; y++) {
            int sy = y * SIDE / h;
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int c = px[row + x];
                if (((c >>> 24) & 255) <= 90) continue;
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int l = (r * 3 + g * 6 + b) / 9;
                int sat = r - ((g + b) >> 1);
                boolean on = wantRed ? sat > RED_SAT : (l < DARK_LUM && sat < DARK_SAT);
                if (!on) continue;
                int sx = x * SIDE / w;
                acc[sy * SIDE + sx] += 1f;
                if (acc[sy * SIDE + sx] > max) max = acc[sy * SIDE + sx];
            }
        }
        float[] out = new float[SIG];
        for (int i = 0; i < SIG; i++) out[i] = acc[i] / max;
        return out;
    }


    private static int[] match(float[] sig, float[][] table) {
        int best = 0;
        float bs = -2f;
        for (int i = 0; i < table.length; i++) {
            if (table[i] == null) continue;
            float s = corr(sig, table[i]);
            if (s > bs) {
                bs = s;
                best = i + 1;
            }
        }
        return bs < TEMPLATE_MIN ? new int[]{0, 0} : new int[]{best, (int) (bs * 1000)};
    }

    /** 诊断用：返回某点对 7 个子种的裸相关度；点上判为空返回 null。 */
    public static float[] scoreAt(int[] buf, int w, int h, Lattice lat, int idx,
                                  float[][] tr, float[][] tb) {
        int rank = Board.rank(idx), file = Board.file(idx);
        float[] pt = new float[2];
        lat.point(rank, file, pt);
        float cell = lat.cell(Math.min(8, rank), Math.min(7, file));
        Features f = measure(buf, w, h, (int) pt[0], (int) pt[1], (int) (cell * CROP));
        if (f == null || f.strong < MIN_STRONG || f.side == 0) return null;
        float[][] table = f.side > 0 ? tr : tb;
        float[] out = new float[7];
        for (int i = 0; i < 7; i++) out[i] = table[i] == null ? -2f : corr(f.sig, table[i]);
        return out;
    }

    public static float corrPublic(float[] a, float[] b) { return corr(a, b); }

    static float corr(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0f;
        float ma = 0f, mb = 0f;
        for (int i = 0; i < a.length; i++) { ma += a[i]; mb += b[i]; }
        ma /= a.length;
        mb /= b.length;
        float num = 0f, da = 0f, db = 0f;
        for (int i = 0; i < a.length; i++) {
            float x = a[i] - ma, y = b[i] - mb;
            num += x * y;
            da += x * x;
            db += y * y;
        }
        if (da <= 0f || db <= 0f) return 0f;
        return (float) (num / Math.sqrt(da * db));
    }
}
