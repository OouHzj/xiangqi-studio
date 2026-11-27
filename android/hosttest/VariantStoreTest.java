import hsh.ou.zz.Board;
import hsh.ou.zz.Notation;
import hsh.ou.zz.connect.Lattice;
import hsh.ou.zz.connect.Scanner;
import hsh.ou.zz.connect.VariantStore;

import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

/** 宿主机回归：学到的“高亮变体”要能存下来、下次连线原样加载，识别结果不变。
 *  用法：VariantStoreTest <repo-root> <highlight-shot.png> */
public class VariantStoreTest {

    static int pass, fail;

    static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS " : "FAIL ") + name + (detail == null ? "" : "  " + detail));
        if (ok) pass++; else fail++;
    }

    static int[] argb(File f) throws Exception {
        BufferedImage im = ImageIO.read(f);
        int w = im.getWidth(), h = im.getHeight();
        int[] p = new int[w * h];
        im.getRGB(0, 0, w, h, p, 0, w);
        return p;
    }

    static Scanner.ColorPack packFromAssets(String root) throws Exception {
        int n = 20;
        int[] codes = {Board.R, Board.N, Board.B, Board.A, Board.K, Board.C, Board.P,
                -Board.R, -Board.N, -Board.B, -Board.A, -Board.K, -Board.C, -Board.P};
        String[] keys = {"red_che", "red_ma", "red_xiang", "red_shi", "red_shuai", "red_pao", "red_bing",
                "black_che", "black_ma", "black_xiang", "black_shi", "black_jiang", "black_pao", "black_zu"};
        float[][] t = new float[14][];
        for (int i = 0; i < 14; i++) {
            File f = new File(root, "android/assets/skins/tiantian/" + keys[i] + ".png");
            t[i] = Scanner.colorVector(argb(f), ImageIO.read(f).getWidth(), ImageIO.read(f).getHeight(), n);
        }
        float[][] e = new float[8][];
        for (int i = 0; i < 8; i++) {
            File f = new File(root, "android/assets/skins/tiantian/empty" + i + ".png");
            e[i] = Scanner.colorVector(argb(f), ImageIO.read(f).getWidth(), ImageIO.read(f).getHeight(), n);
        }
        return new Scanner.ColorPack(e, t, codes, n, 0.82f);
    }

    static Lattice lat78() {
        Lattice l = new Lattice();
        l.cx[0] = 78;  l.cy[0] = 364;
        l.cx[1] = 994; l.cy[1] = 364;
        l.cx[2] = 992; l.cy[2] = 1453;
        l.cx[3] = 78;  l.cy[3] = 1452;
        return l;
    }

    static int exact(Scanner.Result r, int[] truth) {
        int n = 0;
        for (int i = 0; i < 90; i++) if (truth[i] != 0 && r.sq[i] == truth[i]) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        String root = args[0];
        File shot = new File(args[1]);
        int[] buf = argb(shot);
        int w = ImageIO.read(shot).getWidth();
        int h = ImageIO.read(shot).getHeight();
        Lattice lat = lat78();

        Board b = new Board();
        b.make(Notation.uciToPacked("a3a4"));
        b.make(Notation.uciToPacked("d9e8"));
        int[] truth = b.sq.clone();

        Scanner.ColorPack pack = packFromAssets(root);
        for (int idx : new int[]{13, 45}) {
            float[] v = Scanner.cellVector(buf, w, h, lat, Board.rank(idx), Board.file(idx),
                    pack.n, lat.cell(Board.rank(idx), Board.file(idx)));
            pack.addVariant(truth[idx], v);
        }
        int before = exact(Scanner.colorCore(buf, w, h, lat, pack), truth);
        check("pack-32-before-save", before == 32, "exact=" + before);

        String text = VariantStore.encode(pack);
        check("encode-nonempty", text.length() > 100, "chars=" + text.length());

        Scanner.ColorPack loaded = packFromAssets(root);
        int added = VariantStore.decodeInto(loaded, text);
        check("decode-count", added == pack.variantCount, "added=" + added + " want=" + pack.variantCount);
        int after = exact(Scanner.colorCore(buf, w, h, lat, loaded), truth);
        check("loaded-32", after == 32, "exact=" + after);

        // 再存一次，保证序列化稳定、不重复累积
        String text2 = VariantStore.encode(loaded);
        Scanner.ColorPack again = packFromAssets(root);
        VariantStore.decodeInto(again, text2);
        int againExact = exact(Scanner.colorCore(buf, w, h, lat, again), truth);
        check("resave-32", againExact == 32 && again.variantCount == pack.variantCount,
                "exact=" + againExact + " variants=" + again.variantCount);

        System.out.println(fail == 0 ? "VARIANTSTORE_PASS" : "VARIANTSTORE_FAIL");
        if (fail != 0) System.exit(1);
    }
}
