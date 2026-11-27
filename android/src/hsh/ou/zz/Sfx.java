package hsh.ou.zz;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.media.MediaPlayer;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** 走棋/吃子/将军三段音效。SoundPool 只吃文件路径，所以先把 asset 落到 cache。
 *  加载是异步的，没加载完就静默跳过，不阻塞 UI。 */
public final class Sfx {
    public static final int MOVE = 0, CAPTURE = 1, CHECK = 2;

    private static final String[] NAMES = {"move.wav", "capture.wav", "check.wav"};

    private SoundPool pool;
    private final int[] ids = new int[3];
    private boolean ready;

    public Sfx(Context c) {
        try {
            for (int i = 0; i < NAMES.length; i++) {
                File f = new File(c.getCacheDir(), NAMES[i]);
                if (!f.exists() || f.length() <= 0) copy(c, NAMES[i], f);
                ids[i] = -1;
            }
            SoundPool.Builder b = new SoundPool.Builder().setMaxStreams(3);
            if (Build.VERSION.SDK_INT >= 21) {
                b.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
            }
            pool = b.build();
            final int[] pending = {0};
            pool.setOnLoadCompleteListener((sp, sampleId, status) -> {
                for (int i = 0; i < ids.length; i++) if (ids[i] == sampleId) pending[0]++;
                if (pending[0] >= ids.length) ready = true;
            });
            for (int i = 0; i < NAMES.length; i++) {
                ids[i] = pool.load(new File(c.getCacheDir(), NAMES[i]).getAbsolutePath(), 1);
            }
        } catch (Exception e) {
            pool = null;
        }
    }

    private static void copy(Context c, String name, File dst) throws Exception {
        InputStream in = c.getAssets().open("sound/" + name);
        FileOutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
    }

    public void play(int kind) {
        if (pool == null || !ready) return;
        int id = ids[kind];
        if (id <= 0) return;
        try {
            pool.play(id, 1f, 1f, 1, 0, 1f);
        } catch (Exception ignored) { }
    }

    public boolean ready() { return ready; }

    public void release() {
        if (pool != null) pool.release();
    }
}
