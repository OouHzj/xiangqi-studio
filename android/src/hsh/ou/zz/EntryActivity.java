package hsh.ou.zz;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Public launcher and text-share entry. Diagnostic extras belong to the protected activity. */
public final class EntryActivity extends Activity {
    private static final int MAX_SHARE_CHARS = 256 * 1024;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Intent source = getIntent();
            Intent target = new Intent(this, MainActivity.class);
            target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Intent.ACTION_SEND.equals(source.getAction()) && "text/plain".equals(source.getType())) {
                CharSequence text = source.getCharSequenceExtra(Intent.EXTRA_TEXT);
                if (text == null || text.length() > MAX_SHARE_CHARS) {
                    Toast.makeText(this, "请选择 256K 字符以内的棋谱或局面文本", Toast.LENGTH_SHORT).show();
                    return;
                }
                target.setAction(Intent.ACTION_SEND).setType("text/plain");
                target.putExtra(Intent.EXTRA_TEXT, text.toString());
            } else if (!Intent.ACTION_MAIN.equals(source.getAction())) {
                return;
            }
            startActivity(target);
        } catch (android.os.BadParcelableException | ClassCastException e) {
            Toast.makeText(this, "无法读取分享文本", Toast.LENGTH_SHORT).show();
        } finally {
            finish();
        }
    }
}
