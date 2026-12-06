package lv.ssmonitor.app;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class MonitorService extends Service {
    private Handler handler;
    private Runnable ticker;
    private volatile boolean scanInProgress = false;
    private volatile boolean serviceStopped = false;
    private static final String CHANNEL = "ss_monitor";
    private static final String JOBS_URL = "https://www.ss.com/lv/work/are-required/";
    private static final String CARS_URL = "https://www.ss.com/lv/transport/cars/sell/";
    private static final String CV_JOBS_URL = "https://www.cv.lv/lv/search-landing/job-ads";

    @Override public void onCreate() {
        super.onCreate();
        serviceStopped = false;
        createChannel();
        startForeground(1, new Notification.Builder(this, CHANNEL)
            .setContentTitle("SS Latvia Monitor")
            .setContentText("Мониторинг вакансий SS.COM активен")
            .setSmallIcon(android.R.drawable.ic_menu_search).build());
        handler = new Handler(Looper.getMainLooper());
        ticker = new Runnable() {
            @Override public void run() {
                if (scanInProgress) {
                    handler.postDelayed(this, 60_000L);
                    return;
                }
                scanInProgress = true;
                new Thread(() -> {
                    try {
                        if (!serviceStopped) scanSsJobs();
                        if (!serviceStopped) scanSsCars();
                        if (!serviceStopped) scanCvJobs();
                    } finally {
                        scanInProgress = false;
                        if (!serviceStopped && handler != null) handler.post(MonitorService.this::scheduleNextScan);
                    }
                }, "SS-Latvia-scan").start();
            }
        };
        handler.post(ticker);
    }

    private void scheduleNextScan() {
        if (handler != null && ticker != null) {
            handler.removeCallbacks(ticker);
            handler.postDelayed(ticker, nextDelayMillis());
        }
    }

    private void scanSsJobs() {
        SharedPreferences p = getSharedPreferences("settings", MODE_PRIVATE);
        String token = p.getString("token", "").trim();
        String chatId = p.getString("chat_id", "").trim();
        if (token.isEmpty() || chatId.isEmpty()) return;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(JOBS_URL).openConnection();
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120 Safari/537.36");
            c.setConnectTimeout(15000); c.setReadTimeout(20000);
            String html;
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
                html = new String(out.toByteArray(), "UTF-8");
            }
            Pattern a = Pattern.compile("(?is)<a[^>]+href=[\\\"']([^\\\"']*/msg/lv/work/are-required/[^\\\"']+)[\\\"'][^>]*>(.*?)</a>");
            Matcher m = a.matcher(html);
            int sent = 0;
            while (m.find() && sent < 40) {
                String href = m.group(1), title = clean(m.group(2));
                if (title.isEmpty() || isRecruitmentAgency(title)) continue;
                String url = href.startsWith("http") ? href : "https://www.ss.com" + (href.startsWith("/") ? "" : "/") + href;
                String detail = getPage(url);
                if (detail.isEmpty() || !isDirectEmployer(detail) || isRecruitmentAgency(clean(detail))) continue;
                String key = "ss_job_" + Integer.toHexString(url.hashCode());
                if (p.getBoolean(key, false)) continue;
                if (sendTelegram(token, chatId, "Новая вакансия на SS.COM\n" + title + "\n" + url)) {
                    p.edit().putBoolean(key, true).apply(); sent++;
                }
            }
            p.edit().putLong("last_ss_jobs_scan", System.currentTimeMillis()).apply();
        } catch (Exception e) {
            p.edit().putString("last_error", "SS.COM: " + e.getClass().getSimpleName()).apply();
        } finally { if (c != null) c.disconnect(); }
    }


    private String getPage(String address) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(address).openConnection();
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120 Safari/537.36");
            c.setConnectTimeout(10000); c.setReadTimeout(12000);
            try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] b = new byte[8192]; int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
                return new String(out.toByteArray(), "UTF-8");
            }
        } catch (Exception e) { return ""; }
        finally { if (c != null) c.disconnect(); }
    }

    private boolean isDirectEmployer(String html) {
        String page = clean(html).toLowerCase(Locale.ROOT);
        return page.contains("darba devēja statuss") &&
            page.contains("kompānijas nosaukums") &&
            page.contains("juridiska persona");
    }

    private void scanSsCars() {
        SharedPreferences p = getSharedPreferences("settings", MODE_PRIVATE);
        String token = p.getString("token", "").trim();
        String chatId = p.getString("chat_id", "").trim();
        if (token.isEmpty() || chatId.isEmpty()) return;
        Pattern rows = Pattern.compile("(?is)<tr[^>]*>(.*?)</tr>");
        Pattern link = Pattern.compile("(?is)<a[^>]+href=[\\\"']([^\\\"']*/msg/lv/transport/cars/[^\\\"']+)[\\\"'][^>]*>(.*?)</a>");
        Pattern price = Pattern.compile("([0-9][0-9,\\.\\u00a0\\s]*)\\s*€");
        int sent = 0;
        for (int page = 0; page < 5 && sent < 60; page++) {
            String pageUrl = page == 0 ? CARS_URL : CARS_URL + "page" + (page + 1) + ".html";
            String html = getPage(pageUrl);
            if (html.isEmpty()) continue;
            Matcher rm = rows.matcher(html);
            while (rm.find() && sent < 60) {
                String row = rm.group(1);
                Matcher lm = link.matcher(row);
                if (!lm.find()) continue;
                String href = lm.group(1);
                String text = clean(row);
                Matcher pm = price.matcher(text);
                if (!pm.find()) continue;
                String digits = pm.group(1).replaceAll("[^0-9]", "");
                if (digits.isEmpty()) continue;
                int amount;
                try { amount = Integer.parseInt(digits); } catch (Exception e) { continue; }
                if (amount < 1 || amount > 2000 || text.toLowerCase(Locale.ROOT).contains("pērku")) continue;
                String url = href.startsWith("http") ? href : "https://www.ss.com" + (href.startsWith("/") ? "" : "/") + href;
                String key = "ss_car_" + Integer.toHexString(url.hashCode());
                if (p.getBoolean(key, false)) continue;
                if (sendTelegram(token, chatId, "Новый автомобиль на SS.COM — " + amount + " €\\n" + text + "\\n" + url)) {
                    p.edit().putBoolean(key, true).apply();
                    sent++;
                }
            }
        }
        p.edit().putLong("last_ss_cars_scan", System.currentTimeMillis()).apply();
    }

    private void scanCvJobs() {
        SharedPreferences p = getSharedPreferences("settings", MODE_PRIVATE);
        String token = p.getString("token", "").trim();
        String chatId = p.getString("chat_id", "").trim();
        if (token.isEmpty() || chatId.isEmpty()) return;
        Pattern vacancy = Pattern.compile("(?is)<a[^>]+href=[\\\"']([^\\\"']*/vacancy/[0-9]+/[^\\\"']+)[\\\"'][^>]*>(.*?)</a>");
        int sent = 0;
        int checked = 0;
        for (int offset = 0; offset <= 40 && checked < 40; offset += 20) {
            String listUrl = CV_JOBS_URL + (offset == 0 ? "" : "?offset=" + offset);
            String html = getPage(listUrl);
            if (html.isEmpty()) continue;
            Matcher m = vacancy.matcher(html);
            while (m.find() && sent < 40 && checked < 40) {
                String href = m.group(1);
                String title = clean(m.group(2));
                if (title.isEmpty()) continue;
                Matcher companyPart = Pattern.compile("/vacancy/[0-9]+/([^/?#]+)/").matcher(href);
                if (!companyPart.find()) continue;
                String companySlug = companyPart.group(1).replace('-', ' ');
                if (isRecruitmentAgency(companySlug)) continue;
                String url = href.startsWith("http") ? href : "https://www.cv.lv" + (href.startsWith("/") ? "" : "/") + href;
                String key = "cv_job_" + Integer.toHexString(url.hashCode());
                if (p.getBoolean(key, false)) continue;
                String detail = getPage(url);
                checked++;
                if (detail.isEmpty()) continue;
                String detailText = clean(detail);
                if (!detailText.toLowerCase(Locale.ROOT).contains("reģistrācijas numurs")) continue;
                if (isRecruitmentAgency(companySlug) || isRecruitmentAgency(detailText)) continue;
                if (sendTelegram(token, chatId, "Новая вакансия на CV.lv\\n" + title + "\\nКомпания: " + companySlug + "\\n" + url)) {
                    p.edit().putBoolean(key, true).apply();
                    sent++;
                }
            }
        }
        p.edit().putLong("last_cv_jobs_scan", System.currentTimeMillis()).apply();
    }

    private boolean sendTelegram(String token, String chatId, String message) {
        HttpURLConnection c = null;
        try {
            URL u = new URL("https://api.telegram.org/bot" + token + "/sendMessage");
            c = (HttpURLConnection) u.openConnection(); c.setRequestMethod("POST");
            c.setDoOutput(true); c.setConnectTimeout(15000); c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
            String body = "chat_id=" + URLEncoder.encode(chatId, "UTF-8") + "&text=" + URLEncoder.encode(message, "UTF-8");
            try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes("UTF-8")); }
            int status = c.getResponseCode();
            return status >= 200 && status < 300;
        } catch (Exception e) { return false; }
        finally { if (c != null) c.disconnect(); }
    }

    private String clean(String s) {
        return s.replaceAll("(?is)<[^>]+>", " ").replace("&nbsp;", " ").replace("&quot;", "\\\"")
            .replace("&amp;", "&").replace("&#39;", "'").replaceAll("\\s+", " ").trim();
    }

    private boolean isRecruitmentAgency(String s) {
        String x = s.toLowerCase(Locale.ROOT);
        String[] blocked = {"personāla atlases", "personāla atlase", "darba iekārtošanas", "darbā iekārtošanas", "darbinieku atlase", "personāla noma", "atlases uzņēmums", "darbā iekārtošanas pakalpojumi",
            "recruitment agency", "staffing agency", "personnel selection", "hr agency", "cv-online recruitment", "cv online recruitment", "cv-online-recruitment", "recruitment.lv", "visidarbi", "stafferty", "admin group", "кадров", "агентств", "посредник"};
        for (String word : blocked) if (x.contains(word)) return true;
        return false;
    }

    private long nextDelayMillis() {
        Calendar c = Calendar.getInstance();
        int hour = c.get(Calendar.HOUR_OF_DAY), minute = c.get(Calendar.MINUTE), second = c.get(Calendar.SECOND);
        int now = hour * 3600 + minute * 60 + second;
        int start, interval;
        if (hour >= 7 && hour < 19) { start = 7 * 3600; interval = 600; }
        else if (hour >= 19 && hour < 23) { start = 19 * 3600; interval = 7200; }
        else { start = 23 * 3600; interval = 14400; }
        int elapsed = now >= start ? now - start : 86400 - start + now;
        return (((elapsed / interval) + 1) * interval - elapsed) * 1000L;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Мониторинг SS.COM", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }
    @Override public void onDestroy() { serviceStopped = true; if (handler != null && ticker != null) handler.removeCallbacks(ticker); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}