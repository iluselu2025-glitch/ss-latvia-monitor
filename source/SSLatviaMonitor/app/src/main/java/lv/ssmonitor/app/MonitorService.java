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
        int nowSeconds = hour * 3600
            + c.get(Calendar.MINUTE) * 60
            + c.get(Calendar.SECOND);

        final int dayStart = 7 * 3600;
        final int eveningStart = 19 * 3600;
        final int nightStart = 21 * 3600;
        final int dayLength = 12 * 3600;
        final int eveningLength = 2 * 3600;
        final int nightLength = 10 * 3600;

        int elapsed;
        int interval;
        int windowLength;
        if (hour >= 7 && hour < 19) {
            elapsed = nowSeconds - dayStart;
            interval = 10 * 60;
            windowLength = dayLength;
        } else if (hour >= 19 && hour < 21) {
            elapsed = nowSeconds - eveningStart;
            interval = 2 * 3600;
            windowLength = eveningLength;
        } else {
            elapsed = nowSeconds >= nightStart
                ? nowSeconds - nightStart
                : (24 * 3600 - nightStart) + nowSeconds;
            interval = 4 * 3600;
            windowLength = nightLength;
        }

        int nextElapsed = Math.min(
            ((elapsed / interval) + 1) * interval,
            windowLength
        );
        return (nextElapsed - elapsed) * 1000L;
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
