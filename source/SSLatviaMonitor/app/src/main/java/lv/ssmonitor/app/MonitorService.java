package lv.ssmonitor.app;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.Calendar;

public class MonitorService extends Service {
    private Handler handler;
    private Runnable ticker;
    private static final String CHANNEL = "ss_monitor";

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(1, new Notification.Builder(this, CHANNEL)
            .setContentTitle("Помогатор")
            .setContentText("Служба мониторинга активна")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build());
        handler = new Handler(Looper.getMainLooper());
        ticker = new Runnable() {
            @Override public void run() {
                // На следующем этапе здесь будет вызов двух поисков SS.COM.
                long delay = nextDelayMillis();
                handler.postDelayed(this, delay);
            }
        };
        handler.post(ticker);
    }

    private long nextDelayMillis() {
        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int minute = c.get(Calendar.MINUTE);
        int second = c.get(Calendar.SECOND);
        int nowSeconds = hour * 3600 + minute * 60 + second;
        int periodStart;
        int intervalSeconds;
        if (hour >= 7 && hour < 19) {
            periodStart = 7 * 3600;
            intervalSeconds = 10 * 60;
        } else if (hour >= 19 && hour < 23) {
            periodStart = 19 * 3600;
            intervalSeconds = 2 * 3600;
        } else {
            periodStart = 23 * 3600;
            intervalSeconds = 4 * 3600;
        }
        int elapsed = nowSeconds >= periodStart
            ? nowSeconds - periodStart
            : (24 * 3600 - periodStart) + nowSeconds;
        int nextElapsed = ((elapsed / intervalSeconds) + 1) * intervalSeconds;
        int waitSeconds = nextElapsed - elapsed;
        return waitSeconds * 1000L;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Помогатор — мониторинг SS.COM",
                NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }
    @Override public void onDestroy() {
        if (handler != null && ticker != null) handler.removeCallbacks(ticker);
        super.onDestroy();
    }
    @Override public android.os.IBinder onBind(Intent intent) { return null; }
}
