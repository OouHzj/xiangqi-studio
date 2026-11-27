package hsh.ou.zz.connect;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

/** 从用户确认过的局面里学到的笔画签名库，落在 files 目录，纯文本一行一条。
 *  行格式： code,c0,c1,...,c63   code = 红方 kind(1..7) 或 黑方 kind+7。
 *  它解决的是「第三方 App 的棋子画风和自带皮肤不一样，模板匹配认不准子种」这件事。 */
public final class Learned {
    public static final int SIG = Scanner.SIG;

    private final List<int[]> codes = new ArrayList<>();
    private final List<float[]> sigs = new ArrayList<>();

    public static int codeOf(int piece) {
        return piece > 0 ? piece : 7 + (-piece);
    }

    public static int pieceOf(int code) {
        return code <= 7 ? code : -(code - 7);
    }

    public int size() { return sigs.size(); }

    public boolean isEmpty() { return sigs.isEmpty(); }

    public void add(int code, float[] sig) {
        if (sig == null || sig.length != SIG) return;
        codes.add(new int[]{code});
        sigs.add(sig.clone());
    }

    /** 返回 {kind, 千分比相关度}；没有同色候选时 kind = 0。 */
    public int[] best(float[] sig, boolean red) {
        int bestKind = 0;
        float bestScore = -2f;
        for (int i = 0; i < sigs.size(); i++) {
            int code = codes.get(i)[0];
            boolean sampleRed = code <= 7;
            if (sampleRed != red) continue;
            float s = corr(sig, sigs.get(i));
            if (s > bestScore) {
                bestScore = s;
                bestKind = sampleRed ? code : code - 7;
            }
        }
        return new int[]{bestKind, (int) (bestScore * 1000)};
    }

    private static float corr(float[] a, float[] b) {
        if (a.length != b.length) return 0f;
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

    private static File file(Context c) {
        return new File(c.getFilesDir(), "learned_templates.txt");
    }

    /** 序列化。宿主机测试与设备持久化共用这一份实现。 */
    public String encode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sigs.size(); i++) {
            sb.append(codes.get(i)[0]);
            float[] v = sigs.get(i);
            for (int j = 0; j < SIG; j++) sb.append(',').append(fmt(v[j]));
            sb.append('\n');
        }
        return sb.toString();
    }

    public static Learned decode(String text) {
        Learned l = new Learned();
        if (text == null) return l;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.length() == 0) continue;
            String[] p = line.split(",");
            if (p.length != SIG + 1) continue;
            try {
                int code = Integer.parseInt(p[0]);
                if (code < 1 || code > 14) continue;
                float[] sig = new float[SIG];
                for (int i = 0; i < SIG; i++) sig[i] = Float.parseFloat(p[i + 1]);
                l.add(code, sig);
            } catch (NumberFormatException ignored) { }
        }
        return l;
    }

    public static Learned load(Context c) {
        File f = file(c);
        if (!f.exists()) return new Learned();
        try {
            BufferedReader in = new BufferedReader(new FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) sb.append(line).append('\n');
            in.close();
            return decode(sb.toString());
        } catch (Exception e) {
            return new Learned();
        }
    }

    public void save(Context c) {
        try {
            FileWriter w = new FileWriter(file(c));
            w.write(encode());
            w.close();
        } catch (Exception ignored) { }
    }

    public void clear(Context c) {
        sigs.clear();
        codes.clear();
        if (file(c).exists()) file(c).delete();
    }

    private static String fmt(float v) {
        return String.format(java.util.Locale.US, "%.4f", v);
    }
}
