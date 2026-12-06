package lv.ssmonitor.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.io.*;
import java.net.*;

public class MainActivity extends Activity {
    EditText token, chatId;
    SharedPreferences prefs;
    private final int BG = 0xFF101820;
    private final int CARD = 0xFF1B2935;
    private final int WHITE = 0xFFF2F6F8;
    private final int MUTED = 0xFFB4C2CC;
    private final int ACCENT = 0xFF39C6B0;

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setBackground(shape(CARD, 18));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(14);
        parent.addView(c, p);
        return c;
    }

    private void styleButton(Button b, int color) {
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(color == ACCENT ? 0xFF09221F : WHITE);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setMinHeight(dp(50));
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setBackground(shape(color, 14));
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(page);

        TextView title = text("SS Latvia Monitor", 27, WHITE, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(8), 0, dp(4));
        page.addView(title);

        TextView subtitle = text("ПОИСК ОБЪЯВЛЕНИЙ И ВАКАНСИЙ", 11, ACCENT, true);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setLetterSpacing(0.10f);
        subtitle.setPadding(0, 0, 0, dp(20));
        page.addView(subtitle);

        LinearLayout quick = card(page);
        TextView quickTitle = text("Быстрая проверка", 17, WHITE, true);
        quickTitle.setPadding(0, 0, 0, dp(10));
        quick.addView(quickTitle);
        Button prominentTest = new Button(this);
        prominentTest.setText("Проверить Telegram");
        styleButton(prominentTest, ACCENT);
        prominentTest.setOnClickListener(v -> testTelegram());
        quick.addView(prominentTest);

        LinearLayout schedule = card(page);
        schedule.addView(text("Расписание проверок", 17, WHITE, true));
        TextView info = text(
            "Автомобили на SS.COM и вакансии на SS.COM, CV.lv, CVKeskus.ee и Töötukassa\n\n" +
            "07:00–19:00    каждые 10 минут\n" +
            "19:00–23:00    каждые 2 часа\n" +
            "23:00–07:00    каждые 4 часа", 14, MUTED, false);
        info.setLineSpacing(dp(5), 1f);
        info.setPadding(0, dp(12), 0, 0);
        schedule.addView(info);

        LinearLayout settings = card(page);
        settings.addView(text("Настройки Telegram", 17, WHITE, true));
        TextView tokenLabel = text("Токен Telegram-бота", 13, MUTED, true);
        tokenLabel.setPadding(0, dp(14), 0, dp(5));
        settings.addView(tokenLabel);
        token = new EditText(this);
        token.setSingleLine(true);
        token.setTextSize(14);
        token.setTextColor(WHITE);
        token.setHintTextColor(0xFF81919D);
        token.setHint("Токен от BotFather");
        token.setInputType(129);
        token.setPadding(dp(12), dp(10), dp(12), dp(10));
        token.setBackground(shape(0xFF263744, 11));
        token.setText(prefs.getString("token", ""));
        settings.addView(token);

        TextView chatLabel = text("Telegram Chat ID", 13, MUTED, true);
        chatLabel.setPadding(0, dp(12), 0, dp(5));
        settings.addView(chatLabel);
        chatId = new EditText(this);
        chatId.setSingleLine(true);
        chatId.setTextSize(14);
        chatId.setTextColor(WHITE);
        chatId.setHintTextColor(0xFF81919D);
        chatId.setHint("Введите Chat ID");
        chatId.setPadding(dp(12), dp(10), dp(12), dp(10));
        chatId.setBackground(shape(0xFF263744, 11));
        chatId.setText(prefs.getString("chat_id", ""));
        settings.addView(chatId);

        Button save = new Button(this);
        save.setText("Сохранить настройки");
        styleButton(save, 0xFF344957);
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = dp(14);
        settings.addView(save, saveParams);
        save.setOnClickListener(v -> {
            prefs.edit().putString("token", token.getText().toString().trim())
                .putString("chat_id", chatId.getText().toString().trim()).apply();
            Toast.makeText(this, "Настройки сохранены на телефоне", Toast.LENGTH_SHORT).show();
        });

        Button test = new Button(this);
        test.setText("Проверить Telegram");
        styleButton(test, 0xFF344957);
        LinearLayout.LayoutParams testParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        testParams.topMargin = dp(8);
        settings.addView(test, testParams);
        test.setOnClickListener(v -> testTelegram());

        LinearLayout control = card(page);
        control.addView(text("Управление мониторингом", 17, WHITE, true));
        Button start = new Button(this);
        start.setText("Запустить мониторинг");
        styleButton(start, ACCENT);
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        startParams.topMargin = dp(14);
        control.addView(start, startParams);
        start.setOnClickListener(v -> {
            prefs.edit().putString("token", token.getText().toString().trim())
                .putString("chat_id", chatId.getText().toString().trim()).putBoolean("running", true).apply();
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
            }
            Intent i = new Intent(this, MonitorService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            Toast.makeText(this, "Мониторинг запущен. Проверяются SS.COM и CV.lv.", Toast.LENGTH_LONG).show();
        });

        Button stop = new Button(this);
        stop.setText("Остановить мониторинг");
        styleButton(stop, 0xFF633F49);
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stopParams.topMargin = dp(9);
        control.addView(stop, stopParams);
        stop.setOnClickListener(v -> {
            prefs.edit().putBoolean("running", false).apply();
            stopService(new Intent(this, MonitorService.class));
            Toast.makeText(this, "Мониторинг остановлен", Toast.LENGTH_SHORT).show();
        });

        LinearLayout notes = card(page);
        notes.addView(text("Информация", 15, WHITE, true));
        TextView note = text(
            "Источники: SS.COM, CV.lv, CVKeskus.ee и Töötukassa. Автомобили: SS.COM, цена 1–999 €. " +
            "Вакансии водителя: Латвия и Эстония. Подходят категории A, B и C; вакансии с обязательной CE исключаются. " +
            "Известные кадровые агентства отфильтровываются.", 12, MUTED, false);
        note.setLineSpacing(dp(4), 1f);
        note.setPadding(0, dp(8), 0, 0);
        notes.addView(note);

        setContentView(scroll);
    }

    private void testTelegram() {
        String botToken = token.getText().toString().trim();
        String id = chatId.getText().toString().trim();
        if (botToken.isEmpty() || id.isEmpty()) {
            Toast.makeText(this, "Сначала заполни Token и Chat ID", Toast.LENGTH_LONG).show();
            return;
        }
        prefs.edit().putString("token", botToken).putString("chat_id", id).apply();
        Toast.makeText(this, "Проверяю Telegram...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            HttpURLConnection c = null;
            String result;
            try {
                URL u = new URL("https://api.telegram.org/bot" + botToken + "/sendMessage");
                c = (HttpURLConnection) u.openConnection();
                c.setRequestMethod("POST"); c.setDoOutput(true);
                c.setConnectTimeout(15000); c.setReadTimeout(15000);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                String body = "chat_id=" + URLEncoder.encode(id, "UTF-8") +
                    "&text=" + URLEncoder.encode("Тест SS Latvia Monitor: Telegram работает!", "UTF-8");
                try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
                int status = c.getResponseCode();
                InputStream stream = status >= 400 ? c.getErrorStream() : c.getInputStream();
                StringBuilder response = new StringBuilder();
                if (stream != null) try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                    String line; while ((line = br.readLine()) != null) response.append(line);
                }
                String json = response.toString();
                result = status >= 200 && status < 300 && json.contains("\\"ok\\":true")
                    ? "УСПЕХ: тестовое сообщение отправлено в Telegram."
                    : "ОШИБКА Telegram (HTTP " + status + "). Проверь Token и Chat ID.";
            } catch (Exception e) {
                result = "ОШИБКА соединения: " + e.getClass().getSimpleName() + ". Проверь интернет.";
            } finally { if (c != null) c.disconnect(); }
            final String message = result;
            runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("Проверка Telegram")
                .setMessage(message).setPositiveButton("OK", null).show());
        }, "telegram-test").start();
    }
}