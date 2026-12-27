package com.tazro.messtracker;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import androidx.core.app.NotificationCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

public class MainActivity extends Activity {
    private static final String APP_URL = "https://messtracker.pages.dev";
    private static final String CHANNEL_ID = "messtracker_alerts";
    private static final String PREFS_NAME = "MessTrackerAlerts";

    private WebView webView;
    private SwipeRefreshLayout swipeRefresh;
    private boolean doubleBackPressedOnce = false;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        createNotificationChannel();
        requestNotificationPermissionIfNeeded();

        swipeRefresh = new SwipeRefreshLayout(this);
        swipeRefresh.setColorSchemeColors(Color.parseColor("#22C55E"), Color.parseColor("#3B82F6"));
        swipeRefresh.setProgressBackgroundColorSchemeColor(Color.parseColor("#111111"));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#000000"));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.addJavascriptInterface(new MessBridge(), "AndroidBridge");

        swipeRefresh.addView(webView);
        setContentView(swipeRefresh);

        swipeRefresh.setOnRefreshListener(() -> webView.reload());

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                view.loadUrl(url);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                swipeRefresh.setRefreshing(false);
                if (url.startsWith("http")) {
                    injectSmartFeatures(view);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame()) {
                    swipeRefresh.setRefreshing(false);
                    String offlineHtml = "<!DOCTYPE html><html><head><meta name='viewport' content='width=device-width,initial-scale=1,user-scalable=no'>"
                            + "<style>body{margin:0;height:100vh;background:#000;color:#fff;font-family:sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;padding:24px;}"
                            + ".icon{font-size:52px;margin-bottom:12px;}h2{margin:0 0 8px;}p{color:#9ca3af;margin:0 0 24px;font-size:14px;}"
                            + "button{background:#22c55e;color:#000;border:none;padding:12px 28px;border-radius:10px;font-weight:bold;font-size:15px;}</style></head>"
                            + "<body><div class='icon'>📡</div><h2>No Internet Connection</h2><p>Please check your mobile data or Wi-Fi and try again.</p>"
                            + "<button onclick=\"window.location.href='" + APP_URL + "'\">Retry</button></body></html>";
                    view.loadDataWithBaseURL(null, offlineHtml, "text/html", "UTF-8", null);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient());
        webView.loadUrl(APP_URL);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "MessTracker Alerts",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Due reminders, advance alerts, payment updates, and manager notices");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private void showNotification(int id, String title, String message) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        Intent intent = new Intent(this, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, id, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        manager.notify(id, builder.build());
    }

    public class MessBridge {
        @JavascriptInterface
        public void reportBalance(double dueAmount) {
            double lastDue = Double.longBitsToDouble(
                    prefs.getLong("last_due", Double.doubleToRawLongBits(0.0))
            );
            boolean firstMealAlerted = prefs.getBoolean("first_meal_alerted", false);
            boolean highDueAlerted = prefs.getBoolean("high_due_alerted", false);

            if (dueAmount > 0 && lastDue <= 0 && !firstMealAlerted) {
                showNotification(
                        1001,
                        "Advance Payment Suggested",
                        "Your meal billing has started (Current Due: ₹" + (int) dueAmount + "). Consider depositing an advance to keep your balance clear."
                );
                prefs.edit().putBoolean("first_meal_alerted", true).apply();
            } else if (dueAmount <= 0) {
                prefs.edit().putBoolean("first_meal_alerted", false).apply();
            }

            if (dueAmount >= 500 && !highDueAlerted) {
                showNotification(
                        1002,
                        "Payment Due Reminder (₹" + (int) dueAmount + ")",
                        "Your mess balance has reached ₹" + (int) dueAmount + ". Please clear your pending dues at your convenience."
                );
                prefs.edit().putBoolean("high_due_alerted", true).apply();
            } else if (dueAmount < 500) {
                prefs.edit().putBoolean("high_due_alerted", false).apply();
            }

            prefs.edit().putLong("last_due", Double.doubleToRawLongBits(dueAmount)).apply();
        }

        @JavascriptInterface
        public void reportUpdate(String key, String title, String newValue) {
            if (newValue == null || newValue.trim().isEmpty()) return;
            String savedKey = "upd_" + key;
            String oldValue = prefs.getString(savedKey, "");

            if (!oldValue.equals(newValue)) {
                if (!oldValue.isEmpty()) {
                    showNotification(2000 + Math.abs(key.hashCode() % 1000), title, newValue);
                }
                prefs.edit().putString(savedKey, newValue).apply();
            }
        }
    }

    private void injectSmartFeatures(WebView view) {
        String js = "(function() {"
                + "if (window.__messTrackerInjected) return;"
                + "window.__messTrackerInjected = true;"
                + "var isUpdating = false;"
                + "function scanAndStyle() {"
                + "  if (isUpdating) return;"
                + "  isUpdating = true;"
                + "  try {"
                + "                + "    var candidates = document.querySelectorAll('span, div, button, p');\n"
                + "    for (var i = 0; i < candidates.length; i++) {\n"
                + "      var el = candidates[i];\n"
                + "      if (el.querySelector('svg, img, i, [class*="bell" i]')) continue;\n"
                + "      var raw = (el.innerText || '').trim();\n"
                + "      if (raw.length === 0 || raw.length > 22) continue;\n"
                + "      if (!/dues?|advance|settled/i.test(raw) || !/₹|rs/i.test(raw)) continue;\n"
                + "      var m = raw.match(/(dues?|advance|settled)\s*[:\-]?\s*(₹|Rs\.?\s*)?\s*(-?\d+(?:\.\d+)?)/i);\n"
                + "      if (!m) continue;\n"
                + "      var num = parseFloat(m[3]);\n"
                + "      var labelSpan = el.querySelector('*') ? el.firstChild : el;\n"
                + "      var walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT, null, false);\n"
                + "      var tn;\n"
                + "      while (tn = walker.nextNode()) {\n"
                + "        if (/dues?|advance|settled/i.test(tn.nodeValue)) {\n"
                + "          if (num < 0) tn.nodeValue = tn.nodeValue.replace(/dues?|advance|settled/i, 'Advance');\n"
                + "          else if (num === 0) tn.nodeValue = tn.nodeValue.replace(/dues?|advance|settled/i, 'Settled');\n"
                + "          else tn.nodeValue = tn.nodeValue.replace(/dues?|advance|settled/i, 'Dues');\n"
                + "        }\n"
                + "        if (num < 0 && /-\s*\d/.test(tn.nodeValue)) {\n"
                + "          tn.nodeValue = tn.nodeValue.replace(/-\s*/, '');\n"
                + "        }\n"
                + "      }\n"
                + "      if (num <= 0) {\n"
                + "        el.style.color = '#22c55e';\n"
                + "        el.style.fontWeight = 'bold';\n"
                + "        var kids = el.querySelectorAll('*');\n"
                + "        for (var k = 0; k < kids.length; k++) kids[k].style.color = '#22c55e';\n"
                + "      } else {\n"
                + "        el.style.color = '#ef4444';\n"
                + "        el.style.fontWeight = 'bold';\n"
                + "        var kidsR = el.querySelectorAll('*');\n"
                + "        for (var kr = 0; kr < kidsR.length; kr++) kidsR[kr].style.color = '#ef4444';\n"
                + "      }\n"
                + "      if (window.AndroidBridge) window.AndroidBridge.reportBalance(num);\n"
                + "    }\n"
                + ""
                + "    if (window.AndroidBridge) {"
                + "      var bodyText = document.body.innerText || '';"
                + "      var menuMatch = bodyText.match(/Today's Menu\\s*\\n+([^\\n]+)/i);"
                + "      if (menuMatch && menuMatch[1]) window.AndroidBridge.reportUpdate('menu', 'Mess Menu Updated', menuMatch[1].trim());"
                + "      var noticeMatch = bodyText.match(/Active Notices\\s*\\n+([^\\n]+)/i);"
                + "      if (noticeMatch && noticeMatch[1] && !noticeMatch[1].toLowerCase().includes('no active notice')) {"
                + "        window.AndroidBridge.reportUpdate('notice', 'New Notice Posted', noticeMatch[1].trim());"
                + "      }"
                + "      var actMatch = bodyText.match(/(Your payment of[^\\n]+|VERIFIED[^\\n]*|REJECTED[^\\n]*)/i);"
                + "      if (actMatch && actMatch[1]) {"
                + "        window.AndroidBridge.reportUpdate('payment_act', 'Payment Update', actMatch[1].trim());"
                + "      }"
                + "      var pendMatch = bodyText.match(/Pending Verifications\\s*\\n+(\\d+\\s*waiting)/i);"
                + "      if (pendMatch && pendMatch[1] && !pendMatch[1].startsWith('0')) {"
                + "        window.AndroidBridge.reportUpdate('pending_mgr', 'Pending Verifications', pendMatch[1].trim() + ' for your approval.');"
                + "      }"
                + "      var rateMatch = bodyText.match(/Breakfast\\s*\\((₹\\d+)\\)|Lunch\\s*\\((₹\\d+)\\)|Dinner\\s*\\((₹\\d+)\\)/gi);"
                + "      if (rateMatch && rateMatch.length > 0) {"
                + "        window.AndroidBridge.reportUpdate('rates', 'Meal Rate Updated', rateMatch.join(', '));"
                + "      }"
                + "    }"
                + "  } catch(e) {}"
                + "  isUpdating = false;"
                + "}"
                + "scanAndStyle();"
                + "setInterval(scanAndStyle, 3000);"
                + "var observer = new MutationObserver(function() { setTimeout(scanAndStyle, 150); });"
                + "observer.observe(document.body, { childList: true, subtree: true, characterData: true });"
                + "})();";
        view.evaluateJavascript(js, null);
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            if (doubleBackPressedOnce) {
                super.onBackPressed();
                return;
            }
            this.doubleBackPressedOnce = true;
            Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show();
            new Handler(Looper.getMainLooper()).postDelayed(() -> doubleBackPressedOnce = false, 2000);
        }
    }
}
