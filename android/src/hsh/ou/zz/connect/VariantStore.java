package hsh.ou.zz.connect;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.Locale;

/** 把“带高亮圈/起点十字”的变体模板持久化到 files 目录，下次连线直接可用。
 *  文本一行一个变体：code,n,v0,...,v(n*n*3-1)。n 与颜色包的采样网格一致才收。
 *  宿主机测试与设备持久化共用 encode/decodeInto。 */
public final class VariantStore {
    /** 每种皮肤最多存 24 个变体，够覆盖高亮/标记的常见样子，也不至于让文件太大。 */
    public static final int MAX = 24;

    private VariantStore() {
    }

    public static String encode(Scanner.ColorPack pack) {
        if (pack == null) return "";
        StringBuilder sb = new StringBuilder();
        int count = Math.min(pack.variantCount, MAX);
        for (int i = 0; i < count; i++) {
            float[] v = pack.variants[i];
            if (v == null) continue;
            sb.append(pack.variantCodes[i]).append(',').append(pack.n);
            int len = Math.min(v.length, pack.n * pack.n * 3);
            for (int j = 0; j < len; j++) sb.append(',').append(fmt(v[j]));
            sb.append('\n');
        }
        return sb.toString();
    }

    /** 把文本里的变体读进颜色包，返回成功条数。 */
    public static int decodeInto(Scanner.ColorPack pack, String text) {
        if (pack == null || text == null) return 0;
        int added = 0;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.length() == 0) continue;
            String[] p = line.split(",");
            if (p.length < 3) continue;
            try {
                int code = Integer.parseInt(p[0]);
                int n = Integer.parseInt(p[1]);
                if (n != pack.n || p.length != 2 + n * n * 3) continue;
                float[] v = new float[n * n * 3];
                for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(p[i + 2]);
                pack.addVariant(code, v);
                added++;
            } catch (NumberFormatException ignored) {
            }
        }
        return added;
    }

    public static int load(Context c, String skinId, Scanner.ColorPack pack) {
        File f = file(c, skinId);
        if (!f.exists()) return 0;
        try {
            BufferedReader in = new BufferedReader(new FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) sb.append(line).append('\n');
            in.close();
            return decodeInto(pack, sb.toString());
        } catch (Exception e) {
            return 0;
        }
    }

    public static void save(Context c, String skinId, Scanner.ColorPack pack) {
        if (pack == null || pack.variantCount == 0) return;
        try {
            FileWriter w = new FileWriter(file(c, skinId));
            w.write(encode(pack));
            w.close();
        } catch (Exception ignored) {
        }
    }

    public static void clear(Context c, String skinId) {
        File f = file(c, skinId);
        if (f.exists()) f.delete();
    }

    /** 只数一下已存了几个变体（不建颜色包），给设置页显示用。 */
    public static int count(Context c, String skinId) {
        File f = file(c, skinId);
        if (!f.exists()) return 0;
        int n = 0;
        try {
            BufferedReader in = new BufferedReader(new FileReader(f));
            String line;
            while ((line = in.readLine()) != null) {
                if (line.trim().length() > 0) n++;
            }
            in.close();
        } catch (Exception e) {
            return 0;
        }
        return n;
    }

    private static File file(Context c, String skinId) {
        String safe = skinId == null ? "default" : skinId.replaceAll("[^A-Za-z0-9_-]", "_");
        return new File(c.getFilesDir(), "variants_" + safe + ".txt");
    }

    private static String fmt(float v) {
        return String.format(Locale.US, "%.4f", v);
    }
}
