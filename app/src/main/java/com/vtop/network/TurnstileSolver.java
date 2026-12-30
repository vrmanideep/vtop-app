package com.vtop.network;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.vtop.core.AppEvent;
import com.vtop.core.AppState;
import com.vtop.core.EventBus;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@SuppressWarnings("SpellCheckingInspection")
public class TurnstileSolver {
    private static final String TAG = "TURNSTILE_SOLVER";
    private static final long SOLVE_TIMEOUT_SECONDS = 30L;

    public static final class TurnstileRequest {
        public final String siteKey;
        public final String action;
        public final String cdata;
        private final CountDownLatch latch;
        private final AtomicBoolean finished;
        private final AtomicReference<String> tokenRef;

        TurnstileRequest(
                String siteKey,
                String action,
                String cdata,
                CountDownLatch latch,
                AtomicBoolean finished,
                AtomicReference<String> tokenRef
        ) {
            this.siteKey = siteKey;
            this.action = action;
            this.cdata = cdata;
            this.latch = latch;
            this.finished = finished;
            this.tokenRef = tokenRef;
        }

        public void submit(@Nullable String token) {
            String cleaned = token == null ? "" : token.trim();
            if (!cleaned.isEmpty()) {
                tokenRef.set(cleaned);
                Log.d(TAG, "Turnstile token acquired (len=" + cleaned.length() + ")");
            }
            if (finished.compareAndSet(false, true)) {
                latch.countDown();
            }
        }

        public void cancel() {
            if (finished.compareAndSet(false, true)) {
                latch.countDown();
            }
        }

        public String buildHtml(boolean isDark) {
            return "<!DOCTYPE html><html><head>"
                    + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                    + "<style>html,body{margin:0;padding:0;background:transparent;display:flex;align-items:center;justify-content:center;min-height:80px;overflow:hidden;}</style>"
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
                    + "      theme:'" + (isDark ? "dark" : "light") + "',"
                    + (action.isEmpty() ? "" : "action:'" + escapeJs(action) + "',")
                    + (cdata.isEmpty() ? "" : "cData:'" + escapeJs(cdata) + "',")
                    + "      callback:function(token){finishTok(token);},"
                    + "      'error-callback':function(err){finishErr(err);},"
                    + "      'unsupported-callback':function(){finishErr('unsupported');},"
                    + "      'timeout-callback':function(){finishErr('widget_timeout');}"
                    + "    });"
                    + "  }catch(e){finishErr(e&&e.message?e.message:'render_err');}"
                    + "}"
                    + "setTimeout(function(){if(typeof turnstile==='undefined')finishErr('script_load_timeout');},6000);"
                    + "initTs();"
                    + "</script></body></html>";
        }
    }

    @NonNull
    public static String solve(@Nullable Context context, @Nullable String siteKey, @Nullable String action, @Nullable String cdata) {
        if (context == null || siteKey == null || siteKey.trim().isEmpty()) {
            return "";
        }
        if (!AppState.INSTANCE.isAppInForeground()) {
            Log.w(TAG, "App is not in foreground; posting Turnstile verification notification.");
            com.vtop.utils.NotificationHelper.INSTANCE.showTurnstileNotification(context.getApplicationContext());
            return "";
        }

        final String safeSiteKey = siteKey.trim();
        final String safeAction = action == null ? "" : action.trim();
        final String safeCdata = cdata == null ? "" : cdata.trim();

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicReference<String> tokenRef = new AtomicReference<>("");

        TurnstileRequest request = new TurnstileRequest(
                safeSiteKey, safeAction, safeCdata, latch, finished, tokenRef
        );

        EventBus.INSTANCE.tryEmit(new AppEvent.TurnstileRequested(request));

        try {
            boolean completed = latch.await(SOLVE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!completed) {
                Log.w(TAG, "Turnstile dialog timed out after " + SOLVE_TIMEOUT_SECONDS + "s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            request.cancel();
        } finally {
            AppState.INSTANCE.getCurrentTurnstileRequest().setValue(null);
        }

        return tokenRef.get();
    }

    private static String escapeJs(String input) {
        return input.replace("\\", "\\\\").replace("'", "\\'");
    }
}