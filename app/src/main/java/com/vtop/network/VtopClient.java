package com.vtop.network;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;

import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.Headers;
import okhttp3.MediaType;
import okhttp3.Protocol;
import okio.Buffer;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import com.vtop.logic.CaptchaSolver;
import com.vtop.telemetry.Telemetry;
import com.vtop.telemetry.model.TelemetryModule;
import com.vtop.telemetry.model.TelemetryStatus;

@SuppressWarnings({"unused", "SpellCheckingInspection"})
public class VtopClient {

    private static final String TAG = "VTOP_CLIENT";
    private static final String BASE_URL = "https://vtop.vitap.ac.in/vtop";
    private static final long OTP_WAIT_TIMEOUT_SEC = 120;

    private static volatile OkHttpClient sharedClient = null;
    private static final Object AUTH_LOCK = new Object();

    private final OkHttpClient client;
    private final String username;
    private final String password;
    private String csrfToken;
    private String authorizedId;

    private final SharedPrefsCookieJar cookieJarInstance;
    private final String sessionTag;
    private final Context appContext;

    public String getCsrfToken() {
        return this.csrfToken;
    }

    public String getUsername() {
        return this.username;
    }

    public String getAuthorizedId() {
        return this.authorizedId;
    }

    public OkHttpClient getClient() {
        return this.client;
    }

    public interface OtpResolver {
        void submit(String otpCode);

        void cancel();

        default int getExpectedLength() {
            return 8;
        }
    }

    public interface StatusListener {
        void onStatusUpdate(String message);
    }

    public interface LoginListener extends StatusListener {
        void onOtpRequired(OtpResolver resolver);
    }

    public static class SharedPrefsCookieJar implements CookieJar {
        private static final String SEP = "|||";
        private final SharedPreferences prefs;
        private final Map<String, Cookie> memory = new ConcurrentHashMap<>();

        private static String cookieKey(Cookie c) {
            return c.name() + "@" + c.domain() + c.path();
        }

        public SharedPrefsCookieJar(Context ctx, String preferenceName) {
            prefs = ctx.getSharedPreferences(preferenceName, Context.MODE_PRIVATE);
            SharedPreferences.Editor ed = prefs.edit();
            boolean needsCleanup = false;
            long now = System.currentTimeMillis();

            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                try {
                    Object rawVal = entry.getValue();
                    if (!(rawVal instanceof String)) {
                        ed.remove(entry.getKey());
                        needsCleanup = true;
                        continue;
                    }
                    String[] p = ((String) rawVal).split(Pattern.quote(SEP));
                    if (p.length >= 8) {
                        Cookie.Builder builder = new Cookie.Builder().name(p[0]).value(p[1]).path(p[3]);
                        if (Boolean.parseBoolean(p[7])) builder.hostOnlyDomain(p[2]);
                        else builder.domain(p[2]);
                        if (Boolean.parseBoolean(p[4])) builder.secure();
                        if (Boolean.parseBoolean(p[5])) builder.httpOnly();
                        long expiresAt = Long.parseLong(p[6]);
                        if (expiresAt != Long.MIN_VALUE) builder.expiresAt(expiresAt);
                        Cookie c = builder.build();

                        if (expiresAt == Long.MIN_VALUE || expiresAt >= now) {
                            memory.put(cookieKey(c), c);
                        } else {
                            ed.remove(entry.getKey());
                            needsCleanup = true;
                        }
                    } else {
                        ed.remove(entry.getKey());
                        needsCleanup = true;
                    }
                } catch (Exception ignored) {
                    ed.remove(entry.getKey());
                    needsCleanup = true;
                }
            }
            if (needsCleanup) ed.apply();
        }

        @Override
        public void saveFromResponse(@NonNull HttpUrl url, @NonNull List<Cookie> cookies) {
            SharedPreferences.Editor ed = prefs.edit();
            long now = System.currentTimeMillis();

            for (Cookie c : cookies) {
                memory.put(cookieKey(c), c);
                String s = c.name() + SEP + c.value() + SEP + c.domain() + SEP + c.path()
                        + SEP + c.secure() + SEP + c.httpOnly() + SEP + c.expiresAt() + SEP + c.hostOnly();
                ed.putString(cookieKey(c), s);
            }

            List<String> expiredKeys = new ArrayList<>();
            for (Map.Entry<String, Cookie> entry : memory.entrySet()) {
                Cookie c = entry.getValue();
                if (c.expiresAt() != Long.MIN_VALUE && c.expiresAt() < now) {
                    ed.remove(entry.getKey());
                    expiredKeys.add(entry.getKey());
                }
            }
            for (String k : expiredKeys) {
                memory.remove(k);
            }
            ed.apply();
        }

        @NonNull
        @Override
        public List<Cookie> loadForRequest(@NonNull HttpUrl url) {
            List<Cookie> valid = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (Cookie c : memory.values()) {
                if ((c.expiresAt() == Long.MIN_VALUE || c.expiresAt() >= now) && c.matches(url)) {
                    valid.add(c);
                }
            }
            return valid;
        }

        public void clear() {
            memory.clear();
            prefs.edit().clear().apply();
        }
    }

    public VtopClient(Context context, String username, String password) {
        this(context, username, password, "DEFAULT");
    }

    public VtopClient(Context context, String username, String password, String cookieNamespace) {
        this.username = username == null ? "" : username.trim();
        this.password = password == null ? "" : password.trim();
        this.authorizedId = this.username;
        this.sessionTag = (cookieNamespace == null || cookieNamespace.trim().isEmpty())
                ? "DEFAULT"
                : cookieNamespace.trim().toUpperCase(Locale.ENGLISH);
        this.appContext = context.getApplicationContext();

        String prefsName = "DEFAULT".equals(this.sessionTag) ? "VTOP_COOKIES" : "VTOP_COOKIES_" + this.sessionTag;
        this.cookieJarInstance = new SharedPrefsCookieJar(this.appContext, prefsName);

        if (sharedClient == null) {
            synchronized (VtopClient.class) {
                if (sharedClient == null) {
                    sharedClient = getUnsafeOkHttpClientBuilder()
                            .connectTimeout(12, TimeUnit.SECONDS)
                            .readTimeout(30, TimeUnit.SECONDS)
                            .build();
                }
            }
        }

        this.client = sharedClient.newBuilder()
                .cookieJar(this.cookieJarInstance)
                .build();

        this.csrfToken = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE).getString(getCsrfPrefKey(), "");
    }

    private String getCsrfPrefKey() {
        return "DEFAULT".equals(sessionTag) ? "CSRF_TOKEN" : "CSRF_TOKEN_" + sessionTag;
    }

    public void setAuthorizedId(String authorizedId) {
        if (authorizedId != null && !authorizedId.trim().isEmpty()) {
            this.authorizedId = authorizedId.trim();
        }
    }

    public void reinitializeSession(Context context) {
        synchronized (AUTH_LOCK) {
            Log.i(TAG, "[SESSION] Reinitializing session & clearing cookies (" + sessionTag + ")");
            if (cookieJarInstance != null) cookieJarInstance.clear();
            csrfToken = "";
            context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE).edit().remove(getCsrfPrefKey()).apply();
        }
    }

    private void persistCsrf(Context ctx, String token) {
        if (token == null || token.isEmpty()) return;
        csrfToken = token;
        ctx.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE).edit().putString(getCsrfPrefKey(), token).apply();
    }

    private String extractToken(String html) {
        if (html == null) return "";
        Matcher m = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"").matcher(html);
        return m.find() ? m.group(1) : "";
    }

    private String extractCaptchaBase64(String html) {
        if (html == null) return "";
        Matcher m = Pattern.compile("data:image/[^;]+;base64,([^\"']+)").matcher(html);
        return m.find() ? m.group(1) : "";
    }

    private void extractAndSetAuthorizedId(String html) {
        if (html == null) return;
        Matcher m1 = Pattern.compile("id=\"authorizedIDX\" value=\"([^\"]+)\"").matcher(html);
        if (m1.find()) {
            String g1 = m1.group(1);
            if (g1 != null) {
                this.authorizedId = g1.trim().toUpperCase(Locale.ENGLISH);
                return;
            }
        }

        Matcher m2 = Pattern.compile("(?:let|var)\\s+id\\s*=\\s*['\"]([^'\"]+)['\"]").matcher(html);
        if (m2.find()) {
            String g2 = m2.group(1);
            if (g2 != null) {
                this.authorizedId = g2.trim().toUpperCase(Locale.ENGLISH);
                return;
            }
        }

        Matcher m3 = Pattern.compile("\\b\\d{2}[a-zA-Z]{3}\\d{4}\\b").matcher(html);
        if (m3.find()) {
            this.authorizedId = m3.group().toUpperCase(Locale.ENGLISH);
        }
    }

    private static String snippet(String text, int maxLen) {
        if (text == null) return "null";
        String compact = text.replaceAll("\\s+", " ").trim();
        return compact.length() <= maxLen ? compact : compact.substring(0, maxLen) + "...";
    }

    private static String sanitizeTelemetryBody(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String cleaned = raw
                .replaceAll("(?is)<head\\b[^>]*>.*?</head>", "")
                .replaceAll("(?is)<script\\b[^>]*>.*?</script>", "")
                .replaceAll("(?is)<style\\b[^>]*>.*?</style>", "")
                .replaceAll("data:image/[^;]+;base64,[A-Za-z0-9+/=\\r\\n]+", "data:image/[REDACTED_BASE64]")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) {
            cleaned = raw.replaceAll("\\s+", " ").trim();
        }
        return cleaned.length() <= 32768 ? cleaned : cleaned.substring(0, 32768) + "...";
    }

    private static String describeNetworkException(Throwable e) {
        if (e == null) return "Unknown network error";
        String type = e.getClass().getSimpleName();
        String msg = e.getMessage();
        String summary = (msg != null && !msg.trim().isEmpty()) ? (type + ": " + msg.trim()) : type;
        Throwable cause = e.getCause();
        if (cause != null && cause != e) {
            String causeType = cause.getClass().getSimpleName();
            String causeMsg = cause.getMessage();
            String causeSummary = (causeMsg != null && !causeMsg.trim().isEmpty())
                    ? (causeType + ": " + causeMsg.trim())
                    : causeType;
            if (!summary.contains(causeSummary)) {
                summary += " (" + causeSummary + ")";
            }
        }
        return summary;
    }

    private static void ensureParentDir(File file) {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            boolean created = parent.mkdirs();
            if (!created && !parent.exists()) {
                Log.w(TAG, "[FS] Could not create directory: " + parent.getAbsolutePath());
            }
        }
    }

    public boolean autoLogin(Context context, LoginListener listener) throws Exception {
        synchronized (AUTH_LOCK) {
            if (listener != null) listener.onStatusUpdate("Checking session...");
            String loginRedirectHtml;
            Request req = new Request.Builder().url(BASE_URL + "/content").get().build();
            try (Response res = client.newCall(req).execute()) {
                String body = res.body() != null ? res.body().string() : "";
                Log.d(TAG, "[ENDPOINT] GET /vtop/content -> HTTP " + res.code() + " | finalUrl=" + res.request().url() + " | len=" + body.length());
                if (res.isSuccessful() && body.contains("Sign out")) {
                    String token = extractToken(body);
                    if (!token.isEmpty()) {
                        persistCsrf(context, token);
                        extractAndSetAuthorizedId(body);
                        Log.i(TAG, "[AUTH] Session restored for authorizedID=" + authorizedId);
                        if (listener != null) listener.onStatusUpdate("Session restored");
                        return true;
                    }
                }
                loginRedirectHtml = body;
            } catch (Exception e) {
                Log.e(TAG, "[AUTH] Network error during autoLogin GET /vtop/content", e);
                throw new VtopException.SessionExpired("Network error: " + describeNetworkException(e));
            }
            return performLogin(context, listener, loginRedirectHtml);
        }
    }

    private boolean verifyAuthenticatedSession(Context context, LoginListener listener) {
        try {
            Request checkReq = new Request.Builder().url(BASE_URL + "/content").get().build();
            try (Response checkRes = client.newCall(checkReq).execute()) {
                String checkBody = checkRes.body() != null ? checkRes.body().string() : "";
                Log.d(TAG, "[ENDPOINT] GET /vtop/content (404 recovery check) -> HTTP " + checkRes.code() + " | finalUrl=" + checkRes.request().url() + " | len=" + checkBody.length());
                if (checkRes.isSuccessful() && checkBody.contains("Sign out")) {
                    String token = extractToken(checkBody);
                    if (!token.isEmpty()) {
                        persistCsrf(context, token);
                        extractAndSetAuthorizedId(checkBody);
                        Log.i(TAG, "[AUTH] Login succeeded despite 404 redirect; session verified for authorizedID=" + authorizedId);
                        if (listener != null) listener.onStatusUpdate("LOGIN_SUCCESS");
                        return true;
                    }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "[AUTH] Session verification after 404 redirect failed", e);
        }
        return false;
    }

    private String resolvePostOtpContent(String rawRedirectUrl) throws Exception {
        String targetUrl = rawRedirectUrl == null ? "" : rawRedirectUrl.trim();
        if (targetUrl.startsWith("/")) {
            targetUrl = targetUrl.startsWith("/vtop/")
                    ? "https://vtop.vitap.ac.in" + targetUrl
                    : BASE_URL + targetUrl;
        }
        if (targetUrl.isEmpty()) {
            targetUrl = BASE_URL + "/content";
        }

        String contentHtml;
        try (Response finalRes = client.newCall(new Request.Builder().url(targetUrl).get().build()).execute()) {
            contentHtml = finalRes.body() != null ? finalRes.body().string() : "";
            Log.d(TAG, "[ENDPOINT] GET " + targetUrl + " -> HTTP " + finalRes.code() + " | finalUrl=" + finalRes.request().url() + " | len=" + contentHtml.length());
        }

        if (!contentHtml.contains("Sign out")) {
            try (Response fallbackRes = client.newCall(new Request.Builder().url(BASE_URL + "/content").get().build()).execute()) {
                contentHtml = fallbackRes.body() != null ? fallbackRes.body().string() : "";
                Log.d(TAG, "[ENDPOINT] GET /vtop/content (post-OTP fallback) -> HTTP " + fallbackRes.code() + " | len=" + contentHtml.length());
            }
        }

        if (!contentHtml.contains("Sign out")) {
            Log.e(TAG, "[AUTH] Session not established after OTP. Snippet: " + snippet(contentHtml, 300));
            throw new VtopException.SessionExpired("Session not established after OTP");
        }
        return contentHtml;
    }

    private boolean handleSecurityOtpFlow(Context context, String loginHtml, Document parsedResp, LoginListener listener) throws Exception {
        Log.i(TAG, "[AUTH] Security OTP challenge detected");
        if (listener == null) {
            throw new VtopException.SessionExpired("OTP required but no active listener available.");
        }

        int detectedOtpLen = 8;
        try {
            Element otpInput = parsedResp.selectFirst("input#securityOtpCode, input#otpCode, input[name=otpCode]");
            if (otpInput != null && otpInput.hasAttr("maxlength")) {
                int parsedLen = Integer.parseInt(otpInput.attr("maxlength").trim());
                if (parsedLen >= 4 && parsedLen <= 16) detectedOtpLen = parsedLen;
            }
        } catch (Exception ignored) {
        }
        final int finalOtpLen = detectedOtpLen;
        Log.d(TAG, "[AUTH] Detected OTP expectedLength=" + finalOtpLen);

        listener.onStatusUpdate("OTP_REQUIRED");
        CountDownLatch latch = new CountDownLatch(1);
        final String[] otpHolder = new String[1];
        listener.onOtpRequired(new OtpResolver() {
            @Override
            public void submit(String otp) {
                otpHolder[0] = otp;
                latch.countDown();
            }

            @Override
            public void cancel() {
                latch.countDown();
            }

            @Override
            public int getExpectedLength() {
                return finalOtpLen;
            }
        });

        if (!latch.await(OTP_WAIT_TIMEOUT_SEC, TimeUnit.SECONDS)) {
            throw new VtopException.SessionExpired("OTP timed out.");
        }
        String otpCode = otpHolder[0];
        if (otpCode == null || otpCode.trim().isEmpty()) {
            throw new VtopException.SessionExpired("OTP cancelled");
        }

        String otpCsrf = extractToken(loginHtml);
        if (otpCsrf.isEmpty()) {
            otpCsrf = this.csrfToken;
        }

        RequestBody otpBody = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("otpCode", otpCode.trim())
                .addFormDataPart("_csrf", otpCsrf)
                .build();

        Request otpReq = new Request.Builder()
                .url(BASE_URL + "/validateSecurityOtp")
                .post(otpBody)
                .header("Origin", "https://vtop.vitap.ac.in")
                .header("Referer", BASE_URL + "/login/error")
                .header("Accept", "*/*")
                .header("X-Requested-With", "XMLHttpRequest")
                .build();

        try (Response otpRes = client.newCall(otpReq).execute()) {
            String responseBody = otpRes.body() != null
                    ? otpRes.body().string()
                    : "";

            JSONObject json = new JSONObject(responseBody);

            if (!"SUCCESS".equals(json.optString("status"))) {
                throw new VtopException.LoginOtpIncorrect(
                        "OTP failed: " + json.optString("message")
                );
            }

            String contentHtml = resolvePostOtpContent(json.optString("redirectUrl", ""));
            persistCsrf(context, extractToken(contentHtml));
            extractAndSetAuthorizedId(contentHtml);
            Log.i(TAG, "[AUTH] OTP login succeeded for authorizedID=" + authorizedId);
            listener.onStatusUpdate("LOGIN_SUCCESS");
            return true;
        }
    }

    private boolean performLogin(Context context, LoginListener listener, String initialLoginHtml) throws Exception {
        String loginHtml = initialLoginHtml != null ? initialLoginHtml : "";
        String base64Captcha = extractCaptchaBase64(loginHtml);
        String existingCsrf = extractToken(loginHtml);

        if (base64Captcha.isEmpty()) {
            if (existingCsrf.isEmpty()) {
                if (listener != null) listener.onStatusUpdate("Opening VTOP...");
                Request initReq = new Request.Builder().url(BASE_URL + "/open/page").get().build();
                try (Response res = client.newCall(initReq).execute()) {
                    String initHtml = res.body() != null ? res.body().string() : "";
                    Log.d(TAG, "[ENDPOINT] GET /vtop/open/page -> HTTP " + res.code() + " | finalUrl=" + res.request().url() + " | len=" + initHtml.length());
                    if (!res.isSuccessful())
                        throw new VtopException.SessionExpired("VTOP Server Error on init");
                    csrfToken = extractToken(initHtml);
                    if (csrfToken.isEmpty())
                        throw new VtopException.SessionExpired("CSRF token not found on open/page");
                    persistCsrf(context, csrfToken);
                }
            } else {
                persistCsrf(context, existingCsrf);
            }

            if (listener != null) listener.onStatusUpdate("Fetching captcha...");
            RequestBody setupBody = new FormBody.Builder().add("_csrf", csrfToken).add("flag", "VTOP").build();
            Request setupReq = new Request.Builder().url(BASE_URL + "/prelogin/setup").post(setupBody).build();
            try (Response res = client.newCall(setupReq).execute()) {
                loginHtml = res.body() != null ? res.body().string() : "";
                Log.d(TAG, "[ENDPOINT] POST /vtop/prelogin/setup -> HTTP " + res.code() + " | finalUrl=" + res.request().url() + " | len=" + loginHtml.length());
                if (!res.isSuccessful())
                    throw new VtopException.SessionExpired("Prelogin setup failed");
            }
        } else if (!existingCsrf.isEmpty()) {
            persistCsrf(context, existingCsrf);
        }

        String newCsrf = "";
        int attempts = 0;
        while (attempts < 5) {
            base64Captcha = extractCaptchaBase64(loginHtml);
            newCsrf = extractToken(loginHtml);
            if (!base64Captcha.isEmpty()) break;
            attempts++;
            Thread.sleep(350);
            try (Response retryRes = client.newCall(new Request.Builder().url(BASE_URL + "/login").get().build()).execute()) {
                loginHtml = retryRes.body() != null ? retryRes.body().string() : "";
                Log.d(TAG, "[ENDPOINT] GET /vtop/login (attempt " + attempts + ") -> HTTP " + retryRes.code() + " | len=" + loginHtml.length());
            }
        }
        if (base64Captcha.isEmpty()) throw new VtopException.SessionExpired("Captcha not found");
        if (!newCsrf.isEmpty()) persistCsrf(context, newCsrf);

        byte[] captchaBytes = Base64.decode(base64Captcha, Base64.DEFAULT);
        Bitmap bitmap = BitmapFactory.decodeByteArray(captchaBytes, 0, captchaBytes.length);
        String captchaAnswer = new CaptchaSolver(context).solve(bitmap);
        Log.d(TAG, "[AUTH] Captcha solved: " + captchaAnswer);
        if (listener != null) listener.onStatusUpdate("Captcha solved");

        FormBody.Builder loginForm = new FormBody.Builder()
                .add("_csrf", this.csrfToken)
                .add("username", username)
                .add("password", password)
                .add("captchaStr", captchaAnswer);

        Document loginDoc = Jsoup.parse(loginHtml);
        Element tsEl = loginDoc.selectFirst(".cf-turnstile");
        if (tsEl != null) {
            String siteKey = tsEl.attr("data-sitekey").trim();
            String action = tsEl.attr("data-action").trim();
            String cdata = tsEl.attr("data-cdata").trim();
            if (!siteKey.isEmpty()) {
                if (listener != null) listener.onStatusUpdate("Verifying with Cloudflare...");
                String tsToken = TurnstileSolver.solve(context, siteKey, action, cdata);
                if (!tsToken.isEmpty()) {
                    loginForm.add("cf-turnstile-response", tsToken);
                } else {
                    Log.w(TAG, "[AUTH] Turnstile solver returned empty token");
                    throw new VtopException.SessionExpired("Turnstile verification timed out.");
                }
            }
        }

        RequestBody loginBody = loginForm.build();
        Request loginReq = new Request.Builder()
                .url(BASE_URL + "/login")
                .post(loginBody)
                .header("Referer", BASE_URL + "/login")
                .header("Origin", "https://vtop.vitap.ac.in")
                .build();

        try (Response res = client.newCall(loginReq).execute()) {
            String resp = res.body() != null ? res.body().string() : "";
            String finalUrl = res.request().url().toString();
            Log.d(TAG, "[ENDPOINT] POST /vtop/login -> HTTP " + res.code() + " | finalUrl=" + finalUrl + " | len=" + resp.length());

            if (finalUrl.contains("/content") || resp.contains("Sign out")) {
                if (resp.contains("Unable to process") || resp.length() < 1500) {
                    Log.w(TAG, "[AUTH] WAF blocked login response: " + snippet(resp, 300));
                    throw new VtopException.WafBlocked("Session blocked by VTOP Firewall");
                }
                persistCsrf(context, extractToken(resp));
                extractAndSetAuthorizedId(resp);
                Log.i(TAG, "[AUTH] Direct login succeeded for authorizedID=" + authorizedId);
                if (listener != null) listener.onStatusUpdate("LOGIN_SUCCESS");
                return true;
            }

            if (res.code() == 404 || resp.trim().isEmpty()) {
                Log.w(TAG, "[AUTH] VTOP returned HTTP " + res.code() + " after login submit (finalUrl=" + finalUrl + "); verifying /vtop/content");
                if (verifyAuthenticatedSession(context, listener)) {
                    return true;
                }
                throw new VtopException.SessionExpired("Transient 404 after login submit");
            }

            Document parsedResp = Jsoup.parse(resp);

            StringBuilder alertBuilder = new StringBuilder();
            for (Element el : parsedResp.select(".alert, .alert-danger, .text-danger, #errorMsg, .error-message, span[style*=red], p[style*=red]")) {
                alertBuilder.append(' ').append(el.text());
            }
            String alertText = alertBuilder.toString().replaceAll("\\s+", " ").trim().toLowerCase(Locale.ENGLISH);
            String bodyText = parsedResp.body().text().replaceAll("\\s+", " ").trim().toLowerCase(Locale.ENGLISH);

            if (alertText.contains("invalid captcha") || bodyText.contains("invalid captcha")) {
                throw new VtopException.CaptchaFailed("Invalid captcha.");
            }

            if (alertText.contains("invalid login") || alertText.contains("invalid password") || alertText.contains("invalid username") || alertText.contains("invalid userid")
                    || bodyText.contains("invalid login") || bodyText.contains("invalid password") || bodyText.contains("invalid username") || bodyText.contains("invalid userid")) {
                throw new VtopException.InvalidCredentials("Invalid username or password.");
            }

            if (alertText.contains("maximum fail attempts reached") || alertText.contains("use forgot password")
                    || bodyText.contains("maximum fail attempts reached") || bodyText.contains("use forgot password")) {
                throw new VtopException.AuthenticationFailed("Account locked. Maximum failed attempts reached.");
            }

            Element otpInputEl = parsedResp.selectFirst("input#securityOtpCode, input#otpCode, input[name=otpCode]");
            Element bodyContentEl = parsedResp.selectFirst("#bodyContent");
            boolean isLoginFormHidden = bodyContentEl != null
                    && bodyContentEl.attr("style").replaceAll("\\s+", "").toLowerCase(Locale.ENGLISH).contains("display:none");
            boolean isOtpPendingFlag = Pattern.compile("securityOtpPending\\s*=\\s*['\"]?true['\"]?", Pattern.CASE_INSENSITIVE).matcher(resp).find();
            boolean isOtpInputVisible = otpInputEl != null
                    && !otpInputEl.attr("style").replaceAll("\\s+", "").toLowerCase(Locale.ENGLISH).contains("display:none")
                    && (isLoginFormHidden || parsedResp.selectFirst("form#vtopLoginForm") == null);

            if (isOtpPendingFlag || isOtpInputVisible) {
                return handleSecurityOtpFlow(context, resp, parsedResp, listener);
            }

            Log.w(TAG, "[AUTH] Non-authenticated login response | finalUrl=" + finalUrl + " | alertText=\"" + alertText + "\" | bodySnippet=\"" + snippet(bodyText, 260) + "\"");

            boolean explicitLock = alertText.contains("locked") || alertText.contains("suspended")
                    || bodyText.contains("account is locked")
                    || bodyText.contains("account has been locked")
                    || bodyText.contains("user is locked")
                    || bodyText.contains("account suspended")
                    || bodyText.contains("maximum invalid");
            if (explicitLock) {
                throw new VtopException.AuthenticationFailed("Account locked or suspended.");
            }

            if (finalUrl.contains("login/error")) {
                if (verifyAuthenticatedSession(context, listener)) {
                    return true;
                }
                if (bodyText.contains("captcha")) {
                    throw new VtopException.CaptchaFailed("Invalid captcha.");
                }
                throw new VtopException.SessionExpired("Transient login error redirect");
            }

            throw new VtopException.CaptchaFailed("Captcha incorrect or session expired.");
        }
    }

    public String fetchContentPageRawHtml() {
        try {
            Request request = new Request.Builder().url(BASE_URL + "/content").get().build();
            try (Response response = client.newCall(request).execute()) {
                String body = response.body() != null ? response.body().string() : "";
                Log.d(TAG, "[ENDPOINT] GET /vtop/content -> HTTP " + response.code() + " | len=" + body.length());
                if (response.isSuccessful()) return body;
            }
        } catch (Exception e) {
            Log.e(TAG, "[ENDPOINT] GET /vtop/content exception", e);
        }
        return "";
    }

    private RequestBody withFreshCsrf(RequestBody body) {
        if (body instanceof FormBody) {
            FormBody old = (FormBody) body;
            FormBody.Builder nb = new FormBody.Builder();
            boolean hadCsrf = false;
            for (int i = 0; i < old.size(); i++) {
                String name = old.name(i);
                if ("_csrf".equals(name)) {
                    nb.add(name, csrfToken);
                    hadCsrf = true;
                } else {
                    nb.add(name, old.value(i));
                }
            }
            if (!hadCsrf) nb.add("_csrf", csrfToken);
            return nb.build();
        }
        return body;
    }

    private String executeWafFetch(String endpoint, RequestBody body, String refererPath) {
        return executeWafFetch(endpoint, body, refererPath, true);
    }

    private String executeWafFetch(String endpoint, RequestBody body, String refererPath, boolean allowRetry) {
        long start = SystemClock.elapsedRealtime();
        Request req = new Request.Builder()
                .url(BASE_URL + endpoint)
                .post(body)
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", BASE_URL + refererPath)
                .header("Origin", "https://vtop.vitap.ac.in")
                .build();
        try (Response res = client.newCall(req).execute()) {
            String html = res.body() != null ? res.body().string() : "";
            long elapsed = SystemClock.elapsedRealtime() - start;
            boolean invalidPage = res.code() == 404
                    || html.contains("Whitelabel Error Page")
                    || html.contains("VTOP Login")
                    || html.contains("captchaStr")
                    || html.contains("cf-turnstile");
            Log.d(TAG, "[ENDPOINT] POST /vtop" + endpoint + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | len=" + html.length() + " | invalid=" + invalidPage);
            if (invalidPage) {
                if (allowRetry && !username.isEmpty() && !password.isEmpty()) {
                    Log.i(TAG, "[AUTH] Expired session on " + endpoint + " — re-logging in and retrying once...");
                    try {
                        reinitializeSession(appContext);
                        if (autoLogin(appContext, null)) {
                            return executeWafFetch(endpoint, withFreshCsrf(body), refererPath, false);
                        }
                    } catch (Exception loginEx) {
                        Log.w(TAG, "[AUTH] Auto re-login failed on retry: " + loginEx.getMessage());
                    }
                }
                return null;
            }
            return html;
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - start;
            Log.e(TAG, "[ENDPOINT] POST /vtop" + endpoint + " FAILED after " + elapsed + "ms", e);
            return null;
        }
    }

    private String getGmtTimestamp() {
        SimpleDateFormat sdf = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.ENGLISH);
        sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
        return sdf.format(new Date());
    }

    private void activateMenu(String menuEndpoint) {
        try {
            RequestBody body = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("verifyMenu", "true")
                    .add("authorizedID", authorizedId)
                    .add("nocache", "@(" + System.currentTimeMillis() + ")")
                    .build();
            executeWafFetch(menuEndpoint, body, "/content");
        } catch (Exception e) {
            Log.e(TAG, "[ENDPOINT] activateMenu(" + menuEndpoint + ") exception", e);
        }
    }

    public String fetchProfileRawHtml(StatusListener listener) {
        Log.d(TAG, "[FETCH] Student Profile for ID: " + authorizedId);
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("verifyMenu", "true")
                .add("authorizedID", authorizedId)
                .add("nocache", "@(" + System.currentTimeMillis() + ")")
                .build();
        return executeWafFetch("/studentsRecord/StudentProfileAllView", body, "/content");
    }

    public List< Map<String, String> > parseSemestersFromHtml(String html) {
        List< Map<String, String> > semesterList = new ArrayList<>();
        if (html == null || html.isEmpty()) return semesterList;
        try {
            Document doc = Jsoup.parse(html);
            Elements options = doc.select("select#semesterSubId option");
            for (Element opt : options) {
                String id = opt.attr("value").trim();
                String name = opt.text().trim();
                if (!id.isEmpty() && !name.toLowerCase(Locale.ENGLISH).contains("choose")) {
                    Map<String, String> map = new HashMap<>();
                    map.put("id", id);
                    map.put("name", name);
                    semesterList.add(map);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "parseSemestersFromHtml exception", e);
        }
        return semesterList;
    }

    public List< Map<String, String> > fetchSemesters() {
        List< Map<String, String> > semesterList = new ArrayList<>();
        try {
            RequestBody body = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("verifyMenu", "true")
                    .add("authorizedID", authorizedId)
                    .add("nocache", "@(" + System.currentTimeMillis() + ")")
                    .build();
            String html = executeWafFetch("/academics/common/StudentTimeTable", body, "/content");
            semesterList.addAll(parseSemestersFromHtml(html));
            Log.d(TAG, "[FETCH] fetchSemesters -> count=" + semesterList.size());
        } catch (Exception e) {
            Log.e(TAG, "fetchSemesters exception", e);
        }
        return semesterList;
    }

    public String fetchTimetableRawHtml(String semId, StatusListener listener) {
        activateMenu("/academics/common/StudentTimeTable");
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("semesterSubId", semId)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/processViewTimeTable", body, "/academics/common/StudentTimeTable");
    }

    public String fetchAttendanceRawHtml(String semId, StatusListener listener) {
        activateMenu("/academics/common/StudentAttendance");
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("semesterSubId", semId)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/processViewStudentAttendance", body, "/academics/common/StudentAttendance");
    }

    public String fetchBiometricLogRawHtml(String dateDdMmYyyy, boolean activateFirst) {
        if (activateFirst) {
            activateMenu("/academics/biometriclogdisplay");
        }
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("fromDate", dateDdMmYyyy)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/getStudBioHistory", body, "/content?");
    }

    public String fetchBiometricLogRawHtml(String dateDdMmYyyy) {
        return fetchBiometricLogRawHtml(dateDdMmYyyy, true);
    }

    public String fetchMarksRawHtml(String semId, StatusListener listener) {
        activateMenu("/examinations/StudentMarkView");
        RequestBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("authorizedID", authorizedId)
                .addFormDataPart("semesterSubId", semId)
                .addFormDataPart("_csrf", csrfToken)
                .build();
        return executeWafFetch("/examinations/doStudentMarkView", body, "/examinations/StudentMarkView");
    }

    public String fetchGradesRawHtml(String semId, StatusListener listener) {
        activateMenu("/examinations/examGradeView/StudentGradeView");
        RequestBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("authorizedID", authorizedId)
                .addFormDataPart("semesterSubId", semId)
                .addFormDataPart("_csrf", csrfToken)
                .build();
        return executeWafFetch("/examinations/examGradeView/doStudentGradeView", body, "/examinations/examGradeView/StudentGradeView");
    }

    public String fetchGradeViewDetailsRawHtml(String semId, String courseId) {
        RequestBody body = new FormBody.Builder()
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .add("semesterSubId", semId)
                .add("courseId", courseId)
                .add("_csrf", csrfToken)
                .build();
        return executeWafFetch("/examinations/examGradeView/getGradeViewDetails", body, "/content?");
    }

    public String fetchHistoryRawHtml(StatusListener listener) {
        RequestBody body = new FormBody.Builder()
                .add("verifyMenu", "true")
                .add("authorizedID", authorizedId)
                .add("_csrf", csrfToken)
                .build();
        return executeWafFetch("/examinations/examGradeView/StudentGradeHistory", body, "/content");
    }

    public String fetchCreditsDistributionRawHtml() {
        RequestBody body = new FormBody.Builder()
                .add("registerNumber", authorizedId)
                .add("authorizedID", authorizedId)
                .add("_csrf", csrfToken)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/academics/common/CreditsDistributionDetails", body, "/content");
    }

    public String fetchBasketDistributionDetailRawHtml(String regOption) {
        long start = SystemClock.elapsedRealtime();
        try {
            HttpUrl base = HttpUrl.parse(BASE_URL + "/common/getBasketDistibution/");
            if (base == null) return null;
            HttpUrl builtUrl = base.newBuilder()
                    .addQueryParameter("regOption", regOption)
                    .addQueryParameter("registerNumber", authorizedId)
                    .addQueryParameter("authorizedID", authorizedId)
                    .addQueryParameter("x", getGmtTimestamp())
                    .addQueryParameter("_csrf", csrfToken)
                    .build();

            Request req = new Request.Builder()
                    .url(builtUrl)
                    .post(RequestBody.create(new byte[0], null))
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", BASE_URL + "/content?")
                    .header("Origin", "https://vtop.vitap.ac.in")
                    .build();

            try (Response res = client.newCall(req).execute()) {
                String html = res.body() != null ? res.body().string() : "";
                long elapsed = SystemClock.elapsedRealtime() - start;
                boolean invalidPage = res.code() == 404
                        || html.contains("Whitelabel Error Page")
                        || html.contains("VTOP Login")
                        || html.contains("captchaStr");
                Log.d(TAG, "[ENDPOINT] POST /vtop/common/getBasketDistibution/?regOption=" + regOption
                        + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | len=" + html.length());
                if (invalidPage) return null;
                return html;
            }
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - start;
            Log.e(TAG, "[ENDPOINT] POST /vtop/common/getBasketDistibution/ FAILED after " + elapsed + "ms", e);
            return null;
        }
    }

    public String fetchStudentCurriculumRawHtml() {
        RequestBody body = new FormBody.Builder()
                .add("verifyMenu", "true")
                .add("authorizedID", authorizedId)
                .add("_csrf", csrfToken)
                .add("nocache", "@(" + System.currentTimeMillis() + ")")
                .build();
        return executeWafFetch("/academics/common/Curriculum", body, "/content?");
    }

    public String fetchExamScheduleRawHtml(String semId, StatusListener listener) {
        activateMenu("/examinations/StudExamSchedule");
        RequestBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("authorizedID", authorizedId)
                .addFormDataPart("semesterSubId", semId)
                .addFormDataPart("_csrf", csrfToken)
                .build();
        return executeWafFetch("/examinations/doSearchExamScheduleForStudent", body, "/examinations/StudExamSchedule");
    }

    public String fetchAttendanceDetailRawHtml(String semId, String courseId, String courseType, String regNo, StatusListener listener) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("semesterSubId", semId)
                .add("courseId", courseId)
                .add("courseType", courseType)
                .add("authorizedID", regNo)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/processViewAttendanceDetail", body, "/processViewStudentAttendance");
    }

    public String fetchLeaveSelectionRawHtml(String regNo, StatusListener listener) {
        return postMenuWithAuth("/hostel/StudentLeaveSelection", regNo);
    }

    public String fetchGeneralOutingRawHtml(String regNo, StatusListener listener) {
        return postSubPageWithAuth("/hostel/StudentGeneralOuting", regNo);
    }

    public String fetchWeekendOutingRawHtml(String regNo, StatusListener listener) {
        return postMenuWithAuth("/hostel/StudentWeekendOuting", regNo);
    }

    public String fetchVacationOutingRawHtml(String regNo, StatusListener listener) {
        return postSubPageWithAuth("/hostel/StudentVacationRequest", regNo);
    }

    private String postMenuWithAuth(String endpoint, String authId) {
        long start = SystemClock.elapsedRealtime();
        try {
            RequestBody body = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("verifyMenu", "true")
                    .add("authorizedID", authId)
                    .add("nocache", "@(new Date().getTime())")
                    .build();
            Request req = new Request.Builder()
                    .url(BASE_URL + endpoint)
                    .post(body)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", BASE_URL + "/content?")
                    .header("Origin", "https://vtop.vitap.ac.in")
                    .build();
            try (Response res = client.newCall(req).execute()) {
                String html = res.body() != null ? res.body().string() : null;
                long elapsed = SystemClock.elapsedRealtime() - start;
                Log.d(TAG, "[ENDPOINT] POST /vtop" + endpoint + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | len=" + (html != null ? html.length() : 0));
                return html;
            }
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - start;
            Log.e(TAG, "[ENDPOINT] POST /vtop" + endpoint + " FAILED after " + elapsed + "ms", e);
            return null;
        }
    }

    private String postSubPageWithAuth(String endpoint, String authId) {
        long start = SystemClock.elapsedRealtime();
        try {
            RequestBody body = new FormBody.Builder()
                    .add("authorizedID", authId)
                    .add("_csrf", csrfToken)
                    .add("x", getGmtTimestamp())
                    .build();
            Request req = new Request.Builder()
                    .url(BASE_URL + endpoint)
                    .post(body)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .header("Referer", BASE_URL + "/content?")
                    .header("Origin", "https://vtop.vitap.ac.in")
                    .build();
            try (Response res = client.newCall(req).execute()) {
                String html = res.body() != null ? res.body().string() : null;
                long elapsed = SystemClock.elapsedRealtime() - start;
                Log.d(TAG, "[ENDPOINT] POST /vtop" + endpoint + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | len=" + (html != null ? html.length() : 0));
                return html;
            }
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - start;
            Log.e(TAG, "[ENDPOINT] POST /vtop" + endpoint + " FAILED after " + elapsed + "ms", e);
            return null;
        }
    }

    public String submitGeneralOuting(String place, String purpose, String fromDate, String toDate, String fromTime, String toTime) {
        return submitLeaveForm("/hostel/StudentGeneralOuting", "/hostel/saveGeneralOutingForm", place, purpose, fromDate, toDate, fromTime, toTime);
    }

    public String submitVacationOuting(String place, String purpose, String fromDate, String toDate, String fromTime, String toTime) {
        return submitLeaveForm("/hostel/StudentVacationRequest", "/hostel/saveVacationForm", place, purpose, fromDate, toDate, fromTime, toTime);
    }

    private String submitLeaveForm(
            String loadEndpoint,
            String saveEndpoint,
            String place,
            String purpose,
            String fromDate,
            String toDate,
            String fromTime,
            String toTime
    ) {
        try {
            postMenuWithAuth("/hostel/StudentLeaveSelection", authorizedId);
            RequestBody applyBody = new FormBody.Builder()
                    .add("authorizedID", authorizedId)
                    .add("_csrf", csrfToken)
                    .add("x", getGmtTimestamp())
                    .build();
            String html = executeWafFetch(loadEndpoint, applyBody, "/content?");
            Document doc = Jsoup.parse(html != null ? html : "");

            Element lockedBanner = doc.selectFirst(".locked-banner, .ls-blocked-card");
            if (lockedBanner != null && doc.selectFirst("form#outingForm") == null) {
                return "ERROR:" + lockedBanner.text().trim();
            }

            String name = doc.select("input#name").attr("value");
            String appNo = doc.select("input#applicationNo").attr("value");
            String gender = doc.select("input#gender").attr("value");
            String block = doc.select("input#hostelBlock").attr("value");
            String room = doc.select("input#roomNo").attr("value");

            if (appNo.isEmpty()) return "ERROR:Session Expired or Leave Portal Closed.";

            String[] outParts = (fromTime != null && fromTime.contains(":")) ? fromTime.split(":") : new String[]{"0", "0"};
            String[] inParts = (toTime != null && toTime.contains(":")) ? toTime.split(":") : new String[]{"0", "0"};
            String oh = String.format(Locale.US, "%02d", Integer.parseInt(outParts[0].trim()));
            String om = String.format(Locale.US, "%02d", Integer.parseInt(outParts[1].trim()));
            String ih = String.format(Locale.US, "%02d", Integer.parseInt(inParts[0].trim()));
            String im = String.format(Locale.US, "%02d", Integer.parseInt(inParts[1].trim()));

            MultipartBody body = new MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("authorizedID", authorizedId)
                    .addFormDataPart("LeaveId", "")
                    .addFormDataPart("regNo", authorizedId)
                    .addFormDataPart("name", name)
                    .addFormDataPart("applicationNo", appNo)
                    .addFormDataPart("gender", gender)
                    .addFormDataPart("hostelBlock", block)
                    .addFormDataPart("roomNo", room)
                    .addFormDataPart("placeOfVisit", place)
                    .addFormDataPart("purposeOfVisit", purpose)
                    .addFormDataPart("outDate", fromDate)
                    .addFormDataPart("outTimeHr", oh)
                    .addFormDataPart("outTimeMin", om)
                    .addFormDataPart("inDate", toDate)
                    .addFormDataPart("inTimeHr", ih)
                    .addFormDataPart("inTimeMin", im)
                    .addFormDataPart("_csrf", csrfToken)
                    .addFormDataPart("x", getGmtTimestamp())
                    .build();

            String res = executeWafFetch(saveEndpoint, body, "/content?");
            if (res != null) {
                Document resDoc = Jsoup.parse(res);

                Element jsonBom = resDoc.selectFirst("input#jsonBom");
                if (jsonBom != null && !jsonBom.attr("value").isEmpty() && !"null".equalsIgnoreCase(jsonBom.attr("value"))) {
                    return "ERROR:" + jsonBom.attr("value");
                }

                Element successFlag = resDoc.selectFirst("input#success");
                if (successFlag != null && !successFlag.attr("value").isEmpty() && !"null".equalsIgnoreCase(successFlag.attr("value"))) {
                    return "SUCCESS";
                }
            }
            return "ERROR:Unknown Error Occurred on VTOP servers.";
        } catch (Exception e) {
            Log.e(TAG, "submitLeaveForm(" + saveEndpoint + ") exception", e);
            return "ERROR:" + e.getMessage();
        }
    }

    public String submitWeekendOuting(String place, String purpose, String date, String time, String contact) {
        try {
            RequestBody applyBody = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("verifyMenu", "true")
                    .add("authorizedID", authorizedId)
                    .build();
            String html = executeWafFetch("/hostel/StudentWeekendOuting", applyBody, "/content");
            Document doc = Jsoup.parse(html != null ? html : "");

            String name = doc.select("input#name").attr("value");
            String appNo = doc.select("input#applicationNo").attr("value");
            String gender = doc.select("input#gender").attr("value");
            String block = doc.select("input#hostelBlock").attr("value");
            String room = doc.select("input#roomNo").attr("value");
            String parentContact = doc.select("input#parentContactNumber").attr("value");

            if (appNo.isEmpty()) return "ERROR:Session Expired. Form data not found.";

            MultipartBody body = new MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("authorizedID", authorizedId)
                    .addFormDataPart("BookingId", "")
                    .addFormDataPart("regNo", authorizedId)
                    .addFormDataPart("name", name)
                    .addFormDataPart("applicationNo", appNo)
                    .addFormDataPart("gender", gender)
                    .addFormDataPart("hostelBlock", block)
                    .addFormDataPart("roomNo", room)
                    .addFormDataPart("outPlace", place)
                    .addFormDataPart("purposeOfVisit", purpose)
                    .addFormDataPart("outingDate", date)
                    .addFormDataPart("outTime", time)
                    .addFormDataPart("contactNumber", contact)
                    .addFormDataPart("parentContactNumber", parentContact)
                    .addFormDataPart("_csrf", csrfToken)
                    .addFormDataPart("x", getGmtTimestamp())
                    .build();

            String res = executeWafFetch("/hostel/saveOutingForm", body, "/content?");
            if (res != null) {
                Document resDoc = Jsoup.parse(res);

                Element jsonBom = resDoc.selectFirst("input#jsonBom");
                if (jsonBom != null && !jsonBom.attr("value").isEmpty())
                    return "ERROR:" + jsonBom.attr("value");

                Element successFlag = resDoc.selectFirst("input#success");
                if (successFlag != null && !successFlag.attr("value").isEmpty()) return "SUCCESS";
            }
            return "ERROR:Unknown Error Occurred on VTOP servers.";
        } catch (Exception e) {
            Log.e(TAG, "submitWeekendOuting exception", e);
            return "ERROR:" + e.getMessage();
        }
    }

    public boolean downloadAndCacheOutpass(String bookingId, String outingType, String regNo, File outputFile) {
        long start = SystemClock.elapsedRealtime();
        try {
            boolean isWeekend = "WEEKEND".equalsIgnoreCase(outingType);
            String endpoint = isWeekend ? "/hostel/downloadOutingForm/" : "/hostel/downloadLeavePass/";
            HttpUrl parsedUrl = HttpUrl.parse(BASE_URL + endpoint + bookingId);
            if (parsedUrl == null) return false;

            FormBody.Builder formBuilder = new FormBody.Builder()
                    .add("authorizedID", regNo)
                    .add("_csrf", csrfToken);
            Request.Builder requestBuilder = new Request.Builder().url(parsedUrl);

            if (isWeekend) {
                requestBuilder.header("Referer", BASE_URL + "/hostel/StudentWeekendOuting")
                        .header("Origin", "https://vtop.vitap.ac.in");
            } else {
                formBuilder.add("x", getGmtTimestamp());
                requestBuilder.header("X-Requested-With", "XMLHttpRequest")
                        .header("Referer", BASE_URL + "/content?");
            }

            requestBuilder.post(formBuilder.build());

            try (Response res = client.newCall(requestBuilder.build()).execute()) {
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (res.isSuccessful() && res.body() != null) {
                    byte[] bytes = res.body().bytes();
                    boolean isPdf = bytes.length > 10 && new String(bytes, 0, 10).contains("%PDF");
                    Log.d(TAG, "[ENDPOINT] POST /vtop" + endpoint + bookingId + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | bytes=" + bytes.length + " | isPdf=" + isPdf);
                    if (isPdf) {
                        ensureParentDir(outputFile);
                        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                            fos.write(bytes);
                        }
                        return true;
                    }
                } else {
                    Log.w(TAG, "[ENDPOINT] POST /vtop" + endpoint + bookingId + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "downloadAndCacheOutpass exception", e);
        }
        return false;
    }

    public boolean downloadAndCacheOutpass(String bookingId, boolean isWeekend, String regNo, File outputFile) {
        return downloadAndCacheOutpass(bookingId, isWeekend ? "WEEKEND" : "GENERAL", regNo, outputFile);
    }

    public String deleteOuting(String id, String outingType) {
        try {
            boolean isWeekend = "WEEKEND".equalsIgnoreCase(outingType);
            boolean isVacation = "VACATION".equalsIgnoreCase(outingType);

            FormBody.Builder formBuilder = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("authorizedID", authorizedId)
                    .add("x", getGmtTimestamp());
            if (isWeekend) {
                formBuilder.add("BookingId", id);
            } else {
                formBuilder.add("LeaveId", id);
            }

            String endpoint;
            if (isWeekend) {
                endpoint = "/hostel/deleteBookingInfo";
            } else if (isVacation) {
                endpoint = "/hostel/deleteVacationInfo";
            } else {
                endpoint = "/hostel/deleteGeneralOutingInfo";
            }

            String res = executeWafFetch(endpoint, formBuilder.build(), "/content?");
            if (res != null) {
                Document resDoc = Jsoup.parse(res);

                Element jsonBom = resDoc.selectFirst("input#jsonBom");
                if (jsonBom != null && !jsonBom.attr("value").isEmpty() && !"null".equalsIgnoreCase(jsonBom.attr("value"))) {
                    return "ERROR:" + jsonBom.attr("value");
                }

                Element successFlag = resDoc.selectFirst("input#success");
                if (successFlag != null && !successFlag.attr("value").isEmpty() && !"null".equalsIgnoreCase(successFlag.attr("value"))) {
                    return "SUCCESS:" + successFlag.attr("value");
                }
                return "SUCCESS:Leave Cancelled!";
            }
            return "ERROR:Session expired or unable to cancel request.";
        } catch (Exception e) {
            Log.e(TAG, "deleteOuting exception", e);
            return "ERROR:" + e.getMessage();
        }
    }

    public String fetchCalendarSemestersRawHtml() {
        try {
            RequestBody previewBody = new FormBody.Builder()
                    .add("verifyMenu", "true")
                    .add("authorizedID", authorizedId)
                    .add("_csrf", csrfToken)
                    .add("nocache", "@(new Date().getTime())")
                    .build();
            return executeWafFetch("/academics/common/CalendarPreview", previewBody, "/content?");
        } catch (Exception e) {
            Log.e(TAG, "fetchCalendarSemestersRawHtml exception", e);
            return null;
        }
    }

    public String fetchCalendarMonthsRawHtml(String semId, String classGroupId) {
        try {
            RequestBody body = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("paramReturnId", "getListForSemester")
                    .add("semSubId", semId)
                    .add("classGroupId", classGroupId)
                    .add("authorizedID", authorizedId)
                    .add("x", getGmtTimestamp())
                    .build();
            return executeWafFetch("/getListForSemester", body, "/content?");
        } catch (Exception e) {
            Log.e(TAG, "fetchCalendarMonthsRawHtml exception", e);
            return null;
        }
    }

    public String fetchCalendarRawHtml(String semId, String calDate, String classGroupId) {
        return fetchCalendarRawHtml(semId, calDate, classGroupId, false);
    }

    public String fetchCalendarRawHtml(String semId, String calDate, String classGroupId, boolean activateFirst) {
        try {
            if (activateFirst) {
                RequestBody previewBody = new FormBody.Builder()
                        .add("verifyMenu", "true")
                        .add("authorizedID", authorizedId)
                        .add("_csrf", csrfToken)
                        .add("nocache", "@(new Date().getTime())")
                        .build();
                executeWafFetch("/academics/common/CalendarPreview", previewBody, "/content?");
            }

            RequestBody calendarBody = new FormBody.Builder()
                    .add("_csrf", csrfToken)
                    .add("calDate", calDate)
                    .add("semSubId", semId)
                    .add("classGroupId", classGroupId)
                    .add("authorizedID", authorizedId)
                    .add("x", getGmtTimestamp())
                    .build();
            String html = executeWafFetch("/processViewCalendar", calendarBody, "/content?");

            if (html == null) return null;
            if (html.contains("calendar-table")) return html;
            Log.e(TAG, "[CALENDAR] INVALID HTML. First 500 chars: " + html.substring(0, Math.min(500, html.length())));
            return null;
        } catch (Exception e) {
            Log.e(TAG, "[CALENDAR FETCH FAILED]", e);
            return null;
        }
    }

    public String fetchFacultiesRawHtml() {
        activateMenu("/hrms/employeeSearchForStudent");
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .add("empId", "")
                .build();
        return executeWafFetch("/hrms/EmployeeSearchForStudent", body, "/content?");
    }

    public String fetchFacultyDetailsRawHtml(String empId) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .add("empId", empId)
                .build();
        return executeWafFetch("/hrms/EmployeeSearch1ForStudent", body, "/content?");
    }

    public static class FacultyDetails {
        public final String email;
        public final String office;
        public final String research;

        public FacultyDetails(String email, String office, String research) {
            this.email = email;
            this.office = office;
            this.research = research;
        }
    }

    public FacultyDetails fetchFacultyDetails(String empId) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .add("empId", empId)
                .build();

        String html = executeWafFetch("/hrms/EmployeeSearch1ForStudent", body, "/content?");

        String email = null;
        String office = null;
        String research = null;

        if (html != null && !html.isEmpty()) {
            try {
                Document doc = Jsoup.parse(html);
                Element table = doc.selectFirst("table.table-bordered");

                if (table != null) {
                    for (Element row : table.select("tr")) {
                        Elements tds = row.select("td");
                        if (tds.size() >= 2) {
                            String headerText = tds.get(0).text().toLowerCase(Locale.ENGLISH).trim();
                            String valText = tds.get(1).text().trim();

                            if (headerText.contains("e-mail") || headerText.contains("email"))
                                email = valText;
                            else if (headerText.contains("cabin") || headerText.contains("office"))
                                office = valText;
                            else if (headerText.contains("research")) research = valText;
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "Error parsing faculty details for ID: " + empId, e);
            }
        }

        return new FacultyDetails(email, office, research);
    }

    public String fetchCoursePageSemestersRawHtml() {
        RequestBody body = new FormBody.Builder()
                .add("verifyMenu", "true")
                .add("authorizedID", authorizedId)
                .add("_csrf", csrfToken)
                .add("nocache", "@(" + System.currentTimeMillis() + ")")
                .build();
        return executeWafFetch("/academics/common/StudentCoursePage", body, "/content?");
    }

    public String fetchCoursesForCoursePageRawHtml(String semSubId) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("paramReturnId", "getCourseForCoursePage")
                .add("semSubId", semSubId)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/getCourseForCoursePage", body, "/content?");
    }

    public String fetchSlotSectionsRawHtml(String semSubId, String classId) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("classId", classId)
                .add("praType", "source")
                .add("paramReturnId", "getSlotIdForCoursePage")
                .add("semSubId", semSubId)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/getSlotIdForCoursePage", body, "/content?");
    }

    public String fetchCourseDetailRawHtml(String semSubId, String erpId, String classId) {
        RequestBody body = new FormBody.Builder()
                .add("_csrf", csrfToken)
                .add("semSubId", semSubId)
                .add("erpId", erpId)
                .add("classId", classId)
                .add("authorizedID", authorizedId)
                .add("x", getGmtTimestamp())
                .build();
        return executeWafFetch("/processViewStudentCourseDetail", body, "/content?");
    }

    public static class DownloadResult {
        public final boolean success;
        public final String serverFileName;
        public final String mimeType;
        public final String error;

        public DownloadResult(boolean success, String serverFileName, String mimeType, String error) {
            this.success = success;
            this.serverFileName = serverFileName;
            this.mimeType = mimeType;
            this.error = error;
        }
    }

    public DownloadResult downloadCourseMaterial(String relativePath, boolean isCoursePlan, String semSubId, String classId, File outputFile) {
        long start = SystemClock.elapsedRealtime();
        try {
            HttpUrl.Builder urlBuilder;
            if (isCoursePlan) {
                HttpUrl base = HttpUrl.parse(BASE_URL + "/academics/common/CoursePlanExcelDownload");
                if (base == null) return new DownloadResult(false, null, null, "Invalid URL");
                urlBuilder = base.newBuilder()
                        .addQueryParameter("semesterSubId", semSubId)
                        .addQueryParameter("classId", classId)
                        .addQueryParameter("authorizedID", authorizedId)
                        .addQueryParameter("x", getGmtTimestamp());
            } else {
                String cleanPath = relativePath.startsWith("/") ? relativePath : "/" + relativePath;
                HttpUrl base = HttpUrl.parse(BASE_URL + cleanPath);
                if (base == null) return new DownloadResult(false, null, null, "Invalid URL");
                urlBuilder = base.newBuilder()
                        .addQueryParameter("authorizedID", authorizedId)
                        .addQueryParameter("_csrf", csrfToken)
                        .addQueryParameter("x", getGmtTimestamp());
            }

            HttpUrl builtUrl = urlBuilder.build();
            Request req = new Request.Builder()
                    .url(builtUrl)
                    .get()
                    .header("Referer", BASE_URL + "/content?")
                    .build();

            try (Response res = client.newCall(req).execute()) {
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (!res.isSuccessful() || res.body() == null) {
                    Log.w(TAG, "[ENDPOINT] GET " + builtUrl.encodedPath() + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms");
                    return new DownloadResult(false, null, null, "HTTP " + res.code());
                }
                String contentType = res.header("Content-Type", "application/octet-stream");
                if (contentType != null && contentType.contains("text/html")) {
                    Log.w(TAG, "[ENDPOINT] GET " + builtUrl.encodedPath() + " returned HTML instead of file | duration=" + elapsed + "ms");
                    return new DownloadResult(false, null, null, "Session expired or file unavailable");
                }
                String disposition = res.header("Content-Disposition", "");
                String fileName = null;
                if (disposition != null) {
                    Matcher m = Pattern.compile("filename=\"?([^\";]+)\"?").matcher(disposition);
                    if (m.find()) {
                        String captured = m.group(1);
                        if (captured != null) fileName = captured.trim();
                    }
                }

                byte[] bytes = res.body().bytes();
                Log.d(TAG, "[ENDPOINT] GET " + builtUrl.encodedPath() + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | bytes=" + bytes.length + " | file=" + fileName);
                if (bytes.length == 0) return new DownloadResult(false, null, null, "Empty file");

                ensureParentDir(outputFile);
                try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                    fos.write(bytes);
                }
                return new DownloadResult(true, fileName, contentType, null);
            }
        } catch (Exception e) {
            Log.e(TAG, "downloadCourseMaterial exception", e);
            return new DownloadResult(false, null, null, e.getMessage());
        }
    }

    private static String buildFormPayload(FormBody fb) {
        StringBuilder payloadSb = new StringBuilder();
        for (int idx = 0; idx < fb.size(); idx++) {
            if (idx > 0) payloadSb.append("&");
            String k = fb.name(idx);
            String v = (k.toLowerCase(Locale.ENGLISH).contains("pass") || k.toLowerCase(Locale.ENGLISH).contains("otp"))
                    ? "***"
                    : fb.value(idx);
            payloadSb.append(k).append("=").append(v);
        }
        return payloadSb.toString();
    }

    private static String maskSensitiveBody(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return raw
                .replaceAll("(?i)(password|pass|pwd|otpcode|otp)=([^&\\r\\n]+)", "$1=***")
                .replaceAll("(?is)(name=\"(?:password|pass|pwd|otpCode|otp)\"\\r?\\n\\r?\\n)([^\\r\\n]+)", "$1***");
    }

    private static String formatRawRequest(Request request) {
        StringBuilder sb = new StringBuilder(512);
        HttpUrl url = request.url();
        String path = url.encodedPath();
        String query = url.encodedQuery();
        if (query != null && !query.isEmpty()) {
            path += "?" + query;
        }
        sb.append(request.method()).append(' ').append(path).append(" HTTP/1.1\r\n");
        sb.append("Host: ").append(url.host()).append("\r\n");

        Headers headers = request.headers();
        for (int i = 0; i < headers.size(); i++) {
            String name = headers.name(i);
            if ("Host".equalsIgnoreCase(name)) continue;
            sb.append(name).append(": ").append(headers.value(i)).append("\r\n");
        }
        sb.append("\r\n");

        RequestBody reqBody = request.body();
        if (reqBody != null) {
            try {
                MediaType mt = reqBody.contentType();
                String mtStr = mt != null ? mt.toString().toLowerCase(Locale.ENGLISH) : "";
                boolean isTextLike = mtStr.isEmpty()
                        || mtStr.contains("form")
                        || mtStr.contains("text")
                        || mtStr.contains("json")
                        || mtStr.contains("xml")
                        || mtStr.contains("javascript");

                if (isTextLike) {
                    Buffer buffer = new Buffer();
                    reqBody.writeTo(buffer);
                    String bodyStr = buffer.readString(StandardCharsets.UTF_8);
                    sb.append(maskSensitiveBody(bodyStr));
                } else {
                    long len = -1L;
                    try {
                        len = reqBody.contentLength();
                    } catch (Exception ignored) {
                    }
                    sb.append("[binary request body: ").append(mtStr).append(", ").append(len).append(" bytes]");
                }
            } catch (Exception e) {
                sb.append("[failed to read request body: ").append(e.getMessage()).append(']');
            }
        }
        return sb.toString();
    }

    private static String protocolToHttpVersion(Protocol protocol) {
        if (protocol == null) return "HTTP/1.1";
        switch (protocol) {
            case HTTP_1_0:
                return "HTTP/1.0";
            case HTTP_2:
                return "HTTP/2";
            case QUIC:
                return "HTTP/3";
            default:
                return "HTTP/1.1";
        }
    }

    private static String decodeResponseBody(Response response) throws Exception {
        // Cap peekBody to 512 KB so we never allocate/serialize multi-MB HTML into telemetry .jsonl
        byte[] rawBytes = response.peekBody(512L * 1024L).bytes();
        String cEnc = response.header("Content-Encoding");
        String decoded;
        if (cEnc != null && cEnc.toLowerCase(Locale.ENGLISH).contains("gzip")
                && rawBytes.length >= 2 && (rawBytes[0] & 0xFF) == 0x1F && (rawBytes[1] & 0xFF) == 0x8B) {
            try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(rawBytes));
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = gis.read(buf)) != -1) {
                    baos.write(buf, 0, n);
                    if (baos.size() >= 256 * 1024) break;
                }
                decoded = baos.toString("UTF-8");
            }
        } else {
            decoded = new String(rawBytes, StandardCharsets.UTF_8);
        }
        return sanitizeTelemetryBody(decoded);
    }

    private static String formatRawResponse(Response response) {
        StringBuilder sb = new StringBuilder(2048);
        sb.append(protocolToHttpVersion(response.protocol()))
                .append(' ')
                .append(response.code());
        String msg = response.message();
        if (!msg.isEmpty()) {
            sb.append(' ').append(msg);
        }
        sb.append("\r\n");

        Headers headers = response.headers();
        for (int i = 0; i < headers.size(); i++) {
            sb.append(headers.name(i)).append(": ").append(headers.value(i)).append("\r\n");
        }
        sb.append("\r\n");

        String cType = response.header("Content-Type", "");
        String cTypeLower = cType != null ? cType.toLowerCase(Locale.ENGLISH) : "";
        boolean isTextLike = cTypeLower.contains("text")
                || cTypeLower.contains("json")
                || cTypeLower.contains("xml")
                || cTypeLower.contains("html")
                || cTypeLower.contains("javascript")
                || cTypeLower.contains("x-www-form-urlencoded");

        if (isTextLike && response.body() != null) {
            try {
                sb.append(decodeResponseBody(response));
            } catch (Exception e) {
                sb.append("[failed to read/decode response body: ").append(e.getMessage()).append(']');
            }
        } else if (response.body() != null) {
            String cLen = response.header("Content-Length", "unknown");
            sb.append("[binary response body: ").append(cTypeLower.isEmpty() ? "unknown" : cTypeLower)
                    .append(", content-length=").append(cLen).append(']');
        }
        return sb.toString();
    }

    @SuppressLint("CustomX509TrustManager")
    private static OkHttpClient.Builder getUnsafeOkHttpClientBuilder() {
        try {
            final TrustManager[] trustAllCerts = new TrustManager[]{
                    new X509TrustManager() {
                        @SuppressLint("TrustAllX509TrustManager")
                        public void checkClientTrusted(X509Certificate[] c, String a) {
                        }

                        @SuppressLint("TrustAllX509TrustManager")
                        public void checkServerTrusted(X509Certificate[] c, String a) {
                        }

                        public X509Certificate[] getAcceptedIssuers() {
                            return new X509Certificate[]{};
                        }
                    }
            };
            final SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustAllCerts, new SecureRandom());
            OkHttpClient.Builder builder = new OkHttpClient.Builder();
            builder.sslSocketFactory(sslContext.getSocketFactory(), (X509TrustManager) trustAllCerts[0]);
            builder.hostnameVerifier((hostname, session) -> true);
            builder.addNetworkInterceptor(chain -> {
                Request original = chain.request();
                Request.Builder rb = original.newBuilder()
                        .removeHeader("User-Agent")
                        .addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36")
                        .addHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7")
                        .addHeader("Accept-Language", "en-US,en;q=0.9")
                        .addHeader("Upgrade-Insecure-Requests", "1")
                        .addHeader("sec-ch-ua", "\"Google Chrome\";v=\"123\", \"Not:A-Brand\";v=\"8\", \"Chromium\";v=\"123\"")
                        .addHeader("sec-ch-ua-mobile", "?0")
                        .addHeader("sec-ch-ua-platform", "\"Windows\"")
                        .addHeader("Sec-Fetch-Dest", "document")
                        .addHeader("Sec-Fetch-Mode", "navigate")
                        .addHeader("Sec-Fetch-Site", "same-origin")
                        .addHeader("Sec-Fetch-User", "?1")
                        .removeHeader("Connection")
                        .addHeader("Connection", "keep-alive");

                if ("XMLHttpRequest".equals(original.header("X-Requested-With"))) {
                    rb.removeHeader("Accept")
                            .addHeader("Accept", "*/*")
                            .header("Sec-Fetch-Mode", "cors")
                            .header("Sec-Fetch-Dest", "empty");
                }

                Request request = rb.build();
                long start = SystemClock.elapsedRealtime();

                Log.v(TAG, "[HTTP] --> " + request.method() + " " + request.url());
                if (Telemetry.INSTANCE.isEnabled()) {
                    Map<String, Object> meta = new HashMap<>();
                    meta.put("method", request.method());
                    meta.put("url", request.url().toString());
                    String query = request.url().encodedQuery();
                    if (query != null && !query.isEmpty()) {
                        meta.put("query", query);
                    }
                    meta.put("rawRequest", formatRawRequest(request));
                    Telemetry.INSTANCE.log(TelemetryStatus.INFO, "HTTP", request.method() + " " + request.url().encodedPath(), TelemetryModule.NETWORK, meta);
                }

                try {
                    Response response = chain.proceed(request);
                    long duration = SystemClock.elapsedRealtime() - start;
                    Log.v(TAG, "[HTTP] <-- " + response.code() + " " + request.method() + " " + request.url().encodedPath() + " (" + duration + "ms)");
                    if (Telemetry.INSTANCE.isEnabled()) {
                        Map<String, Object> meta = new HashMap<>();
                        meta.put("method", request.method());
                        meta.put("url", request.url().toString());
                        meta.put("status", response.code());
                        meta.put("durationMs", duration);
                        meta.put("finalUrl", response.request().url().toString());
                        String cType = response.header("Content-Type");
                        if (cType != null) meta.put("contentType", cType);
                        String cLen = response.header("Content-Length");
                        if (cLen != null) meta.put("contentLength", cLen);
                        String loc = response.header("Location");
                        if (loc != null) meta.put("redirectLocation", loc);
                        meta.put("rawRequest", formatRawRequest(response.request()));
                        meta.put("rawResponse", formatRawResponse(response));
                        Telemetry.INSTANCE.log(response.isSuccessful() ? TelemetryStatus.SUCCESS : TelemetryStatus.WARNING, "HTTP", request.method() + " " + request.url().encodedPath(), TelemetryModule.NETWORK, meta);
                    }
                    return response;
                } catch (Exception e) {
                    long duration = SystemClock.elapsedRealtime() - start;
                    String detail = describeNetworkException(e);
                    Log.e(TAG, "[HTTP] <-- ERR " + request.method() + " " + request.url().encodedPath() + " (" + duration + "ms): " + detail);
                    if (Telemetry.INSTANCE.isEnabled()) {
                        Map<String, Object> meta = new HashMap<>();
                        meta.put("method", request.method());
                        meta.put("url", request.url().toString());
                        meta.put("durationMs", duration);
                        meta.put("exception", e.getClass().getSimpleName());
                        if (e.getMessage() != null && !e.getMessage().trim().isEmpty()) {
                            meta.put("errorMessage", e.getMessage().trim());
                        }
                        if (e.getCause() != null && e.getCause() != e) {
                            meta.put("cause", describeNetworkException(e.getCause()));
                        }
                        meta.put("rawRequest", formatRawRequest(request));
                        Telemetry.INSTANCE.log(TelemetryStatus.ERROR, "HTTP", "<-- ERR " + request.method() + " " + request.url().encodedPath() + " (" + detail + ")", TelemetryModule.NETWORK, meta);
                    }
                    throw e;
                }
            });
            return builder;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public boolean downloadGradeHistoryPdf(File outputFile) {
        long start = SystemClock.elapsedRealtime();
        try {
            activateMenu("/examinations/examGradeView/StudentGradeHistory");
            RequestBody body = new FormBody.Builder()
                    .add("authorizedID", authorizedId)
                    .add("_csrf", csrfToken)
                    .build();

            Request req = new Request.Builder()
                    .url(BASE_URL + "/examinations/examGradeView/doDownloadStudentHistory")
                    .post(body)
                    .header("Origin", "https://vtop.vitap.ac.in")
                    .header("Referer", BASE_URL + "/content?")
                    .build();

            try (Response res = client.newCall(req).execute()) {
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (res.isSuccessful() && res.body() != null) {
                    byte[] bytes = res.body().bytes();
                    boolean isPdf = bytes.length > 10 && new String(bytes, 0, 10).contains("%PDF");
                    Log.d(TAG, "[ENDPOINT] POST /vtop/examinations/examGradeView/doDownloadStudentHistory -> HTTP " + res.code() + " | duration=" + elapsed + "ms | bytes=" + bytes.length + " | isPdf=" + isPdf);
                    if (isPdf) {
                        ensureParentDir(outputFile);
                        try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                            fos.write(bytes);
                        }
                        return true;
                    }
                } else {
                    Log.w(TAG, "[ENDPOINT] POST /vtop/examinations/examGradeView/doDownloadStudentHistory -> HTTP " + res.code() + " | duration=" + elapsed + "ms");
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "downloadGradeHistoryPdf exception", e);
        }
        return false;
    }

    public byte[] fetchProfileImageBytes(String regNo) {
        long start = SystemClock.elapsedRealtime();
        String targetId = (regNo != null && !regNo.trim().isEmpty())
                ? regNo.trim().toUpperCase(Locale.ENGLISH)
                : this.authorizedId;
        try {
            HttpUrl base = HttpUrl.parse(BASE_URL + "/users/image/");
            if (base == null) return null;
            HttpUrl builtUrl = base.newBuilder()
                    .addQueryParameter("id", targetId)
                    .build();

            Request req = new Request.Builder()
                    .url(builtUrl)
                    .get()
                    .header("Referer", BASE_URL + "/content?")
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .header("Sec-Fetch-Dest", "image")
                    .header("Sec-Fetch-Mode", "no-cors")
                    .build();

            try (Response res = client.newCall(req).execute()) {
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (!res.isSuccessful() || res.body() == null) {
                    Log.w(TAG, "[ENDPOINT] GET /vtop/users/image/?id=" + targetId + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms");
                    return null;
                }
                byte[] bytes = res.body().bytes();
                Log.d(TAG, "[ENDPOINT] GET /vtop/users/image/?id=" + targetId + " -> HTTP " + res.code() + " | duration=" + elapsed + "ms | bytes=" + bytes.length);
                return bytes.length > 0 ? bytes : null;
            }
        } catch (Exception e) {
            long elapsed = SystemClock.elapsedRealtime() - start;
            Log.e(TAG, "[ENDPOINT] GET /vtop/users/image/ FAILED after " + elapsed + "ms", e);
            return null;
        }
    }
}