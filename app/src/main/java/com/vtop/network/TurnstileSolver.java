package com.vtop.network;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@SuppressWarnings("SpellCheckingInspection")
public class TurnstileSolver {
    private static final String TAG = "TURNSTILE_SOLVER";
    private static final String SOLVER_URL = "https://vtop.vitap.ac.in/__turnstile__";
    private static final long ATTEMPT_TIMEOUT_SECONDS = 12L;
    private static final int MAX_ATTEMPTS = 2;

    @NonNull
    public static String solve(@Nullable Context context, @Nullable String siteKey, @Nullable String action, @Nullable String cdata) {
        if (context == null || siteKey == null || siteKey.trim().isEmpty()) {
            return "";
        }

        final Context appCtx = context.getApplicationContext();
        final String safeSiteKey = siteKey.trim();
        final String safeAction = action == null ? "" : action.trim();
        final String safeCdata = cdata == null ? "" : cdata.trim();

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String token = solveOnce(appCtx, safeSiteKey, safeAction, safeCdata, attempt);
            if (!token.isEmpty()) {
                return token;
            }
            if (attempt < MAX_ATTEMPTS) {
                Log.w(TAG, "Turnstile attempt " + attempt + " returned empty; retrying...");
                try {
                    Thread.sleep(400L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return "";
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private static String solveOnce(Context appCtx, String siteKey, String action, String cdata, int attempt) {
        final String html = buildSolverHtml(siteKey, action, cdata);

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicReference<String> tokenRef = new AtomicReference<>("");
        final AtomicReference<WebView> webViewRef = new AtomicReference<>();
        final AtomicReference<FrameLayout> hostRef = new AtomicReference<>();
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        final Runnable releaseLatch = () -> {
            if (finished.compareAndSet(false, true)) {
                latch.countDown();
            }
        };

        final Runnable watchdog = () -> {
            if (!finished.get()) {
                Log.w(TAG, "Turnstile script/challenge watchdog fired on attempt " + attempt);
                releaseLatch.run();
            }
        };

        mainHandler.post(() -> {
            try {
                CookieManager cookieManager = CookieManager.getInstance();
                cookieManager.setAcceptCookie(true);

                WebView webView = new WebView(appCtx);
                webViewRef.set(webView);
                cookieManager.setAcceptThirdPartyCookies(webView, true);

                WebSettings settings = webView.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setCacheMode(WebSettings.LOAD_DEFAULT);
                settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

                TurnstileBridge bridge = new TurnstileBridge(mainHandler, watchdog, tokenRef, releaseLatch, attempt);
                webView.addJavascriptInterface(bridge, "AndroidTurnstile");

                webView.setWebChromeClient(new WebChromeClient());
                webView.setWebViewClient(new WebViewClient() {
                    @Override
                    public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        String url = request.getUrl().toString();
                        if (url.startsWith(SOLVER_URL)) {
                            return new WebResourceResponse(
                                    "text/html",
                                    "UTF-8",
                                    new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8))
                            );
                        }
                        return super.shouldInterceptRequest(view, request);
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                        if (request != null && request.isForMainFrame()) {
                            Log.w(TAG, "Main frame WebView error: " + (error != null ? error.getDescription() : "unknown"));
                            mainHandler.removeCallbacks(watchdog);
                            releaseLatch.run();
                        }
                    }

                    @Override
                    public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                        boolean didCrash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                                && detail != null
                                && detail.didCrash();
                        Log.e(TAG, "Turnstile WebView render process gone (didCrash=" + didCrash + ")");
                        mainHandler.removeCallbacks(watchdog);
                        webViewRef.set(null);
                        releaseLatch.run();
                        return true;
                    }
                });

                attachMicroHost(appCtx, webView, hostRef);
                mainHandler.postDelayed(watchdog, TimeUnit.SECONDS.toMillis(ATTEMPT_TIMEOUT_SECONDS));
                webView.loadUrl(SOLVER_URL);
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize Turnstile WebView on attempt " + attempt, e);
                mainHandler.removeCallbacks(watchdog);
                releaseLatch.run();
            }
        });

        try {
            boolean completed = latch.await(ATTEMPT_TIMEOUT_SECONDS + 2L, TimeUnit.SECONDS);
            if (!completed) {
                Log.w(TAG, "Turnstile solver latch timed out on attempt " + attempt);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            releaseLatch.run();
        } finally {
            mainHandler.removeCallbacks(watchdog);
            CountDownLatch cleanupLatch = new CountDownLatch(1);
            mainHandler.post(() -> {
                try {
                    cookieManagerFlushSafe();
                    WebView wv = webViewRef.getAndSet(null);
                    FrameLayout host = hostRef.getAndSet(null);
                    detachMicroHost(appCtx, host);
                    if (wv != null) {
                        wv.stopLoading();
                        wv.removeJavascriptInterface("AndroidTurnstile");
                        ViewGroup parent = (ViewGroup) wv.getParent();
                        if (parent != null) {
                            parent.removeView(wv);
                        }
                        wv.destroy();
                    }
                } catch (Exception ignored) {
                } finally {
                    cleanupLatch.countDown();
                }
            });
            try {
                boolean cleaned = cleanupLatch.await(2L, TimeUnit.SECONDS);
                if (!cleaned) {
                    Log.w(TAG, "Turnstile cleanup timed out on attempt " + attempt);
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        return tokenRef.get();
    }

    private static final class TurnstileBridge {
        private final Handler mainHandler;
        private final Runnable watchdog;
        private final AtomicReference<String> tokenRef;
        private final Runnable releaseLatch;
        private final int attempt;

        TurnstileBridge(
                Handler mainHandler,
                Runnable watchdog,
                AtomicReference<String> tokenRef,
                Runnable releaseLatch,
                int attempt
        ) {
            this.mainHandler = mainHandler;
            this.watchdog = watchdog;
            this.tokenRef = tokenRef;
            this.releaseLatch = releaseLatch;
            this.attempt = attempt;
        }

        @JavascriptInterface
        @SuppressWarnings("unused")
        public void onToken(String token) {
            String cleaned = token == null ? "" : token.trim();
            Log.d(TAG, "Turnstile token acquired on attempt " + attempt + " (len=" + cleaned.length() + ")");
            mainHandler.removeCallbacks(watchdog);
            if (!cleaned.isEmpty()) {
                tokenRef.set(cleaned);
            }
            releaseLatch.run();
        }

        @JavascriptInterface
        @SuppressWarnings("unused")
        public void onError(String error) {
            Log.w(TAG, "Turnstile error callback on attempt " + attempt + ": " + error);
            mainHandler.removeCallbacks(watchdog);
            releaseLatch.run();
        }
    }

    private static void attachMicroHost(Context appCtx, WebView webView, AtomicReference<FrameLayout> hostRef) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
            WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
            if (wm == null) return;

            FrameLayout host = new FrameLayout(appCtx);
            host.setAlpha(0.01f);
            host.addView(webView, new FrameLayout.LayoutParams(1, 1));

            WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                    1,
                    1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            params.gravity = Gravity.TOP | Gravity.START;
            wm.addView(host, params);
            hostRef.set(host);
        } catch (Exception ignored) {
            // Devices without overlay permission still run with detached WebView
        }
    }

    private static void detachMicroHost(Context appCtx, @Nullable FrameLayout host) {
        if (host == null) return;
        try {
            WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                wm.removeViewImmediate(host);
            }
        } catch (Exception ignored) {
        }
    }

    private static void cookieManagerFlushSafe() {
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
    }

    private static String buildSolverHtml(String siteKey, String action, String cdata) {
        return "<!DOCTYPE html><html><head>"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit\" async defer></script>"
                + "</head><body><div id=\"ts-widget\"></div><script>"
                + "var done=false,retries=0;"
                + "function finishErr(msg){if(done)return;done=true;try{AndroidTurnstile.onError(String(msg||'error'));}catch(e){}}"
                + "function finishTok(tok){if(done)return;done=true;try{AndroidTurnstile.onToken(String(tok||''));}catch(e){}}"
                + "function initTs(){"
                + "  if(done)return;"
                + "  if(typeof turnstile==='undefined'){"
                + "    retries++;"
                + "    if(retries>60){finishErr('api_timeout');return;}"
                + "    setTimeout(initTs,100);return;"
                + "  }"
                + "  try{"
                + "    turnstile.render('#ts-widget',{"
                + "      sitekey:'" + escapeJs(siteKey) + "',"
                + (action.isEmpty() ? "" : "action:'" + escapeJs(action) + "',")
                + (cdata.isEmpty() ? "" : "cData:'" + escapeJs(cdata) + "',")
                + "      callback:function(token){finishTok(token);},"
                + "      'error-callback':function(err){finishErr(err);},"
                + "      'unsupported-callback':function(){finishErr('unsupported');},"
                + "      'timeout-callback':function(){finishErr('widget_timeout');}"
                + "    });"
                + "  }catch(e){finishErr(e&&e.message?e.message:'render_err');}"
                + "}"
                + "setTimeout(function(){if(typeof turnstile==='undefined')finishErr('script_load_timeout');},7000);"
                + "initTs();"
                + "</script></body></html>";
    }

    private static String escapeJs(String input) {
        return input.replace("\\", "\\\\").replace("'", "\\'");
    }
}