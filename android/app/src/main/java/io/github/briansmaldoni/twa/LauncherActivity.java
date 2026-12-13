package io.github.briansmaldoni.twa;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.webkit.CookieManager;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ServiceWorkerWebSettings;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONArray;
import org.json.JSONTokener;

import java.net.URI;
import java.util.Locale;

public class LauncherActivity extends ComponentActivity {

    private static final String APP_URL = "https://briansmaldoni.github.io/Dia-a-Dia-Multimillonario/";
    private static final String ALLOWED_HOST = "briansmaldoni.github.io";
    private static final String ALLOWED_PATH_PREFIX = "/Dia-a-Dia-Multimillonario";
    private static final String NATIVE_UA_SUFFIX = " MultimillonariosNative/2.1";

    private static final String PREFS_NAME = "multimillonarios_theme";
    private static final String KEY_TOP_COLOR = "top_bar_color";
    private static final String KEY_BOTTOM_COLOR = "bottom_bar_color";

    private static final int COLOR_WHITE = 0xFFFFFFFF;
    private static final int COLOR_SPLASH_TITLE = 0xFF18181B;
    private static final int COLOR_TEXT_MUTED = 0xFF52525B;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private View topBarBgView;
    private View bottomBarBgView;
    private FrameLayout splashOverlay;
    private LinearLayout errorOverlay;

    private int currentTopColor = COLOR_WHITE;
    private int currentBottomColor = COLOR_WHITE;
    private boolean splashDismissed = false;
    private boolean mainFrameError = false;
    private long lastBackPressMs = 0L;

    private final Runnable dismissRunnable = this::dismissSplash;
    private final Runnable barSyncFastRunnable = () -> syncSystemBarsFromCss(null);
    private final Runnable barSyncRunnable = () -> syncSystemBarsFromCss(null);

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        currentTopColor = prefs.getInt(KEY_TOP_COLOR, COLOR_WHITE);
        currentBottomColor = prefs.getInt(KEY_BOTTOM_COLOR, COLOR_WHITE);

        configureEdgeToEdgeWindow();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(COLOR_WHITE);
        disableForceDark(root);

        webView = new WebView(this);
        webView.setBackgroundColor(COLOR_WHITE);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        disableForceDark(webView);
        configureWebView(webView);

        webView.setOnTouchListener((v, event) -> {
            if (event != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                mainHandler.removeCallbacks(barSyncFastRunnable);
                mainHandler.removeCallbacks(barSyncRunnable);
                mainHandler.postDelayed(barSyncFastRunnable, 24L);
                mainHandler.postDelayed(barSyncRunnable, 200L);
            }
            return false;
        });

        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        topBarBgView = new View(this);
        topBarBgView.setBackgroundColor(currentTopColor);
        disableForceDark(topBarBgView);
        root.addView(topBarBgView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                Gravity.TOP
        ));

        bottomBarBgView = new View(this);
        bottomBarBgView.setBackgroundColor(currentBottomColor);
        disableForceDark(bottomBarBgView);
        root.addView(bottomBarBgView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                Gravity.BOTTOM
        ));

        errorOverlay = buildErrorOverlay();
        root.addView(errorOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        splashOverlay = buildSplashOverlay();
        root.addView(splashOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets sysInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout()
            );
            Insets contentInsets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
                            | WindowInsetsCompat.Type.ime()
            );

            FrameLayout.LayoutParams webLp = (FrameLayout.LayoutParams) webView.getLayoutParams();
            if (webLp.leftMargin != contentInsets.left || webLp.topMargin != contentInsets.top
                    || webLp.rightMargin != contentInsets.right || webLp.bottomMargin != contentInsets.bottom) {
                webLp.setMargins(contentInsets.left, contentInsets.top, contentInsets.right, contentInsets.bottom);
                webView.setLayoutParams(webLp);
            }

            ViewGroup.LayoutParams topLp = topBarBgView.getLayoutParams();
            if (topLp.height != sysInsets.top) {
                topLp.height = sysInsets.top;
                topBarBgView.setLayoutParams(topLp);
            }

            ViewGroup.LayoutParams bottomLp = bottomBarBgView.getLayoutParams();
            if (bottomLp.height != sysInsets.bottom) {
                bottomLp.height = sysInsets.bottom;
                bottomBarBgView.setLayoutParams(bottomLp);
            }

            errorOverlay.setPadding(
                    dp(24) + sysInsets.left,
                    dp(24) + sysInsets.top,
                    dp(24) + sysInsets.right,
                    dp(24) + sysInsets.bottom
            );
            splashOverlay.setPadding(
                    sysInsets.left,
                    sysInsets.top,
                    sysInsets.right,
                    sysInsets.bottom
            );
            return WindowInsetsCompat.CONSUMED;
        });

        setContentView(root);
        applySystemBarAppearance();
        setupBackNavigation();
        webView.loadUrl(APP_URL);
    }

    @SuppressWarnings("deprecation")
    private void configureEdgeToEdgeWindow() {
        Window window = getWindow();
        window.clearFlags(
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                        | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
        );
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
            window.setNavigationBarDividerColor(Color.TRANSPARENT);
        }

        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
    }

    private void applySystemBarAppearance() {
        Window window = getWindow();
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(window, window.getDecorView());
        if (controller == null) {
            return;
        }
        boolean showingWhiteSurface = !splashDismissed
                || (errorOverlay != null && errorOverlay.getVisibility() == View.VISIBLE);
        if (showingWhiteSurface) {
            controller.setAppearanceLightStatusBars(true);
            controller.setAppearanceLightNavigationBars(true);
            return;
        }
        controller.setAppearanceLightStatusBars(ColorUtils.calculateLuminance(currentTopColor) > 0.5);
        controller.setAppearanceLightNavigationBars(ColorUtils.calculateLuminance(currentBottomColor) > 0.5);
    }

    private void syncSystemBarsFromCss(Runnable onSynced) {
        if (webView == null || mainFrameError) {
            if (onSynced != null) {
                onSynced.run();
            }
            return;
        }
        webView.evaluateJavascript(
                "(function(){try{var cs=getComputedStyle(document.documentElement);return [cs.getPropertyValue('--color-surface-header').trim(),cs.getPropertyValue('--color-primary').trim()];}catch(e){return null;}})()",
                value -> {
                    try {
                        if (value != null && !"null".equals(value)) {
                            Object parsed = new JSONTokener(value).nextValue();
                            if (parsed instanceof JSONArray) {
                                JSONArray arr = (JSONArray) parsed;
                                if (arr.length() >= 2) {
                                    int top = parseCssColor(arr.optString(0), COLOR_WHITE);
                                    int bottom = parseCssColor(arr.optString(1), currentBottomColor);
                                    currentTopColor = top;
                                    currentBottomColor = bottom;
                                    if (topBarBgView != null) {
                                        topBarBgView.setBackgroundColor(top);
                                    }
                                    if (bottomBarBgView != null) {
                                        bottomBarBgView.setBackgroundColor(bottom);
                                    }
                                    getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                                            .edit()
                                            .putInt(KEY_TOP_COLOR, top)
                                            .putInt(KEY_BOTTOM_COLOR, bottom)
                                            .apply();
                                    applySystemBarAppearance();
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (onSynced != null) {
                            onSynced.run();
                        }
                    }
                }
        );
    }

    private static int parseCssColor(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        String c = raw.trim();
        if (c.isEmpty()) {
            return fallback;
        }
        try {
            if (c.startsWith("#")) {
                if (c.length() == 4) {
                    char r = c.charAt(1);
                    char g = c.charAt(2);
                    char b = c.charAt(3);
                    c = "#" + r + r + g + g + b + b;
                }
                return Color.parseColor(c);
            }
            if (c.startsWith("rgb")) {
                int open = c.indexOf('(');
                int close = c.indexOf(')');
                if (open != -1 && close > open) {
                    String[] parts = c.substring(open + 1, close).split(",");
                    if (parts.length >= 3) {
                        int r = Math.max(0, Math.min(255, Math.round(Float.parseFloat(parts[0].trim()))));
                        int g = Math.max(0, Math.min(255, Math.round(Float.parseFloat(parts[1].trim()))));
                        int b = Math.max(0, Math.min(255, Math.round(Float.parseFloat(parts[2].trim()))));
                        return Color.rgb(r, g, b);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private static boolean isAllowedAppUri(Uri uri) {
        if (uri == null) {
            return false;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(scheme) || !ALLOWED_HOST.equalsIgnoreCase(host)) {
            return false;
        }
        if (uri.getPort() != -1) {
            return false;
        }
        String userInfo = uri.getUserInfo();
        if (userInfo != null && !userInfo.isEmpty()) {
            return false;
        }
        String raw = uri.toString();
        String rawLower = raw.toLowerCase(Locale.ROOT);
        if (rawLower.contains("%2e") || rawLower.contains("%2f") || rawLower.contains("%5c") || raw.contains("\\")) {
            return false;
        }
        try {
            URI parsed = new URI(raw).normalize();
            String normPath = parsed.getPath();
            if (normPath == null) {
                return false;
            }
            return normPath.equals(ALLOWED_PATH_PREFIX) || normPath.startsWith(ALLOWED_PATH_PREFIX + "/");
        } catch (Exception e) {
            return false;
        }
    }

    private void disableForceDark(View view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            view.setForceDarkAllowed(false);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @SuppressWarnings("deprecation")
    private void configureWebView(WebView view) {
        WebView.setWebContentsDebuggingEnabled(false);

        WebSettings settings = view.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setGeolocationEnabled(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(true);
        String defaultUa = settings.getUserAgentString();
        if (defaultUa != null && !defaultUa.contains("MultimillonariosNative/")) {
            settings.setUserAgentString(defaultUa + NATIVE_UA_SUFFIX);
        }

        CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.setSafeBrowsingEnabled(true);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            settings.setAlgorithmicDarkeningAllowed(false);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            settings.setForceDark(WebSettings.FORCE_DARK_OFF);
        }

        try {
            ServiceWorkerController swController = ServiceWorkerController.getInstance();
            ServiceWorkerWebSettings swSettings = swController.getServiceWorkerWebSettings();
            swSettings.setAllowContentAccess(false);
            swSettings.setAllowFileAccess(false);
            swSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
            swController.setServiceWorkerClient(new ServiceWorkerClient() {
                @Override
                public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                    return null;
                }
            });
        } catch (Throwable ignored) {
            // Devices without WebView ServiceWorker implementation still work via HTTP cache
        }

        view.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView wv, WebResourceRequest request) {
                Uri uri = request != null ? request.getUrl() : null;
                if (isAllowedAppUri(uri)) {
                    return false;
                }
                if (request == null || !request.isForMainFrame()) {
                    return true;
                }
                String scheme = uri != null ? uri.getScheme() : null;
                if ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme)) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (ActivityNotFoundException ignored) {
                    }
                }
                return true;
            }

            @Override
            public void onPageStarted(WebView wv, String url, android.graphics.Bitmap favicon) {
                mainFrameError = false;
            }

            @Override
            public void onReceivedError(WebView wv, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame()) {
                    mainFrameError = true;
                    errorOverlay.setVisibility(View.VISIBLE);
                    applySystemBarAppearance();
                    dismissSplash();
                }
            }

            @Override
            public void onPageCommitVisible(WebView wv, String url) {
                if (!mainFrameError && !splashDismissed) {
                    mainHandler.postDelayed(dismissRunnable, 4500L);
                }
            }

            @Override
            public void onPageFinished(WebView wv, String url) {
                if (mainFrameError) {
                    return;
                }
                syncSystemBarsFromCss(() -> {
                    mainHandler.postDelayed(barSyncRunnable, 350L);
                    if (splashDismissed) {
                        return;
                    }
                    wv.postVisualStateCallback(1L, new WebView.VisualStateCallback() {
                        @Override
                        public void onComplete(long requestId) {
                            mainHandler.postDelayed(dismissRunnable, 40L);
                        }
                    });
                    mainHandler.postDelayed(dismissRunnable, 300L);
                });
                mainHandler.postDelayed(dismissRunnable, 900L);
            }
        });
    }

    private FrameLayout buildSplashOverlay() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(COLOR_WHITE);
        overlay.setClickable(true);
        overlay.setFocusable(true);
        disableForceDark(overlay);

        LinearLayout centerBox = new LinearLayout(this);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER_HORIZONTAL);
        disableForceDark(centerBox);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.splash_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        disableForceDark(logo);

        int size = dp(228);
        centerBox.addView(logo, new LinearLayout.LayoutParams(size, size));

        TextView title = new TextView(this);
        title.setText("Día a Día Multimillonarios");
        title.setTextColor(COLOR_SPLASH_TITLE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        titleLp.topMargin = dp(16);
        centerBox.addView(title, titleLp);

        FrameLayout.LayoutParams boxParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
        );
        boxParams.leftMargin = dp(24);
        boxParams.rightMargin = dp(24);
        overlay.addView(centerBox, boxParams);
        return overlay;
    }

    private LinearLayout buildErrorOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(COLOR_WHITE);
        box.setPadding(dp(28), dp(28), dp(28), dp(28));
        box.setVisibility(View.GONE);
        disableForceDark(box);

        TextView title = new TextView(this);
        title.setText("Sin conexión para la carga inicial");
        title.setTextColor(COLOR_SPLASH_TITLE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView desc = new TextView(this);
        desc.setText("Conectate a internet una vez para descargar Día a Día Multimillonarios en este teléfono.");
        desc.setTextColor(COLOR_TEXT_MUTED);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        descLp.topMargin = dp(10);
        descLp.bottomMargin = dp(22);
        box.addView(desc, descLp);

        int btnBg = currentBottomColor != COLOR_WHITE ? currentBottomColor : COLOR_SPLASH_TITLE;
        int btnTextColor = ColorUtils.calculateLuminance(btnBg) > 0.5 ? COLOR_SPLASH_TITLE : COLOR_WHITE;

        Button retryBtn = new Button(this);
        retryBtn.setText("Reintentar");
        retryBtn.setAllCaps(false);
        retryBtn.setTextColor(btnTextColor);
        retryBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(btnBg);
        pill.setCornerRadius(dp(999));
        retryBtn.setBackground(pill);
        retryBtn.setPadding(dp(28), dp(12), dp(28), dp(12));
        retryBtn.setOnClickListener(v -> {
            errorOverlay.setVisibility(View.GONE);
            splashDismissed = false;
            mainHandler.removeCallbacks(dismissRunnable);
            splashOverlay.animate().cancel();
            splashOverlay.setAlpha(1f);
            splashOverlay.setClickable(true);
            splashOverlay.setVisibility(View.VISIBLE);
            applySystemBarAppearance();
            webView.loadUrl(APP_URL);
        });
        box.addView(retryBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        return box;
    }

    private void dismissSplash() {
        if (splashDismissed || splashOverlay == null) {
            return;
        }
        splashDismissed = true;
        mainHandler.removeCallbacks(dismissRunnable);
        applySystemBarAppearance();
        splashOverlay.setClickable(false);
        splashOverlay.animate()
                .alpha(0f)
                .setDuration(220L)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> splashOverlay.setVisibility(View.GONE))
                .start();
    }

    private void handleFallbackDoubleBackExit() {
        long now = System.currentTimeMillis();
        if (now - lastBackPressMs < 2200L) {
            finish();
            return;
        }
        lastBackPressMs = now;
        Toast.makeText(
                LauncherActivity.this,
                "Presioná dos veces seguidas para salir",
                Toast.LENGTH_SHORT
        ).show();
    }

    private static String unquoteJsResult(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    private void setupBackNavigation() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if ((errorOverlay != null && errorOverlay.getVisibility() == View.VISIBLE)
                        || mainFrameError
                        || webView == null) {
                    finish();
                    return;
                }
                webView.evaluateJavascript(
                        "(function(){try{return typeof window.__handleNativeBack==='function'?window.__handleNativeBack():'NO_HANDLER';}catch(e){return 'NO_HANDLER';}})()",
                        value -> {
                            String res = unquoteJsResult(value);
                            if ("EXIT".equals(res)) {
                                finish();
                            } else if ("HANDLED".equals(res)) {
                                mainHandler.postDelayed(barSyncRunnable, 120L);
                            } else {
                                handleFallbackDoubleBackExit();
                            }
                        }
                );
            }
        });
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        ));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            syncSystemBarsFromCss(null);
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            CookieManager.getInstance().flush();
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        if (webView != null) {
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
