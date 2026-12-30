package com.vtop.network;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class TurnstileSolver {
    private static final String TAG = "TURNSTILE_SOLVER";
    private static final String SOLVER_URL = "https://vtop.vitap.ac.in/__turnstile__";
    private static final long TIMEOUT_SECONDS = 15L;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public static String solve(Context context, String siteKey, String action, String cdata) {
        if (siteKey == null || siteKey.trim().isEmpty()) {
            return "";
        }

        final String safeAction = action == null ? "" : action.trim();
        final String safeCdata = cdata == null ? "" : cdata.trim();
        final String html = "<!DOCTYPE html><html><head>"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<script src=\"https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit\" async defer></script>"
                + "</head><body><div id=\"ts-widget\"></div><script>"
                + "function initTs(){"
                + "  if(typeof turnstile==='undefined'){setTimeout(initTs,100);return;}"
                + "  turnstile.render('#ts-widget',{"
                + "    sitekey:'" + escapeJs(siteKey) + "',"
                + (safeAction.isEmpty() ? "" : "action:'" + escapeJs(safeAction) + "',")
                + (safeCdata.isEmpty() ? "" : "cData:'" + escapeJs(safeCdata) + "',")
                + "    callback:function(token){AndroidTurnstile.onToken(token);},"
                + "    'error-callback':function(err){AndroidTurnstile.onError(String(err||'error'));}"
                + "  });"
                + "}"
                + "initTs();"
                + "</script></body></html>";

        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> tokenRef = new AtomicReference<>("");
        AtomicReference<WebView> webViewRef = new AtomicReference<>();
        Handler mainHandler = new Handler(Looper.getMainLooper());

        mainHandler.post(() -> {
            try {
                WebView webView = new WebView(context.getApplicationContext());
                webViewRef.set(webView);

                WebSettings settings = webView.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setDomStorageEnabled(true);
                settings.setCacheMode(WebSettings.LOAD_DEFAULT);
                CookieManager.getInstance().setAcceptCookie(true);

                webView.addJavascriptInterface(new Object() {
                    @JavascriptInterface
                    public void onToken(String token) {
                        Log.d(TAG, "Turnstile token acquired (len=" + (token != null ? token.length() : 0) + ")");
                        tokenRef.set(token != null ? token.trim() : "");
                        latch.countDown();
                    }

                    @JavascriptInterface
                    public void onError(String error) {
                        Log.w(TAG, "Turnstile error callback: " + error);
                        latch.countDown();
                    }
                }, "AndroidTurnstile");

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
                });

                webView.loadUrl(SOLVER_URL);
            } catch (Exception e) {
                Log.e(TAG, "Failed to initialize Turnstile WebView", e);
                latch.countDown();
            }
        });

        try {
            boolean completed = latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!completed) {
                Log.w(TAG, "Turnstile solver timed out after " + TIMEOUT_SECONDS + "s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            mainHandler.post(() -> {
                WebView wv = webViewRef.getAndSet(null);
                if (wv != null) {
                    try {
                        wv.stopLoading();
                        wv.removeJavascriptInterface("AndroidTurnstile");
                        wv.destroy();
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        return tokenRef.get();
    }

    private static String escapeJs(String input) {
        return input.replace("\\", "\\\\").replace("'", "\\'");
    }
}