package stub;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.widget.TextView;

/** 決まった量のメモリを抱えるだけのテスト用アプリ。 */
public class Main extends Activity {
    static byte[] hold;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (hold == null) {
            hold = new byte[100 << 20];
            for (int i = 0; i < hold.length; i++) hold[i] = (byte) ((i >> 4) ^ (i >> 13));
        }
        TextView t = new TextView(this);
        t.setText(getPackageName());
        t.setTextSize(30);
        t.setPadding(40, 400, 40, 40);
        setContentView(t);
        if (getPackageName().endsWith("player")) startForegroundService(new Intent(this, Keep.class));
    }

    /** 音楽プレーヤーのように、画面を閉じても動き続けるサービス。 */
    public static class Keep extends Service {
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public int onStartCommand(Intent i, int f, int id) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("c", "c", 2));
            startForeground(1, new Notification.Builder(this, "c").setSmallIcon(android.R.drawable.ic_media_play).build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            return START_NOT_STICKY;
        }
    }
}
