package lv.ssmonitor.app;

import android.app.*;
import android.content.*;
import android.os.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

public class MonitorService extends Service {
    private Handler handler;
    private Runnable ticker;
    private ExecutorService worker;
    private static final String CHANNEL = "ss_monitor";
    private static final String FEED_URL = "https://www.ss.com/ru/transport/cars/sell/rss/";

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        startForeground(1, new Notification.Builder(this, CHANNEL)
            .setContentTitle("Помогатор")
            .setContentText("Мониторинг объявлений SS.COM")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .build());
        handler = new Handler(Looper.getMainLooper());
        worker = Executors.newSingleThreadExecutor();
        ticker = new Runnable() {
            @Override public void run() {
                if (worker != null && !worker.isShutdown()) worker.execute(() -> scanSafely());
                handler.postDelayed(this, nextDelayMillis());
            }
        };
        handler.post(ticker);
    }

    private void scanSafely() {
        try { scanFeed(); }
        catch (Exception e) { android.util.Log.e("Pomogator", "SS.COM scan failed", e); }
    }

    private void scanFeed() throws Exception {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        Document rss = Jsoup.connect(FEED_URL).userAgent("Mozilla/5.0 (compatible; Pomogator/1.0)")
            .timeout(20000).ignoreContentType(true).parser(Parser.xmlParser()).get();
        List<Element> items = rss.select("item");
        if (items.isEmpty()) return;

        Set<String> seen = new HashSet<>(prefs.getStringSet("seen_ads", new HashSet<>()));
        boolean initialized = prefs.getBoolean("feed_initialized", false);
        Set<String> updatedSeen = new HashSet<>(seen);
        // Process the complete RSS snapshot. On the first run every currently
        // visible listing must be recorded before initialization is marked done;
        // otherwise older items beyond an arbitrary cap could be sent as new later.
        for (Element item : items) {
            String link = item.selectFirst("link") != null ? item.selectFirst("link").text().trim() : "";
            String id = item.selectFirst("guid") != null ? item.selectFirst("guid").text().trim() : link;
            if (id.isEmpty()) id = link;
            if (id.isEmpty() || link.isEmpty() || seen.contains(id)) continue;

            if (!initialized) {
                updatedSeen.add(id);
                continue;
            }

            String description = item.selectFirst("description") != null ? item.selectFirst("description").text() : "";
            CarInfo car = readCar(link, item.selectFirst("title") != null ? item.selectFirst("title").text() : "", description);
            if (car == null) continue;

            String inspection = prefs.getString("inspection", "all");
            boolean matchesInspection =
                !("yes".equals(inspection) && car.inspectionStatus != InspectionStatus.YES) &&
                !("no".equals(inspection) && car.inspectionStatus != InspectionStatus.NO);

            String minText = prefs.getString("min_price", "");
            String maxText = prefs.getString("max_price", "");
            boolean matchesPrice = true;
            if (car.price >= 0) {
                if (!minText.isEmpty() && car.price < parseLong(minText)) matchesPrice = false;
                if (!maxText.isEmpty() && car.price > parseLong(maxText)) matchesPrice = false;
            } else if (!minText.isEmpty() || !maxText.isEmpty()) {
                matchesPrice = false;
            }

            // Remember listings that were checked but did not match, so they are not
            // downloaded again on every scan. Keep matching listings unseen if
            // Telegram credentials are missing or delivery fails, allowing retry.
            if (!matchesInspection || !matchesPrice) {
                updatedSeen.add(id);
                continue;
            }

            String token = prefs.getString("token", "").trim();
            String chatId = prefs.getString("chat_id", "").trim();
            if (token.isEmpty() || chatId.isEmpty()) continue;
            if (sendTelegram(token, chatId, car.message())) updatedSeen.add(id);
        }

        prefs.edit().putStringSet("seen_ads", updatedSeen).putBoolean("feed_initialized", true).apply();
    }

    private long parseLong(String value) {
        try { return Long.parseLong(value); } catch (Exception e) { return 0L; }
    }

    private CarInfo readCar(String link, String title, String description) {
        try {
            Document page = Jsoup.connect(link).userAgent("Mozilla/5.0 (compatible; Pomogator/1.0)")
                .timeout(20000).get();
            InspectionStatus status = InspectionStatus.UNKNOWN;
            int price = -1;

            // SS.COM publishes these values as labelled rows. Read the value cell
            // belonging to the label instead of searching unrelated page text.
            for (Element row : page.select("tr")) {
                List<Element> cells = row.select("td");
                if (cells.size() < 2) continue;
                String label = cells.get(0).text().toLowerCase(Locale.ROOT).replace(':', ' ').trim();
                String value = cells.get(1).text().trim();
                if (label.contains("tehnisk") && label.contains("apskat")
                    || label.contains("техосмотр")) {
                    status = parseInspectionValue(value);
                }
                if ((label.equals("cena") || label.equals("цена") || label.startsWith("cena ")
                    || label.startsWith("цена ")) && price < 0) {
                    price = parsePrice(value);
                }
            }

            // RSS descriptions sometimes contain a price, but avoid scanning the
            // whole page where unrelated euro amounts may appear.
            if (price < 0) price = parsePrice(description);
            if (status == InspectionStatus.UNKNOWN) status = parseInspection(page.text());
            return new CarInfo(title, link, price, status);
        } catch (Exception e) {
            android.util.Log.w("Pomogator", "Cannot read listing " + link, e);
            return null;
        }
    }

    private int parsePrice(String text) {
        // SS.COM commonly formats thousands with commas (14,750 €) and
        // sometimes with spaces (14 750 €). Accept both, plus EUR suffix.
        Matcher matcher = Pattern.compile("(?<!\\d)([0-9][0-9\\s,\\.]*?)\\s*(?:€|eur)\\b?", Pattern.CASE_INSENSITIVE).matcher(text);
        if (!matcher.find()) return -1;
        try {
            String digits = matcher.group(1).replaceAll("[^0-9]", "");
            if (digits.isEmpty()) return -1;
            return Integer.parseInt(digits);
        } catch (Exception e) { return -1; }
    }

    private InspectionStatus parseInspectionValue(String value) {
        String lower = value.toLowerCase(Locale.ROOT).trim();
        if (lower.isEmpty()) return InspectionStatus.UNKNOWN;
        if (lower.contains("bez apskates") || lower.contains("nav apskates")
            || lower.contains("без техосмотра") || lower.equals("nav")
            || lower.equals("нет") || lower.contains("не пройден"))
            return InspectionStatus.NO;
        // SS.COM uses both month/year (02.2027) and full day/month/year
        // (21.11.2027). Check the full date first so an expired day in the
        // current month is not incorrectly treated as valid until month-end.
        Matcher fullDate = Pattern.compile("(0?[1-9]|[12]\\d|3[01])[./-](0?[1-9]|1[0-2])[./-](20\\d{2})").matcher(lower);
        try {
            Calendar expiry;
            if (fullDate.find()) {
                int day = Integer.parseInt(fullDate.group(1));
                int month = Integer.parseInt(fullDate.group(2));
                int year = Integer.parseInt(fullDate.group(3));
                expiry = new GregorianCalendar();
                expiry.setLenient(false);
                expiry.clear();
                expiry.set(year, month - 1, day, 23, 59, 59);
                expiry.set(Calendar.MILLISECOND, 999);
                expiry.getTimeInMillis(); // Validate the calendar date.
            } else {
                Matcher monthYear = Pattern.compile("(0?[1-9]|1[0-2])[./-](20\\d{2})").matcher(lower);
                if (!monthYear.find()) return InspectionStatus.UNKNOWN;
                int month = Integer.parseInt(monthYear.group(1));
                int year = Integer.parseInt(monthYear.group(2));
                expiry = new GregorianCalendar(year, month - 1, 1);
                expiry.add(Calendar.MONTH, 1);
                expiry.add(Calendar.MILLISECOND, -1);
            }
            return System.currentTimeMillis() <= expiry.getTimeInMillis()
                ? InspectionStatus.YES : InspectionStatus.NO;
        } catch (Exception e) { return InspectionStatus.UNKNOWN; }
    }

    private InspectionStatus parseInspection(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        int label = lower.indexOf("tehniskā apskate");
        if (label < 0) label = lower.indexOf("tehniska apskate");
        if (label < 0) label = lower.indexOf("техосмотр");
        if (label < 0) return InspectionStatus.UNKNOWN;
        String part = lower.substring(label, Math.min(lower.length(), label + 180));
        return parseInspectionValue(part);
    }

    private boolean sendTelegram(String token, String chatId, String message) {
        try {
            String url = "https://api.telegram.org/bot" + token + "/sendMessage";
            org.jsoup.Connection.Response response = Jsoup.connect(url).ignoreContentType(true)
                .data("chat_id", chatId).data("text", message).data("disable_web_page_preview", "false")
                .timeout(15000).method(org.jsoup.Connection.Method.POST).execute();
            return response.statusCode() == 200 && response.body().contains("\"ok\":true");
        } catch (Exception e) {
            android.util.Log.e("Pomogator", "Telegram send failed", e);
            return false;
        }
    }

    private enum InspectionStatus { YES, NO, UNKNOWN }
    private static class CarInfo {
        final String title, link;
        final int price;
        final InspectionStatus inspectionStatus;
        CarInfo(String title, String link, int price, InspectionStatus status) {
            this.title = title; this.link = link; this.price = price; this.inspectionStatus = status;
        }
        String message() {
            String inspection = inspectionStatus == InspectionStatus.YES ? "Действующий техосмотр"
                : inspectionStatus == InspectionStatus.NO ? "Нет действующего техосмотра" : "Техосмотр не удалось определить";
            return "🚗 Новое объявление на SS.COM\n" + title + "\nЦена: "
                + (price >= 0 ? price + " €" : "не указана") + "\n" + inspection + "\n" + link;
        }
    }

    private long nextDelayMillis() {
        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY);
        int nowSeconds = hour * 3600 + c.get(Calendar.MINUTE) * 60 + c.get(Calendar.SECOND);
        final int dayStart = 7 * 3600, eveningStart = 19 * 3600, nightStart = 21 * 3600;
        final int dayLength = 12 * 3600, eveningLength = 2 * 3600, nightLength = 10 * 3600;
        int elapsed, interval, windowLength;
        if (hour >= 7 && hour < 19) {
            elapsed = nowSeconds - dayStart; interval = 10 * 60; windowLength = dayLength;
        } else if (hour >= 19 && hour < 21) {
            elapsed = nowSeconds - eveningStart; interval = 2 * 3600; windowLength = eveningLength;
        } else {
            elapsed = nowSeconds >= nightStart ? nowSeconds - nightStart : (24 * 3600 - nightStart) + nowSeconds;
            interval = 4 * 3600; windowLength = nightLength;
        }
        int nextElapsed = Math.min(((elapsed / interval) + 1) * interval, windowLength);
        return Math.max(1000L, (nextElapsed - elapsed) * 1000L);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Помогатор — мониторинг SS.COM", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }
    @Override public void onDestroy() {
        if (handler != null && ticker != null) handler.removeCallbacks(ticker);
        if (worker != null) worker.shutdownNow();
        super.onDestroy();
    }
    @Override public android.os.IBinder onBind(Intent intent) { return null; }
}