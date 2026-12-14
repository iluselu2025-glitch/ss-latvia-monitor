package lv.ssmonitor.app;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

public class MainActivity extends Activity {
    EditText token, chatId, minPrice, maxPrice;
    CheckBox inspectionYes, inspectionNo;
    SharedPreferences prefs;
    private boolean updatingInspection = false;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);

        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 36, 32, 24);
        page.setBackgroundColor(0xFFF7F7F7);
        scroll.addView(page);

        TextView title = new TextView(this);
        title.setText("Помогатор");
        title.setTextSize(25); title.setGravity(Gravity.CENTER);
        page.addView(title);

        TextView info = new TextView(this);
        info.setText("\nПоиск легковых автомобилей по всей Латвии на SS.COM\n\nНастройки поиска:");
        info.setTextSize(16);
        page.addView(info);

        Button start = new Button(this);
        start.setText("▶ ЗАПУСТИТЬ МОНИТОРИНГ");
        start.setTextSize(17);
        start.setOnClickListener(v -> {
            if (!saveSettings(false)) return;
            prefs.edit().putBoolean("running", true).apply();
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
            }
            Intent i = new Intent(this, MonitorService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            Toast.makeText(this, "Помогатор запущен. Первая проверка началась.", Toast.LENGTH_LONG).show();
        });
        page.addView(start);

        Button stop = new Button(this);
        stop.setText("ОСТАНОВИТЬ МОНИТОРИНГ");
        stop.setOnClickListener(v -> {
            prefs.edit().putBoolean("running", false).apply();
            stopService(new Intent(this, MonitorService.class));
            Toast.makeText(this, "Мониторинг остановлен", Toast.LENGTH_SHORT).show();
        });
        page.addView(stop);

        Button testTelegram = new Button(this);
        testTelegram.setText("ПРОВЕРИТЬ TELEGRAM");
        testTelegram.setOnClickListener(v -> {
            String botToken = token.getText().toString().trim();
            String destination = chatId.getText().toString().trim();
            if (botToken.isEmpty() || destination.isEmpty()) {
                Toast.makeText(this, "Сначала укажите токен бота и Chat ID", Toast.LENGTH_LONG).show();
                return;
            }
            saveSettings(false);
            testTelegram.setEnabled(false);
            new Thread(() -> {
                boolean ok = false;
                String detail = "";
                try {
                    org.jsoup.Connection.Response response = org.jsoup.Jsoup.connect(
                        "https://api.telegram.org/bot" + botToken + "/sendMessage")
                        .ignoreContentType(true)
                        .data("chat_id", destination)
                        .data("text", "✅ Помогатор: тестовое сообщение. Связь с Telegram работает.")
                        .timeout(15000)
                        .method(org.jsoup.Connection.Method.POST).execute();
                    ok = response.statusCode() == 200 && response.body().contains("\\"ok\\":true");
                    if (!ok) detail = response.body();
                } catch (Exception e) { detail = e.getMessage() == null ? "Ошибка соединения" : e.getMessage(); }
                final boolean sent = ok;
                final String error = detail;
                runOnUiThread(() -> {
                    testTelegram.setEnabled(true);
                    Toast.makeText(this, sent ? "Тестовое сообщение отправлено в Telegram" :
                        "Telegram не ответил: " + error, Toast.LENGTH_LONG).show();
                });
            }).start();
        });
        page.addView(testTelegram);

        TextView inspectionLabel = new TextView(this);
        inspectionLabel.setText("Технический осмотр:");
        inspectionLabel.setTextSize(16);
        page.addView(inspectionLabel);

        inspectionYes = new CheckBox(this);
        inspectionYes.setText("Есть действующий техосмотр");
        inspectionYes.setChecked(prefs.getString("inspection", "all").equals("yes"));
        page.addView(inspectionYes);

        inspectionNo = new CheckBox(this);
        inspectionNo.setText("Нет действующего техосмотра");
        inspectionNo.setChecked(prefs.getString("inspection", "all").equals("no"));
        page.addView(inspectionNo);

        inspectionYes.setOnCheckedChangeListener((button, checked) -> {
            if (updatingInspection) return;
            updatingInspection = true;
            if (checked) inspectionNo.setChecked(false);
            updatingInspection = false;
        });
        inspectionNo.setOnCheckedChangeListener((button, checked) -> {
            if (updatingInspection) return;
            updatingInspection = true;
            if (checked) inspectionYes.setChecked(false);
            updatingInspection = false;
        });

        TextView priceLabel = new TextView(this);
        priceLabel.setText("Цена автомобиля (€):");
        priceLabel.setTextSize(16);
        priceLabel.setPadding(0, 16, 0, 4);
        page.addView(priceLabel);

        minPrice = new EditText(this);
        minPrice.setSingleLine(true);
        minPrice.setHint("От (€) — минимальная цена");
        minPrice.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        minPrice.setText(prefs.getString("min_price", ""));
        page.addView(minPrice);

        maxPrice = new EditText(this);
        maxPrice.setSingleLine(true);
        maxPrice.setHint("До (€) — максимальная цена");
        maxPrice.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        maxPrice.setText(prefs.getString("max_price", ""));
        page.addView(maxPrice);

        TextView priceNote = new TextView(this);
        priceNote.setText("Оба поля можно оставить пустыми. Можно указать только минимальную или только максимальную цену.");
        priceNote.setTextSize(12);
        page.addView(priceNote);

        TextView tokenLabel = new TextView(this);
        tokenLabel.setText("\nТокен Telegram-бота (вводить только здесь):");
        page.addView(tokenLabel);
        token = new EditText(this);
        token.setSingleLine(true); token.setHint("Токен от BotFather");
        token.setInputType(129);
        token.setText(prefs.getString("token", ""));
        page.addView(token);

        TextView chatLabel = new TextView(this);
        chatLabel.setText("Telegram Chat ID:");
        page.addView(chatLabel);
        chatId = new EditText(this);
        chatId.setSingleLine(true); chatId.setHint("Числовой Chat ID Telegram");
        chatId.setText(prefs.getString("chat_id", ""));
        page.addView(chatId);

        Button save = new Button(this); save.setText("Сохранить настройки");
        save.setOnClickListener(v -> saveSettings(true));
        page.addView(save);

        TextView note = new TextView(this);
        note.setText("\nПомогатор проверяет новые объявления легковых автомобилей SS.COM и отправляет подходящие варианты в Telegram. При первом запуске текущие объявления запоминаются без рассылки; уведомления приходят о новых объявлениях. Если техосмотр не удалось определить, объявление не попадёт в выборки «есть» или «нет».");
        note.setTextSize(13);
        page.addView(note);
        setContentView(scroll);
    }

    private boolean saveSettings(boolean showToast) {
        String min = minPrice.getText().toString().trim();
        String max = maxPrice.getText().toString().trim();
        if (!min.isEmpty() && !max.isEmpty()) {
            try {
                if (Long.parseLong(min) > Long.parseLong(max)) {
                    Toast.makeText(this, "Минимальная цена не может быть выше максимальной", Toast.LENGTH_LONG).show();
                    return false;
                }
            } catch (NumberFormatException e) {
                Toast.makeText(this, "Проверьте диапазон цены", Toast.LENGTH_LONG).show();
                return false;
            }
        }
        String inspection = inspectionYes.isChecked() ? "yes" : inspectionNo.isChecked() ? "no" : "all";
        prefs.edit()
            .putString("inspection", inspection)
            .putString("min_price", min)
            .putString("max_price", max)
            .putString("token", token.getText().toString().trim())
            .putString("chat_id", chatId.getText().toString().trim())
            .apply();
        if (showToast) Toast.makeText(this, "Настройки сохранены на телефоне", Toast.LENGTH_SHORT).show();
        return true;
    }
}
