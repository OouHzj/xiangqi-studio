package hsh.ou.zz;

import android.content.Context;
import android.util.Log;

/** 第 803 轮：把开局库条目（uci + 分数 + 胜率）打进日志，供宿主机按 UCI 精确对照。
 *
 *  <pre>adb shell am broadcast -a hsh.ou.zz.PROBE --es cmd dump_book</pre>
 */
public final class BookDump {
    private BookDump() {
    }

    public static void run(Context c, Object svc) {
        try {
            OpeningBook book = OpeningBook.loadInstalled(c, Files.dir(c));
            java.util.List<OpeningBook.Entry> all = book.allEntries();
            Log.w("XQdiag", "BOOKDUMP size=" + book.size());
            int n = 0;
            for (OpeningBook.Entry e : all) {
                if (n++ >= 40) break;
                Log.w("XQdiag", "BOOKDUMP id=" + e.id + " parent=" + e.parent
                        + " uci=" + e.uci + " score=" + e.score + " rate=" + e.rate);
            }
        } catch (Throwable t) {
            Log.w("XQdiag", "BOOKDUMP 失败：" + t);
        }
    }
}
