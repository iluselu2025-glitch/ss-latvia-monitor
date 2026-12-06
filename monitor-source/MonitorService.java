package lv.ssmonitor.app;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import org.json.JSONArray;
import org.json.JSONObject;

public class MonitorService extends Service {
    private Handler handler;
    private Runnable ticker;
    private volatile boolean scanInProgress = false;
    private volatile boolean serviceStopped = false;
    private static final String CHANNEL = "ss_monitor";
    private static final String JOBS_URL = "https://www.ss.com/lv/work/are-required/";
    private static final String CARS_URL = "https://www.ss.com/lv/transport/cars/sell/";
    private static final String CV_JOBS_URL = "https://www.cv.lv/lv/search-landing/job-ads";
    private static final String CVK_JOBS_URL = "https://www.cvkeskus.ee/toopakkumised";
    private static final String TOOTUKASSA_JOBS_URL = "https://www.tootukassa.ee/en/joboffers";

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
                        if (!serviceStopped) scanCvKeskusJobs();
                        if (!serviceStopped) scanTootukassaJobs();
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
        Pattern a = Pattern.compile("(?is)<a[^>]+href=[\\\"']([^\\\"']*/msg/lv/work/are-required/[^\\\"']+)[\\\"'][^>]*>(.*?)</a>");
        int sent = 0;
        int checked = 0;
        for (int page = 0; page < 3 && checked < 40; page++) {
            String pageUrl = page == 0 ? JOBS_URL : JOBS_URL + "page" + (page + 1) + ".html";
            String html = getPage(pageUrl);
            if (html.isEmpty()) continue;
            Matcher m = a.matcher(html);
            while (m.find() && sent < 40 && checked < 40) {
                String href = m.group(1), title = clean(m.group(2));
                if (title.isEmpty() || isRecruitmentAgency(title)) continue;
                String url = href.startsWith("http") ? href : "https://www.ss.com" + (href.startsWith("/") ? "" : "/") + href;
                String key = "ss_job_" + Integer.toHexString(url.hashCode());
                if (p.getBoolean(key, false)) continue;
                String detail = getPage(url);
                checked++;
                String detailText = clean(detail);
                if (detail.isEmpty() || !isDirectEmployer(detail) || !isLatviaTargetJob(title + " " + detailText) || isRecruitmentAgency(detailText)) continue;
                if (sendTelegram(token, chatId, "Новая вакансия на SS.COM\n" + title + "\n" + url)) {
                    p.edit().putBoolean(key, true).apply();
                    sent++;
                }
            }
        }
        p.edit().putLong("last_ss_jobs_scan", System.currentTimeMillis()).apply();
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
                if (amount < 1 || amount > 999 || text.toLowerCase(Locale.ROOT).contains("pērku")) continue;
                String url = href.startsWith("http") ? href : "https://www.ss.com" + (href.startsWith("/") ? "" : "/") + href;
                String key = "ss_car_" + Integer.toHexString(url.hashCode());
                if (p.getBoolean(key, false)) continue;
                if (sendTelegram(token, chatId, "Новый автомобиль на SS.COM — " + amount + " €\n" + text + "\n" + url)) {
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
                if (isRecruitmentAgency(companySlug) || isRecruitmentAgency(detailText) || !isLatviaTargetJob(title + " " + detailText)) continue;
                if (sendTelegram(token, chatId, "Новая вакансия на CV.lv\n" + title + "\nКомпания: " + companySlug + "\n" + url)) {
                    p.edit().putBoolean(key, true).apply();
                    sent++;
                }
            }
        }
        p.edit().putLong("last_cv_jobs_scan", System.currentTimeMillis()).apply();
    }


    private boolean isDriverVacancy(String text) {
        String x = text.toLowerCase(Locale.ROOT).replace('ё', 'е');
        boolean driver = x.matches("(?s).*(\\b(vadit[aā]j[as]|autovadit[aā]j[as]|vadītāj[as]|autovadītāj[as]|soferis|šoferis|autojuht|veokijuht|bussijuht|driver|truck driver|van driver|lorry driver|водител[ья]|шофер|доставщик)\\b).*");
        if (!driver) return false;
        // Reject CE / C+E requirements, including common Latvian and Estonian wording.
        if (x.matches("(?s).*(\\bce\\b|c\\s*\\+\\s*e|c\\s*ja\\s*e|c\\s*ja\\s*e-kategooria|ce-kategooria|c\\s*\\+\\s*\\\\(e\\\\)).*")) return false;
        return true;
    }


    private boolean isLatviaTargetJob(String text) {
        String x = text.toLowerCase(Locale.ROOT);
        if (x.matches("(?s).*(\\bvalka\\b|valkā|valkas novads|valkas).*")) return true;
        if (!x.matches("(?s).*(\\bvalmiera\\b|valmierā|valmieras novads|valmieras).*")) return false;
        return isBCDriverVacancy(text);
    }

    private boolean isBCDriverVacancy(String text) {
        if (!isDriverVacancy(text)) return false;
        String x = text.toLowerCase(Locale.ROOT);
        return x.matches("(?s).*(\\b[bc]\\s*[- ]?kategor(i|y|ia|ija|ooria)\\b|\\b[bc]\\s+category\\b|\\bcategory\\s+[bc]\\b|категори[ия]\\s*[bc]\\b|\\b[bc]\\s*категори[ия]).*");
    }

    private void scanCvKeskusJobs() {
        scanExternalDriverJobs(CVK_JOBS_URL, "cvkeskus_job", "CVKeskus.ee", "https://www.cvkeskus.ee",
            Pattern.compile("(?is)<a[^>]+href=\"([^\"]*-[0-9]{5,}[^\"]*)\"[^>]*>(.*?)</a>"));
    }

    private void scanTootukassaJobs() {
        scanExternalDriverJobs(TOOTUKASSA_JOBS_URL, "tootukassa_job", "Töötukassa", "https://www.tootukassa.ee",
            Pattern.compile("(?is)<a[^>]+href=\"([^\"]*(?:joboffers|toopakkum|vacanc|offer)[^\"]*)\"[^>]*>(.*?)</a>"));
    }

    private void scanExternalDriverJobs(String listUrl, String keyPrefix, String source, String base,
                                        Pattern linkPattern) {
        SharedPreferences p = getSharedPreferences("settings", MODE_PRIVATE);
        String token = p.getString("token", "").trim();
        String chatId = p.getString("chat_id", "").trim();
        if (token.isEmpty() || chatId.isEmpty()) return;
        String html = getPage(listUrl);
        if (html.isEmpty()) return;
        Matcher m = linkPattern.matcher(html);
        int checked = 0, sent = 0;
        while (m.find() && checked < 40 && sent < 20) {
            String href = m.group(1), title = clean(m.group(2));
            if (title.isEmpty() || !isDriverVacancy(title) || isRecruitmentAgency(title)) continue;
            String url = href.startsWith("http") ? href : base + (href.startsWith("/") ? "" : "/") + href;
            String key = keyPrefix + "_" + Integer.toHexString(url.hashCode());
            if (p.getBoolean(key, false)) continue;
            String detail = getPage(url);
            checked++;
            if (detail.isEmpty()) continue;
            String detailText = clean(detail);
            if (!isDriverVacancy(title + " " + detailText) || isRecruitmentAgency(detailText)) continue;
            if (sendTelegram(token, chatId, "Вакансия водителя — " + source + "\n" + title + "\n" + url)) {
                p.edit().putBoolean(key, true).apply();
                sent++;
            }
        }
        p.edit().putLong("last_" + keyPrefix + "_scan", System.currentTimeMillis()).apply();
    }

    private boolean sendTelegram(String token, String chatId, String message) {
        HttpURLConnection c = null;
        try {
            URL u = new URL("https://api.telegram.org/bot" + token + "/sendMessage");
            c = (HttpURLConnection) u.openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

            JSONObject payload = new JSONObject();
            payload.put("chat_id", chatId);
            payload.put("text", message);

            // Find a listing URL anywhere in the message, not only on its final line.
            Matcher urlMatcher = Pattern.compile("https?://[^\\s<>\\\"]+").matcher(message);
            if (urlMatcher.find()) {
                String listingUrl = urlMatcher.group().replaceAll("[),.]+$", "");
                JSONObject button = new JSONObject();
                button.put("text", "Открыть объявление");
                button.put("url", listingUrl);
                JSONArray row = new JSONArray();
                row.put(button);
                JSONArray keyboard = new JSONArray();
                keyboard.put(row);
                JSONObject markup = new JSONObject();
                markup.put("inline_keyboard", keyboard);
                payload.put("reply_markup", markup);
            }

            try (OutputStream os = c.getOutputStream()) {
                os.write(payload.toString().getBytes("UTF-8"));
            }
            int status = c.getResponseCode();
            InputStream response = status >= 200 && status < 400 ? c.getInputStream() : c.getErrorStream();
            if (response != null) {
                try (InputStream in = response; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[2048];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    String result = new String(out.toByteArray(), "UTF-8");
                    return status >= 200 && status < 300 && result.contains("\\"ok\\":true");
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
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