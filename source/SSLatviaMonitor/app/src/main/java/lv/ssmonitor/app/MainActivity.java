package lv.ssmonitor.app;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

public class MainActivity extends Activity {
    EditText token, chatId, minPrice, maxPrice;
    CheckBox inspectionYes, inspectionNo;
    SharedPreferences prefs;
    private boolean updatingInspection = false;

    private static final int INK = 0xFF2C1B12;
    private static final int CREAM = 0xFFFFF1D9;
    private static final int MUTED = 0xFFBFA58A;
    private static final int GOLD = 0xFFE7B45C;
    private LinearLayout page;
    private Button startButton, stopButton;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        getWindow().setStatusBarColor(0xFF17100C);
        getWindow().setNavigationBarColor(0xFF17100C);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFF24170F);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(page);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(dp(18), dp(24), dp(18), dp(22));
        hero.setBackground(panelBackground(0xFF392519, 0xFF8F6036, 24));
        add(hero, page, 0, 0, 0, 16);

        TextView emblem = new TextView(this);
        emblem.setText("🔧  ⚒");
        emblem.setTextSize(34);
        emblem.setGravity(Gravity.CENTER);
        hero.addView(emblem);

        TextView title = new TextView(this);
        title.setText("ПОМОГАТОР");
        title.setTextSize(27);
        title.setLetterSpacing(0.10f);
        title.setTextColor(0xFFFFD98D);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(8), 0, dp(3));
        hero.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("ПОИСК АВТОМОБИЛЕЙ • ЛАТВИЯ");
        subtitle.setTextSize(11);
        subtitle.setLetterSpacing(0.08f);
        subtitle.setTextColor(0xFFE2C5A0);
        subtitle.setGravity(Gravity.CENTER);
        hero.addView(subtitle);

        sectionHeading(page, "УПРАВЛЕНИЕ");
        LinearLayout actions = card(page);
        startButton = button("▶  Запустить мониторинг", true);
        stopButton = button("■  Остановить мониторинг", false);
        updateMonitoringButtons();
        startButton.setOnClickListener(v -> {
            if (!saveSettings(false)) return;
            prefs.edit().putBoolean("running", true).apply();
            updateMonitoringButtons();
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 10);
            }
            Intent i = new Intent(this, MonitorService.class);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            Toast.makeText(this, "Помогатор запущен. Первая проверка началась.", Toast.LENGTH_LONG).show();
        });
        actions.addView(startButton);

        stopButton.setOnClickListener(v -> {
            prefs.edit().putBoolean("running", false).apply();
            updateMonitoringButtons();
            stopService(new Intent(this, MonitorService.class));
            Toast.makeText(this, "Мониторинг остановлен", Toast.LENGTH_SHORT).show();
        });
        actions.addView(stopButton);

        Button testTelegram = button("➤  Проверить Telegram", false);
        testTelegram.setOnClickListener(v -> testTelegram(testTelegram));
        actions.addView(testTelegram);

        sectionHeading(page, "ФИЛЬТРЫ ПОИСКА");
        LinearLayout inspectionCard = card(page);
        label(inspectionCard, "Технический осмотр");
        TextView inspectionHint = smallText("Выбери один вариант. Повторное нажатие снимает фильтр.");
        inspectionCard.addView(inspectionHint);

        inspectionYes = check("Есть действующий техосмотр");
        inspectionYes.setChecked(prefs.getString("inspection", "all").equals("yes"));
        inspectionCard.addView(inspectionYes);
        inspectionNo = check("Нет действующего техосмотра");
        inspectionNo.setChecked(prefs.getString("inspection", "all").equals("no"));
        inspectionCard.addView(inspectionNo);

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

        sectionHeading(page, "ЦЕНОВОЙ ДИАПАЗОН");
        LinearLayout priceCard = card(page);
        label(priceCard, "Цена автомобиля (€)");
        TextView priceHint = smallText("Можно заполнить только одно поле или оставить оба пустыми.");
        priceCard.addView(priceHint);
        minPrice = input("Минимальная цена, €", prefs.getString("min_price", ""), android.text.InputType.TYPE_CLASS_NUMBER);
        priceCard.addView(minPrice);
        maxPrice = input("Максимальная цена, €", prefs.getString("max_price", ""), android.text.InputType.TYPE_CLASS_NUMBER);
        priceCard.addView(maxPrice);

        sectionHeading(page, "УВЕДОМЛЕНИЯ");
        LinearLayout telegramCard = card(page);
        label(telegramCard, "Подключение Telegram");
        telegramCard.addView(smallText("Данные сохраняются на этом телефоне и используются для отправки найденных объявлений."));
        token = input("Токен бота от BotFather", prefs.getString("token", ""), 129);
        telegramCard.addView(token);
        chatId = input("Telegram Chat ID", prefs.getString("chat_id", ""), android.text.InputType.TYPE_CLASS_TEXT);
        telegramCard.addView(chatId);
        Button save = button("Сохранить настройки", true);
        save.setOnClickListener(v -> saveSettings(true));
        telegramCard.addView(save);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(8), dp(18), dp(8), dp(4));
        TextView note = smallText("Помогатор отслеживает новые объявления легковых автомобилей на SS.COM. При первом запуске текущие объявления запоминаются без массовой рассылки. Если статус техосмотра неизвестен, объявление не попадёт в фильтры «есть» или «нет».");
        note.setGravity(Gravity.CENTER);
        footer.addView(note);
        page.addView(footer);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        updateMonitoringButtons();
    }

    private void updateMonitoringButtons() {
        if (startButton == null || stopButton == null || prefs == null) return;
        boolean running = prefs.getBoolean("running", false);
        styleMonitoringButton(startButton, !running);
        styleMonitoringButton(stopButton, running);
    }

    private void styleMonitoringButton(Button button, boolean active) {
        int normal = active ? 0xFFE8B45D : 0xFF68452D;
        int pressed = active ? 0xFFFFD98D : 0xFF8A6245;
        int stroke = active ? 0xFFFFD98D : 0xFFB78350;
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, panelBackground(pressed, stroke, 15));
        states.addState(new int[]{}, panelBackground(normal, stroke, 15));
        button.setBackground(states);
        button.setTextColor(active ? 0xFF2C1B10 : CREAM);
    }

    private void testTelegram(Button button) {
        String botToken = token.getText().toString().trim();
        String destination = chatId.getText().toString().trim();
        if (botToken.isEmpty() || destination.isEmpty()) {
            Toast.makeText(this, "Сначала укажите токен бота и Chat ID", Toast.LENGTH_LONG).show();
            return;
        }
        if (!saveSettings(false)) return;
        button.setEnabled(false);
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
                ok = response.statusCode() == 200 && response.body().contains("\"ok\":true");
                if (!ok) detail = response.body();
            } catch (Exception e) { detail = e.getMessage() == null ? "Ошибка соединения" : e.getMessage(); }
            final boolean sent = ok;
            final String error = detail;
            runOnUiThread(() -> {
                button.setEnabled(true);
                Toast.makeText(this, sent ? "Тестовое сообщение отправлено в Telegram" :
                    "Telegram не ответил: " + error, Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(15), dp(16), dp(15));
        box.setBackground(panelBackground(0xFF3A281C, 0xFF705039, 20));
        add(box, parent, 0, 0, 0, 4);
        return box;
    }

    private void sectionHeading(LinearLayout parent, String text) {
        TextView heading = new TextView(this);
        heading.setText(text);
        heading.setTextSize(12);
        heading.setLetterSpacing(0.13f);
        heading.setTextColor(0xFFE8B967);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setPadding(dp(5), dp(10), dp(5), dp(9));
        parent.addView(heading);
    }

    private void label(LinearLayout parent, String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(17);
        view.setTextColor(0xFFFFE6BE);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setPadding(0, 0, 0, dp(5));
        parent.addView(view);
    }

    private TextView smallText(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(12);
        view.setTextColor(MUTED);
        view.setPadding(0, dp(2), 0, dp(8));
        return view;
    }

    private CheckBox check(String text) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextSize(14);
        box.setTextColor(CREAM);
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(GOLD));
        box.setPadding(0, dp(3), 0, dp(3));
        return box;
    }

    private EditText input(String hint, String value, int type) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setTextSize(15);
        field.setHint(hint);
        field.setInputType(type);
        field.setText(value);
        field.setTextColor(INK);
        field.setHintTextColor(0xFF8A7564);
        field.setPadding(dp(14), dp(11), dp(14), dp(11));
        field.setBackground(panelBackground(0xFFFFF2DF, 0xFFC18A50, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(7));
        field.setLayoutParams(lp);
        return field;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? 0xFF2C1B10 : CREAM);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        b.setBackground(panelBackground(primary ? 0xFFE8B45D : 0xFF68452D,
            primary ? 0xFFFFD98D : 0xFFB78350, 15));
        b.setMinHeight(dp(52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(5), 0, dp(5));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable panelBackground(int color, int stroke, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        bg.setStroke(dp(1), stroke);
        return bg;
    }

    private void add(View child, LinearLayout parent, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        parent.addView(child, lp);
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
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