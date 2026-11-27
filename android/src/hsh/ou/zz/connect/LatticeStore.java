package hsh.ou.zz.connect;

import android.content.Context;
import android.content.SharedPreferences;

/** Lattice 本体保持纯 Java，Android 侧的持久化放这里。 */
public final class LatticeStore {
    private LatticeStore() {}

    public static Lattice load(Context c, String key) {
        return Lattice.decode(prefs(c).getString(key, ""));
    }

    public static void save(Context c, String key, Lattice l) {
        prefs(c).edit().putString(key, l.encode()).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("lattice", Context.MODE_PRIVATE);
    }
}
