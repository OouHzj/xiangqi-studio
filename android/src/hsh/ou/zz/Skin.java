package hsh.ou.zz;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 一套棋盘皮肤：board.png 作底图，14 张棋子图，外加从图上实测出来的格点阵（可用校准覆盖）。
 *  格点用「相对底图宽高的比例」存，底图缩放到任何尺寸都成立。 */
public final class Skin {
    public final String id;
    public final String display;
    public Bitmap board;
    /** 目标皮肤的“空交叉点”模板；非空表示该皮肤走全彩模板识别。 */
    public Bitmap empty;
    /** 多个空点模板：边/宫心/河沿底纹不同。 */
    public final List<Bitmap> empties = new ArrayList<>();
    public final Map<String, Bitmap> pieces = new HashMap<>();
    /** 底线左起第一条竖线在底图里的比例位置。 */
    public float left, cellX, top, cellY;
    /** 棋子直径 / 格宽。 */
    public float pieceRatio;
    /** 该皮肤是否用于打谱、是否用于连线识别。 */
    public boolean useInPlay = true;
    public boolean useInConnect;
    /** 用「墨迹特征」识别（3D 花底棋盘用；RGB 向量在这类棋盘上判别力不够）。 */
    public boolean inkMode;

    Skin(String id, String display) {
        this.id = id;
        this.display = display;
    }

    public static String keyFor(int piece) {
        if (piece == 0) return null;
        boolean red = piece > 0;
        int k = Math.abs(piece);
        String[] redKeys = {"", "che", "ma", "xiang", "shi", "shuai", "pao", "bing"};
        String[] blackKeys = {"", "che", "ma", "xiang", "shi", "jiang", "pao", "zu"};
        return (red ? "red_" : "black_") + (red ? redKeys[k] : blackKeys[k]);
    }

    public Bitmap bitmapFor(int piece) {
        String k = keyFor(piece);
        return k == null ? null : pieces.get(k);
    }

    /** 列出 assets/skins 下的全部皮肤，按名字排序。 */
    public static List<Skin> loadAll(Context c) {
        List<Skin> out = new ArrayList<>();
        String[] names = {"default", "mountain", "simple", "tiantian", "jj3d", "flat"};
        for (String n : names) {
            Skin s = load(c, n);
            if (s != null) out.add(s);
        }
        return out;
    }

    static Skin load(Context c, String id) {
        Bitmap board = decode(c, "skins/" + id + "/board.png");
        if (board == null) return null;
        String display = id.equals("default") ? "木纹经典"
                : id.equals("mountain") ? "山水素色"
                : id.equals("tiantian") ? "天天象棋"
                : id.equals("jj3d") ? "JJ象棋 3D（连线识别调优中）"
                : id.equals("flat") ? "扁平（Pro 风）" : "极简扁平";
        Skin s = new Skin(id, display);
        s.board = board;
        String[] keys = {"red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
                "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
        for (String k : keys) {
            Bitmap b = decode(c, "skins/" + id + "/" + k + ".png");
            if (b != null) s.pieces.put(k, b);
        }
        s.empty = decode(c, "skins/" + id + "/empty.png");
        if (s.empty != null) {
            s.empties.add(s.empty);
            for (int i = 0; i < 8; i++) {
                Bitmap e = decode(c, "skins/" + id + "/empty" + i + ".png");
                if (e != null) s.empties.add(e);
            }
        }
        float[] lat = DEFAULT_LATTICE.get(id);
        s.left = lat[0];
        s.cellX = lat[1];
        s.top = lat[2];
        s.cellY = lat[3];
        s.pieceRatio = lat[4];
        // tiantian 的棋子图是从目标截图裁的方块，只用于连线识别，不进打谱皮肤列表。
        s.useInPlay = !id.equals("tiantian") && !id.equals("jj3d");
        s.inkMode = id.equals("jj3d");
        s.useInConnect = true;
        s.readCalibration(c);
        return s;
    }

    /** 实测自各皮肤 board.png 的格点阵：fit 出的 (left, cellX, top, cellY) 除以底图像素宽高。
     *  default 724x871 -> 39.2/80.8/55.6/81.4，mountain 641x708 -> 45.2/68.8/42.8/68.8，
     *  simple 596x662 -> 42.4/63.8/41.6/64.0。第 5 个数是棋子直径/格宽。 */
    private static final Map<String, float[]> DEFAULT_LATTICE = new HashMap<>();
    static {
        DEFAULT_LATTICE.put("default", new float[]{39.2f / 724f, 80.8f / 724f, 55.6f / 871f, 81.4f / 871f, 0.99f});
        DEFAULT_LATTICE.put("mountain", new float[]{45.2f / 641f, 68.8f / 641f, 42.8f / 708f, 68.8f / 708f, 0.94f});
        DEFAULT_LATTICE.put("simple", new float[]{42.4f / 596f, 63.8f / 596f, 41.6f / 662f, 64.0f / 662f, 0.94f});
        // flat：平涂木色 + 细线 + 扁平圆片（照 Pro象棋 的观感重画，尺寸/格点对齐 simple）。
        DEFAULT_LATTICE.put("flat", new float[]{46.0f / 900f, 101.0f / 900f, 46.0f / 1000f, 100.9f / 1000f, 0.93f});   // 第 1116 轮：0.86→0.93，棋子相对棋盘放大（对齐 Pro）
        // tiantian 的 board.png 复用 default 底图；棋子/空点模板来自天天象棋截图。
        DEFAULT_LATTICE.put("tiantian", new float[]{39.2f / 724f, 80.8f / 724f, 55.6f / 871f, 81.4f / 871f, 0.99f});
        // jj3d：模板直接从 JJ 象棋「单机练习」截图裁出（tools/mkskin_jj.py），
        // 格点由「有子/空点木色可分性」优化得到（left 65 / cellX 117 / top 63 / cellY 113.2，底图 1055x1144）。
        DEFAULT_LATTICE.put("jj3d", new float[]{65.0f / 1055f, 117.0f / 1055f, 63.0f / 1144f, 113.2f / 1144f, 0.92f});
    }

    public void writeCalibration(Context c) {
        prefs(c).edit()
                .putFloat("lat_" + id + "_left", left)
                .putFloat("lat_" + id + "_cellx", cellX)
                .putFloat("lat_" + id + "_top", top)
                .putFloat("lat_" + id + "_celly", cellY)
                .putFloat("lat_" + id + "_ratio", pieceRatio)
                .apply();
    }

    public void readCalibration(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.contains("lat_" + id + "_left")) return;
        left = p.getFloat("lat_" + id + "_left", left);
        cellX = p.getFloat("lat_" + id + "_cellx", cellX);
        top = p.getFloat("lat_" + id + "_top", top);
        cellY = p.getFloat("lat_" + id + "_celly", cellY);
        pieceRatio = p.getFloat("lat_" + id + "_ratio", pieceRatio);
    }

    public void resetCalibration(Context c) {
        float[] lat = DEFAULT_LATTICE.get(id);
        left = lat[0];
        cellX = lat[1];
        top = lat[2];
        cellY = lat[3];
        pieceRatio = lat[4];
        writeCalibration(c);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("skins", Context.MODE_PRIVATE);
    }

    private static Bitmap decode(Context c, String path) {
        try {
            InputStream in = c.getAssets().open(path);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (Exception e) {
            android.util.Log.e("XQdiag", "decode fail " + path + " -> " + e);
            return null;
        }
    }

    public void recycle() {
        if (board != null) board.recycle();
        java.util.Set<Bitmap> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Bitmap, Boolean>());
        for (Bitmap b : empties) if (seen.add(b)) b.recycle();
        empties.clear();
        for (Bitmap b : pieces.values()) if (seen.add(b)) b.recycle();
        pieces.clear();
    }
}
