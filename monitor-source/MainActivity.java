package lv.ssmonitor.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.net.*;

public class MainActivity extends Activity {
    EditText token, chatId;
    SharedPreferences prefs;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 36, 32, 24);
        page.setBackgroundColor(0xFFF7F7F7);
        TextView title = new TextView(this);
        title.setText("SS Latvia Monitor");
        title.setTextSize(25); title.setGravity(Gravity.CENTER);
        page.addView(title);
        Button prominentTest = new Button(this); prominentTest.setText("ТЕСТ TELEGRAM — НАЖМИ СЮДА");
        prominentTest.setTextSize(16); prominentTest.setOnClickListener(v -> testTelegram());
        page.addView(prominentTest);
        TextView info = new TextView(this);
        info.setText("\nПоиск автомобилей на SS.COM и вакансий на SS.COM, CV.lv, CVKeskus.ee и Töötukassa\n\nРасписание проверок:\n07:00–19:00 — каждые 10 минут\n19:00–23:00 — каждые 2 часа\n23:00–07:00 — каждые 4 часа\n");
        info.setTextSize(16); page.addView(info);
        TextView tokenLabel = new TextView(this);
        tokenLabel.setText("Токен Telegram-бота (вводить только здесь):");
        page.addView(tokenLabel);
        token = new EditText(this); token.setSingleLine(true); token.setHint("Токен от BotFather");
        token.setInputType(129); token.setText(prefs.getString("token", "")); page.addView(token);
        TextView chatLabel = new TextView(this); chatLabel.setText("Telegram Chat ID:"); page.addView(chatLabel);
        chatId = new EditText(this); chatId.setSingleLine(true); chatId.setHint("Telegram Chat ID");
        chatId.setText(prefs.getString("chat_id", "")); page.addView(chatId);
        Button save = new Button(this); save.setText("Сохранить настройки");
        save.setOnClickListener(v -> {
            prefs.edit().putString("token", token.getText().toString().trim())
                .putString("chat_id", chatId.getText().toString().trim()).apply();
            Toast.makeText(this, "Настройки сохранены на телефоне", Toast.LENGTH_SHORT).show();
        }); page.addView(save);
        Button test = new Button(this); test.setText("Проверить Telegram");
        test.setOnClickListener(v -> testTelegram()); page.addView(test);
        Button start = new Button(this); start.setText("Запустить мониторинг");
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
        }); page.addView(start);
        Button stop = new Button(this); stop.setText("Остановить мониторинг");
        stop.setOnClickListener(v -> {
            prefs.edit().putBoolean("running", false).apply();
            stopService(new Intent(this, MonitorService.class));
            Toast.makeText(this, "Мониторинг остановлен", Toast.LENGTH_SHORT).show();
        }); page.addView(stop);
        TextView note = new TextView(this);
        note.setText("\nИсточники: SS.COM и CV.lv. Автомобили: SS.COM, цена 1–999 €. Вакансии водителя: Латвия и Эстония. Подходят категории A, B и C; вакансии с обязательной CE исключаются. Источники: SS.COM, CV.lv, CVKeskus.ee и Töötukassa. Известные кадровые агентства отфильтровываются.");
        note.setTextSize(13); page.addView(note);
        setContentView(page);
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
                result = status >= 200 && status < 300 && json.contains("\"ok\":true")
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