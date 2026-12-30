package space.appplayground.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.autofill.AutofillManager;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * App Playground v2.1.0 — 100% Native Android Application for Galaxy Z Fold 8 Ultra.
 * Zero WebView anywhere. Adaptive Navigation Rail (>=600dp unfolded) and
 * Bottom Navigation Bar (<600dp cover), no-scroll 8-tile Reports Hub when unfolded,
 * native Canvas charts, virtualized Credit Card Max offers, interactive Return Track
 * timeline editor, direct SSO handoff via 302 redirect, and live unread widgets.
 */
public class MainActivity extends Activity {
    private enum Tab { HOME, REPORTS, SEARCH, SETTINGS }

    private SessionStore store;
    private ApiClient api;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newFixedThreadPool(4);
    private ScheduledExecutorService ticker;

    // Navigation & state preserved across fold/unfold
    private boolean signedIn = false;
    private boolean restricted = false;
    private Tab currentTab = Tab.HOME;
    private String activeLane = null; // null = hub/tab root, non-null = inside report lane detail
    private String activeReportType = null;
    private String activeReturnFilter = "All";
    /** PB-275: Credit Card Max search / filter state (kept across refreshes of the same report). */
    private final OffersScreen.State offersState = new OffersScreen.State();
    /** PB-281 v2.6.0: Travel Reports view / calendar month / selected day. */
    private final TravelScreen.State travelState = new TravelScreen.State();
    // PB-291 v2.6.3: universal "Comment / Request Bot Update" card (reused while the same report shows).
    private CommentCard commentCard;
    private final CommentCard.Host commentHost = new CommentCard.Host() {
        @Override public ApiClient api() { return api; }
        @Override public java.util.concurrent.ExecutorService bg() { return bg; }
        @Override public Handler ui() { return ui; }
        @Override public void onSessionExpired() { forceSignOutLocal(); }
        @Override public boolean isForeground() { return isForeground && signedIn; }
    };
    // PB-297 fix1 v2.6.5: Approve / Deny on Usage Ops proposals (day/rolling usage reports).
    private final ProposalPanel.Host proposalHost = new ProposalPanel.Host() {
        @Override public ApiClient api() { return api; }
        @Override public java.util.concurrent.ExecutorService bg() { return bg; }
        @Override public Handler ui() { return ui; }
        @Override public void onSessionExpired() { forceSignOutLocal(); }
        @Override public void rerender(String key) {
            if (!signedIn || !"usage".equals(activeLane) || selectedRow == null || key == null
                    || !key.equals(selectedRow.key)) return;
            rerenderDetailKeepScroll();
        }
    };
    // PB-304 v2.6.6: Paid / Archive on Return Track items (latest returns report).
    private final ReturnPanel.Host returnHost = new ReturnPanel.Host() {
        @Override public ApiClient api() { return api; }
        @Override public java.util.concurrent.ExecutorService bg() { return bg; }
        @Override public Handler ui() { return ui; }
        @Override public void onSessionExpired() { forceSignOutLocal(); }
        @Override public void rerender(String key) {
            if (!signedIn || !"returns".equals(activeLane) || selectedRow == null || key == null
                    || !key.equals(selectedRow.key)) return;
            rerenderDetailKeepScroll();
        }
        @Override public void refresh() {
            if (signedIn) fetchLane("returns", false);
        }
    };
    /** PB-286 v2.6.1: United Pay & Flights ledger UI state (search, filters, toggles). */
    private final UnitedScreen.State unitedState = new UnitedScreen.State();
    private String pendingDeepLink = null;
    private String searchQuery = "";
    private long lastUserTouchMs = 0L;
    private long lastTouchSentMs = 0L;
    private boolean isForeground = false;

    // Live data cache
    private Models.LanesState lanesState = null;
    private Models.SettingsInfo settingsInfo = null;
    private boolean settingsFetchInFlight = false;
    private final Map<String, List<Models.ReportRow>> laneReports = new HashMap<>();
    private final Map<String, String> laneToday = new HashMap<>();
    /** PB-373: What's New entries shown per lane (kept until Clear New). */
    private final Map<String, List<Models.WhatsNew>> laneWhatsNew = new HashMap<>();
    private String wnBusyLane = null;
    private Models.ReportRow selectedRow = null;
    private boolean searchLoading = false;

    // PB-273 Claims v2 (Active / Archived): selected side survives re-render and
    // refresh (in memory, like the web's sessionStorage); move in flight + inline error.
    private String claimsSide = Models.SIDE_ACTIVE;
    private String claimBusyFp = null;
    private String claimErrFp = null;
    private String claimErrMsg = null;
    private ScrollView detailScroll = null;
    private int pendingDetailScrollY = -1;

    // PB-274 Class Action Settlements: owner Archive / Delete state (server
    // settlements_state, applied optimistically), selected side, expanded notes /
    // details, and the Undo banner.
    private Map<String, String> settleStates = new HashMap<>();
    private String settleSide = Models.SIDE_ACTIVE;
    /** PB-338: Website Analytics "This week" (active) / "Archive" (archived) toggle; own state, not claimsSide / settleSide. */
    private String repSide = Models.SIDE_ACTIVE;
    // PB-393: Price Drop Report side and the row whose "OK to contact vendor" is saving.
    private String pdSide = Models.SIDE_ACTIVE;
    private String pdBusyRow = null;
    private int settleBusy = 0;
    private final Set<String> settleOpenNotes = new java.util.HashSet<>();
    private boolean settleDetailsOpen = false;
    private LinearLayout undoBar = null;
    private TextView undoText = null;
    private String undoId = null, undoPrev = null, undoName = null;
    private final Runnable undoHide = this::hideUndoBar;

    // App Updates (GitHub Releases) state — survives Settings re-renders
    private UpdateChecker.Result updateResult = null;
    private boolean updateChecking = false;
    private String updateProgress = null;          // non-null while downloading
    private boolean installPendingPermission = false;
    private LinearLayout updatesBody = null;

    // Shell views
    private FrameLayout rootFrame;
    private LinearLayout shellRoot;
    private FrameLayout contentHost;
    private LinearLayout navContainer;
    private int insetTop = 0, insetBottom = 0, insetLeft = 0, insetRight = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        store = new SessionStore(this);
        api = new ApiClient(store);
        lastUserTouchMs = System.currentTimeMillis();

        Window w = getWindow();
        if (w != null) {
            w.setStatusBarColor(UiKit.NAVY);
            w.setNavigationBarColor(UiKit.NAVY_DEEP);
        }

        rootFrame = new FrameLayout(this);
        // The system-bar inset padding of rootFrame is the status/nav bar backdrop
        // (Android 15+ edge-to-edge ignores setStatusBarColor), so paint it navy to match
        // the light status-bar icons; every screen inside paints its own opaque surface.
        rootFrame.setBackgroundColor(UiKit.NAVY);
        rootFrame.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_AUTO);
        rootFrame.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                insetTop = sys.top;
                insetBottom = sys.bottom;
                insetLeft = sys.left;
                insetRight = sys.right;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
                insetLeft = insets.getSystemWindowInsetLeft();
                insetRight = insets.getSystemWindowInsetRight();
            }
            applyShellInsets();
            return insets;
        });
        setContentView(rootFrame);

        // PB-279: "New reports" channel + persisted 15-minute background check.
        try { ReportNotifier.schedule(this); } catch (Exception ignored) {}

        captureDeepLink(getIntent());
        bootstrapSession();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureDeepLink(intent);
        if (signedIn && !restricted && pendingDeepLink != null) {
            handlePendingDeepLink();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isForeground = true;
        lastUserTouchMs = System.currentTimeMillis();
        startTicker();
        if (installPendingPermission) {
            installPendingPermission = false;
            if (canInstallPackages()) launchInstaller();
            else toast("Allow installs from App Playground to finish the update.");
        }
        if (signedIn && !restricted) {
            bg.execute(() -> {
                try {
                    api.touchSession();
                    Models.LanesState s = api.getLanes();
                    ui.post(() -> {
                        lanesState = s;
                        WidgetHelper.refreshAll(MainActivity.this);
                        refreshNavBadges();
                        if (currentTab == Tab.HOME || (currentTab == Tab.REPORTS && activeLane == null)) {
                            renderCurrent();
                        }
                    });
                } catch (ApiClient.ApiException e) {
                    if (SessionPolicy.shouldClearOn(e.status)) ui.post(this::forceSignOutLocal);
                } catch (Exception ignored) {}
                runReportCheck();
            });
        }
    }

    /** PB-279: same new-report check as the background job (call off the main thread). */
    private void runReportCheck() {
        runReportCheck(false);
    }

    /**
     * PB-286: force = true on first run / sign-in so the launcher badge shows the
     * server's real unread count (already-unread reports included) immediately.
     */
    private void runReportCheck(boolean force) {
        try {
            String open = currentTab == Tab.REPORTS ? activeLane : null;
            ReportNotifier.check(getApplicationContext(), isForeground ? open : null, force);
        } catch (Exception ignored) {}
    }

    /** PB-279: Android 13+ notification permission, asked once after sign-in. */
    private void maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || ReportNotifier.hasPermission(this)
                || ReportNotifier.permissionAsked(this) || !ReportNotifier.isEnabled(this)) return;
        ReportNotifier.markPermissionAsked(this);
        try {
            requestPermissions(new String[]{ReportNotifier.PERM}, REQ_NOTIFICATIONS);
        } catch (Exception ignored) {}
    }

    private static final int REQ_NOTIFICATIONS = 2790;

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFICATIONS) return;
        ReportNotifier.schedule(this);
        if (signedIn && !restricted) bg.execute(() -> runReportCheck(true));
        if (signedIn && currentTab == Tab.SETTINGS) renderCurrent();
    }

    @Override
    protected void onPause() {
        super.onPause();
        isForeground = false;
        stopTicker();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopTicker();
        bg.shutdownNow();
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        lastUserTouchMs = System.currentTimeMillis();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Seamless Z Fold 8 Ultra fold/unfold transition — preserve all state!
        if (signedIn) {
            rebuildShell();
            renderCurrent();
        } else {
            renderLogin(null, false);
        }
    }

    @Override
    public void onBackPressed() {
        if (signedIn && !restricted) {
            // PB-281: back from an opened trip brief returns to the Travel overview.
            if (currentTab == Tab.REPORTS && "travel".equals(activeLane) && TravelModel.isBrief(selectedRow)) {
                selectedRow = TravelModel.latestOverview(laneReports.get("travel"));
                renderReportDetailScreen("travel");
                return;
            }
            if (currentTab == Tab.REPORTS && activeLane != null) {
                activeLane = null;
                selectedRow = null;
                activeReportType = null;
                renderCurrent();
                return;
            }
            if (currentTab != Tab.HOME) {
                currentTab = Tab.HOME;
                activeLane = null;
                renderCurrent();
                return;
            }
        }
        super.onBackPressed();
    }

    private void startTicker() {
        stopTicker();
        ticker = Executors.newSingleThreadScheduledExecutor();
        ticker.scheduleAtFixedRate(() -> {
            if (!isForeground || !signedIn) return;
            long now = System.currentTimeMillis();
            boolean idle = now - lastUserTouchMs >= 580_000L;
            // Untrusted (legacy) sessions: stop near the server's 10-min idle limit.
            // PB-279 trusted phone: no idle expiry, so keep refreshing (GETs never extend it).
            if (idle && !store.isTrusted()) return;
            if (!idle && lastUserTouchMs > lastTouchSentMs) {
                lastTouchSentMs = now;
                try { api.touchSession(); } catch (ApiClient.ApiException e) {
                    if (e.status == 401) { ui.post(this::forceSignOutLocal); return; }
                } catch (Exception ignored) {}
            }
            if (!restricted) {
                try {
                    Models.LanesState s = api.getLanes();
                    ui.post(() -> {
                        lanesState = s;
                        WidgetHelper.refreshAll(MainActivity.this);
                        refreshNavBadges();
                    });
                } catch (ApiClient.ApiException e) {
                    if (e.status == 401) { ui.post(this::forceSignOutLocal); return; }
                } catch (Exception ignored) {}
                // PB-286: the 60 s refresh also reconciles the launcher badge with the server unread count.
                runReportCheck(false);
            }
        }, 45, 60, TimeUnit.SECONDS);
    }

    private void stopTicker() {
        if (ticker != null) {
            ticker.shutdownNow();
            ticker = null;
        }
    }

    // ---- Responsive helpers -------------------------------------------------

    private boolean isWide() {
        return getResources().getConfiguration().screenWidthDp >= 600;
    }

    private boolean isLandscape() {
        Configuration c = getResources().getConfiguration();
        return c.screenWidthDp > c.screenHeightDp;
    }

    private void applyShellInsets() {
        if (rootFrame == null) return;
        rootFrame.setPadding(insetLeft, insetTop, insetRight, insetBottom);
    }

    /**
     * v2.1.1 (PB-266): the single way a tab screen is placed on screen. Always clears
     * contentHost first, so an async re-render can never stack a second screen over a
     * stale one (the Settings "overlay" bug), and guarantees an opaque BG surface.
     */
    private void mountScreen(View screen) {
        if (contentHost == null || screen == null) return;
        contentHost.removeAllViews();
        if (screen.getBackground() == null) screen.setBackgroundColor(UiKit.BG);
        contentHost.addView(screen, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** Opaque, fade-free ScrollView for tab content (no ghosting of anything behind it). */
    private ScrollView newScreenScroll() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(UiKit.BG);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        sv.setVerticalFadingEdgeEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        return sv;
    }

    // ---- Session & Auth -----------------------------------------------------

    private void bootstrapSession() {
        if (!api.hasCookie()) {
            // PB-279 v2.5.1: no (or a locally expired) session: offer biometrics first.
            renderLogin(null, true);
            return;
        }
        renderSplash();
        bg.execute(() -> {
            try {
                api.touchSession();
                Models.LanesState state = api.getLanes();
                ui.post(() -> {
                    signedIn = true;
                    restricted = false;
                    lanesState = state;
                    WidgetHelper.refreshAll(MainActivity.this);
                    rebuildShell();
                    if (pendingDeepLink != null) handlePendingDeepLink();
                    else renderCurrent();
                    maybeAskNotificationPermission();
                });
                // PB-286: first run / app start: real unread badge right away.
                runReportCheck(true);
            } catch (ApiClient.ApiException e) {
                if (e.status == 403 && e.getMessage().contains("Password change")) {
                    ui.post(() -> {
                        signedIn = true;
                        restricted = true;
                        currentTab = Tab.SETTINGS;
                        rebuildShell();
                        renderCurrent();
                    });
                } else if (SessionPolicy.shouldClearOn(e.status) || !api.hasCookie()) {
                    // Only a real 401 (expired / revoked) signs out. PB-279 v2.5.1: the
                    // login screen then offers "Sign in with Biometrics" (auto-prompt once).
                    store.clear();
                    ui.post(() -> renderLogin(BiometricAuth.isEnrolled(MainActivity.this)
                            ? "Your session ended. Sign in with biometrics or your password." : null, true));
                } else {
                    // PB-279: 5xx / 502 while the server restarts must NOT drop the cookie.
                    ui.post(() -> renderOffline("App Playground is not reachable right now (HTTP " + e.status + ")."));
                }
            } catch (Exception e) {
                // Network error: keep the stored session and offer a retry.
                ui.post(() -> renderOffline("Network unavailable. Check your connection."));
            }
        });
    }

    /** PB-279: startup could not reach the server; the stored session is kept. */
    private void renderOffline(String message) {
        rootFrame.removeAllViews();
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setBackgroundColor(UiKit.NAVY);
        int pad = UiKit.dp(this, 28);
        ll.setPadding(pad, pad, pad, pad);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_apg_mark);
        ll.addView(logo, new LinearLayout.LayoutParams(UiKit.dp(this, 64), UiKit.dp(this, 64)));
        TextView msg = new TextView(this);
        msg.setText(message + "\nYou are still signed in.");
        msg.setTextColor(Color.WHITE);
        msg.setGravity(Gravity.CENTER);
        msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        LinearLayout.LayoutParams mlp = UiKit.matchWrap(UiKit.dp(this, 18));
        ll.addView(msg, mlp);
        Button retry = UiKit.limeButton(this, "Retry");
        retry.setOnClickListener(v -> bootstrapSession());
        LinearLayout.LayoutParams rlp = UiKit.matchWrap(UiKit.dp(this, 18));
        rlp.height = UiKit.dp(this, 48);
        ll.addView(retry, rlp);
        Button signIn = UiKit.outlineButton(this, "Sign in again");
        signIn.setOnClickListener(v -> renderLogin(null, false));
        LinearLayout.LayoutParams slp = UiKit.matchWrap(UiKit.dp(this, 10));
        ll.addView(signIn, slp);
        rootFrame.addView(ll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyShellInsets();
    }

    private void forceSignOutLocal() {
        if (commentCard != null) { commentCard.dispose(); commentCard = null; }
        store.clear();
        settingsInfo = null;
        signedIn = false;
        restricted = false;
        lanesState = null;
        laneReports.clear();
        activeLane = null;
        selectedRow = null;
        claimBusyFp = null;
        claimErrFp = null;
        claimErrMsg = null;
        settleStates = new HashMap<>();
        settleBusy = 0;
        hideUndoBar();
        renderLogin("Session expired. Please sign in again.", true);
    }

    /**
     * PB-279 v2.5.1: manual Sign Out / Lock. The biometric enrollment is kept so the
     * login screen shows "Sign in with Biometrics", but it does not auto-prompt.
     */
    private void signOutLocalManual() {
        bioAutoPrompted = true; // suppress the auto-prompt in forceSignOutLocal()
        forceSignOutLocal();
        renderLogin(null, false);
    }

    private void renderSplash() {
        rootFrame.removeAllViews();
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setGravity(Gravity.CENTER);
        ll.setBackgroundColor(UiKit.NAVY);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_apg_mark);
        ll.addView(logo, new LinearLayout.LayoutParams(UiKit.dp(this, 64), UiKit.dp(this, 64)));
        ProgressBar pb = new ProgressBar(this);
        pb.getIndeterminateDrawable().setColorFilter(UiKit.LIME, android.graphics.PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 32));
        plp.topMargin = UiKit.dp(this, 18);
        ll.addView(pb, plp);
        rootFrame.addView(ll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyShellInsets();
    }

    private void renderLogin(String initialError) {
        renderLogin(initialError, false);
    }

    // ---- PB-279 v2.5.1: biometric sign-in state ------------------------------
    private boolean bioAutoPrompted = false;   // auto-prompt at most once per app launch
    private boolean bioPromptActive = false;
    private TextView loginErrTv = null;
    private Button loginBioBtn = null;
    private EditText loginPwEt = null;

    /**
     * @param sessionExpired true when shown because there is no valid session (app start
     *                       without a session, server 401): auto-prompts biometrics once.
     */
    private void renderLogin(String initialError, boolean sessionExpired) {
        rootFrame.removeAllViews();
        final BiometricPolicy.Availability bioAvail = BiometricAuth.availability(this);
        final boolean bioEnrolled = BiometricAuth.isEnrolled(this);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(UiKit.NAVY);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        int pad = UiKit.dp(this, 24);
        outer.setPadding(pad, pad, pad, pad);

        LinearLayout card = UiKit.card(this, 24);
        card.setBackground(UiKit.roundRect(UiKit.CARD, 0xFF284650, UiKit.dp(this, 1), UiKit.dp(this, 22)));
        int maxW = Math.min(getResources().getDisplayMetrics().widthPixels - UiKit.dp(this, 36), UiKit.dp(this, 440));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);

        // Brand mark
        LinearLayout brandRow = new LinearLayout(this);
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_apg_mark_light);
        brandRow.addView(mark, new LinearLayout.LayoutParams(UiKit.dp(this, 38), UiKit.dp(this, 38)));
        LinearLayout brandTxt = new LinearLayout(this);
        brandTxt.setOrientation(LinearLayout.VERTICAL);
        brandTxt.setPadding(UiKit.dp(this, 12), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText("App Playground");
        name.setTextColor(UiKit.NAVY);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        TextView sub = UiKit.muted(this, "appplayground.space · Native Android");
        brandTxt.addView(name);
        brandTxt.addView(sub);
        brandRow.addView(brandTxt);
        card.addView(brandRow);

        UiKit.addGap(this, card, 18);
        card.addView(UiKit.eyebrow(this, "OWNER ACCESS", UiKit.GREEN));
        TextView heading = new TextView(this);
        heading.setText("Sign in once.\nStay signed in.");
        heading.setTextColor(UiKit.TEXT);
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heading.setPadding(0, UiKit.dp(this, 4), 0, 0);
        card.addView(heading);

        // PB-279 v2.5.1: "Sign in with Biometrics" when this phone is enrolled.
        loginBioBtn = null;
        if (BiometricPolicy.showLoginButton(bioAvail, bioEnrolled)) {
            UiKit.addGap(this, card, 16);
            Button bioBtn = UiKit.limeButton(this, "Sign in with Biometrics");
            bioBtn.setOnClickListener(v -> startBiometricLogin());
            LinearLayout.LayoutParams bblp = UiKit.matchWrap(0);
            bblp.height = UiKit.dp(this, 52);
            card.addView(bioBtn, bblp);
            loginBioBtn = bioBtn;
            TextView or = UiKit.muted(this, "Fingerprint / face · or use your password below");
            or.setGravity(Gravity.CENTER_HORIZONTAL);
            or.setPadding(0, UiKit.dp(this, 6), 0, 0);
            card.addView(or, UiKit.matchWrap(0));
        }

        UiKit.addGap(this, card, 16);
        card.addView(UiKit.eyebrow(this, "Password", UiKit.MUTED));

        // Password input with native show/hide toggle
        LinearLayout pwRow = new LinearLayout(this);
        pwRow.setOrientation(LinearLayout.HORIZONTAL);
        pwRow.setGravity(Gravity.CENTER_VERTICAL);
        pwRow.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(this, 1.3f), UiKit.dp(this, 12)));
        pwRow.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 2), UiKit.dp(this, 6), UiKit.dp(this, 2));

        final EditText pwEt = new EditText(this);
        pwEt.setHint("App Playground password");
        pwEt.setHintTextColor(0xFF8399A0);
        pwEt.setTextColor(UiKit.TEXT);
        pwEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        pwEt.setBackground(null);
        pwEt.setSingleLine(true);
        pwEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pwEt.setImeOptions(EditorInfo.IME_ACTION_GO);
        // Android Autofill / 1Password: explicit password hints + eligibility
        pwEt.setAutofillHints(View.AUTOFILL_HINT_PASSWORD, "current-password");
        pwEt.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        pwEt.setOnFocusChangeListener((v, hasFocus) -> { if (hasFocus) requestAutofillFor(v); });
        pwEt.setOnClickListener(this::requestAutofillFor);

        // Hidden 1px username field: some password managers key on username+password pairs.
        // It is never read or sent anywhere — login stays password-only as the server expects.
        final EditText userEt = new EditText(this);
        userEt.setSingleLine(true);
        userEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        userEt.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        userEt.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
        userEt.setBackground(null);
        userEt.setAlpha(0f);
        userEt.setFocusable(false);
        userEt.setFocusableInTouchMode(false);
        userEt.setCursorVisible(false);
        userEt.setPadding(0, 0, 0, 0);
        userEt.setTextSize(TypedValue.COMPLEX_UNIT_PX, 1);
        userEt.setContentDescription("Username (autofill)");
        userEt.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        pwRow.addView(userEt, new LinearLayout.LayoutParams(1, 1));

        pwRow.addView(pwEt, new LinearLayout.LayoutParams(0, UiKit.dp(this, 46), 1f));

        final boolean[] showing = {false};
        final Button toggle = new Button(this);
        toggle.setText("Show");
        toggle.setAllCaps(false);
        toggle.setTextColor(UiKit.GREEN);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        toggle.setBackground(null);
        toggle.setOnClickListener(v -> {
            showing[0] = !showing[0];
            int sel = pwEt.getSelectionEnd();
            pwEt.setInputType(showing[0]
                    ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
            pwEt.setSelection(Math.max(0, sel));
            toggle.setText(showing[0] ? "Hide" : "Show");
        });
        pwRow.addView(toggle);
        card.addView(pwRow, UiKit.matchWrap(UiKit.dp(this, 5)));

        final TextView errTv = new TextView(this);
        errTv.setTextColor(UiKit.BAD_FG);
        errTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        errTv.setPadding(0, UiKit.dp(this, 8), 0, 0);
        if (initialError != null && !initialError.isEmpty()) {
            errTv.setText(initialError);
            errTv.setVisibility(View.VISIBLE);
        } else {
            errTv.setVisibility(View.GONE);
        }
        card.addView(errTv);

        final Button signInBtn = UiKit.primaryButton(this, "Sign In");
        LinearLayout.LayoutParams blp = UiKit.matchWrap(UiKit.dp(this, 12));
        blp.height = UiKit.dp(this, 48);
        card.addView(signInBtn, blp);

        TextView note = UiKit.muted(this, "Encrypted on-device session via Android Keystore (AES-256-GCM). No WebView.");
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        note.setPadding(0, UiKit.dp(this, 12), 0, 0);
        card.addView(note);

        Runnable submit = () -> {
            String pwd = pwEt.getText().toString();
            if (pwd.isEmpty()) {
                errTv.setText("Enter your password.");
                errTv.setVisibility(View.VISIBLE);
                return;
            }
            errTv.setVisibility(View.GONE);
            signInBtn.setEnabled(false);
            signInBtn.setText("Signing in…");
            bg.execute(() -> {
                try {
                    Models.LoginResult lr = api.loginPassword(pwd);
                    ui.post(() -> {
                        commitAutofill();
                        pwEt.setText("");
                    });
                    completeSignIn(lr, true);
                } catch (Exception ex) {
                    ui.post(() -> {
                        pwEt.setText("");
                        errTv.setText(ex.getMessage() == null ? "Sign-in failed." : ex.getMessage());
                        errTv.setVisibility(View.VISIBLE);
                        signInBtn.setEnabled(true);
                        signInBtn.setText("Sign In");
                    });
                }
            });
        };

        signInBtn.setOnClickListener(v -> submit.run());
        pwEt.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submit.run();
                return true;
            }
            return false;
        });

        outer.addView(card, clp);
        sv.addView(outer);
        rootFrame.addView(sv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyShellInsets();

        loginErrTv = errTv;
        loginPwEt = pwEt;
        if (BiometricPolicy.shouldAutoPrompt(sessionExpired, bioAvail, bioEnrolled, bioAutoPrompted)) {
            bioAutoPrompted = true;
            ui.postDelayed(() -> {
                if (!signedIn && !isFinishing() && loginBioBtn != null) startBiometricLogin();
            }, 350);
        }
    }

    /**
     * Runs on a background thread after a successful password or biometric sign-in:
     * loads lanes and enters the app exactly like the v2.5.0 password path.
     */
    private void completeSignIn(Models.LoginResult lr, boolean viaPassword) throws java.io.IOException {
        if (lr.mustChange) {
            ui.post(() -> {
                signedIn = true;
                restricted = true;
                currentTab = Tab.SETTINGS;
                rebuildShell();
                renderCurrent();
            });
            return;
        }
        Models.LanesState state = api.getLanes();
        ui.post(() -> {
            signedIn = true;
            restricted = false;
            lanesState = state;
            settingsInfo = null;
            WidgetHelper.refreshAll(MainActivity.this);
            rebuildShell();
            if (pendingDeepLink != null) handlePendingDeepLink();
            else renderCurrent();
            // Offer biometrics once after a password sign-in; otherwise (or after
            // the offer is answered) ask for the notification permission.
            if (!(viaPassword && maybeOfferBiometric())) maybeAskNotificationPermission();
        });
        // Seed / check new-report state for this signed-in session (PB-286: real unread badge now).
        runReportCheck(true);
    }

    private void showLoginError(String msg) {
        if (loginErrTv == null || msg == null || msg.isEmpty()) return;
        loginErrTv.setText(msg);
        loginErrTv.setVisibility(View.VISIBLE);
    }

    private void setBioBusy(boolean busy) {
        if (loginBioBtn == null) return;
        loginBioBtn.setEnabled(!busy);
        loginBioBtn.setText(busy ? "Signing in…" : "Sign in with Biometrics");
    }

    /** Drops the local enrollment and redraws the login screen with a message. */
    private void dropBiometricAndShow(String msg) {
        BiometricAuth.clear(this);
        if (!signedIn) renderLogin(msg, false);
        else toast(msg);
    }

    /** PB-279 v2.5.1: biometric prompt -> decrypt refresh token -> POST /auth/biometric. */
    private void startBiometricLogin() {
        if (bioPromptActive || signedIn) return;
        final javax.crypto.Cipher cipher;
        try {
            cipher = BiometricAuth.decryptCipher(this);
        } catch (Exception e) {
            if (BiometricAuth.isInvalidatedKey(e) || e instanceof IllegalStateException) {
                dropBiometricAndShow(BiometricPolicy.KEY_INVALIDATED_MESSAGE);
            } else {
                showLoginError("Biometrics are unavailable right now. Use your password.");
            }
            return;
        }
        bioPromptActive = true;
        BiometricAuth.prompt(this, "Sign in to App Playground", "Use your fingerprint or face", cipher,
                new BiometricAuth.Callback() {
                    @Override
                    public void onAuthenticated(javax.crypto.Cipher authorized) {
                        bioPromptActive = false;
                        setBioBusy(true);
                        bg.execute(() -> {
                            String token;
                            try {
                                token = BiometricAuth.readToken(MainActivity.this, authorized);
                            } catch (Exception e) {
                                ui.post(() -> dropBiometricAndShow(BiometricPolicy.KEY_INVALIDATED_MESSAGE));
                                return;
                            }
                            try {
                                Models.LoginResult lr = api.loginBiometric(token);
                                token = null;
                                completeSignIn(lr, false);
                            } catch (ApiClient.ApiException e) {
                                final int st = e.status;
                                final String msg = e.getMessage();
                                ui.post(() -> {
                                    setBioBusy(false);
                                    if (BiometricPolicy.onServerStatus(st) == BiometricPolicy.ServerAction.CLEAR_ENROLLMENT) {
                                        dropBiometricAndShow(BiometricPolicy.serverMessage(st));
                                    } else {
                                        showLoginError(msg == null || msg.isEmpty() ? BiometricPolicy.serverMessage(st) : msg);
                                    }
                                });
                            } catch (Exception e) {
                                ui.post(() -> {
                                    setBioBusy(false);
                                    showLoginError(BiometricPolicy.serverMessage(503));
                                });
                            }
                        });
                    }

                    @Override
                    public void onError(int code, String message) {
                        bioPromptActive = false;
                        switch (BiometricPolicy.onPromptError(code)) {
                            case CLEAR_ENROLLMENT:
                                dropBiometricAndShow(message);
                                break;
                            case SHOW_MESSAGE:
                                showLoginError(message);
                                break;
                            default:
                                // Cancelled / "Use password": quietly fall back to the password field.
                                if (loginPwEt != null) loginPwEt.requestFocus();
                        }
                    }
                });
    }

    /** After a password sign-in: offer biometric sign-in once. Returns true when shown. */
    private boolean maybeOfferBiometric() {
        if (!BiometricPolicy.shouldOfferEnrollment(BiometricAuth.availability(this), BiometricAuth.isEnrolled(this),
                BiometricAuth.wasOffered(this), store.isTrusted(), restricted)) return false;
        BiometricAuth.markOffered(this);
        try {
            new AlertDialog.Builder(this)
                    .setTitle("Use fingerprint / face to sign in next time?")
                    .setMessage("When your 7-day session ends, sign back in with your phone's biometrics instead of typing your password. "
                            + "Your password is never stored on this phone. You can turn this off in Settings.")
                    .setNegativeButton("Not now", (d, w) -> maybeAskNotificationPermission())
                    .setOnCancelListener(d -> maybeAskNotificationPermission())
                    .setPositiveButton("Use biometrics", (d, w) -> startBiometricEnrollment(this::maybeAskNotificationPermission))
                    .show();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * PB-279 v2.5.1: enable biometric sign-in for this trusted phone. A fresh
     * biometric-bound Keystore key is created, the biometric prompt authorizes its
     * ENCRYPT cipher, then the server issues the refresh token (returned once) and it
     * is encrypted and stored. Any failure leaves nothing enrolled.
     */
    private void startBiometricEnrollment(final Runnable done) {
        final javax.crypto.Cipher cipher;
        try {
            cipher = BiometricAuth.newEncryptCipher();
        } catch (Exception e) {
            BiometricAuth.clear(this);
            toast("Biometric sign-in needs a fingerprint (or strong face unlock) enrolled on this phone.");
            if (signedIn && currentTab == Tab.SETTINGS) renderCurrent(); // reset the switch
            if (done != null) done.run();
            return;
        }
        BiometricAuth.prompt(this, "Turn on biometric sign-in", "Confirm with your fingerprint or face", cipher,
                new BiometricAuth.Callback() {
                    @Override
                    public void onAuthenticated(javax.crypto.Cipher authorized) {
                        bg.execute(() -> {
                            boolean ok = false;
                            String err = "Could not turn on biometric sign-in.";
                            boolean signOut = false;
                            try {
                                String token = api.enrollBiometric();
                                try {
                                    BiometricAuth.storeToken(MainActivity.this, authorized, token);
                                    ok = true;
                                } catch (Exception e) {
                                    try { api.disableBiometric(); } catch (Exception ignored) {}
                                }
                                token = null;
                            } catch (ApiClient.ApiException e) {
                                if (e.status == 401) signOut = true;
                                else if (e.getMessage() != null) err = e.getMessage();
                            } catch (Exception e) {
                                err = "App Playground is not reachable right now.";
                            }
                            if (!ok) BiometricAuth.clear(MainActivity.this);
                            final boolean fOk = ok, fOut = signOut;
                            final String fErr = err;
                            ui.post(() -> {
                                if (fOut) { forceSignOutLocal(); return; }
                                toast(fOk ? "Biometric sign-in is on" : fErr);
                                settingsInfo = null;
                                if (signedIn && currentTab == Tab.SETTINGS) renderCurrent();
                                if (done != null) done.run();
                            });
                        });
                    }

                    @Override
                    public void onError(int code, String message) {
                        BiometricAuth.clear(MainActivity.this);
                        if (message != null && !message.isEmpty()) toast(message);
                        if (signedIn && currentTab == Tab.SETTINGS) renderCurrent();
                        if (done != null) done.run();
                    }
                });
    }

    /** PB-279 v2.5.1: turn biometric sign-in off (server revoke + local key/token removal). */
    private void disableBiometric() {
        bg.execute(() -> {
            boolean serverOk = true, expired = false;
            try {
                api.disableBiometric();
            } catch (ApiClient.ApiException e) {
                serverOk = e.status == 409; // untrusted session: nothing to revoke server-side
                expired = e.status == 401;
            } catch (Exception e) {
                serverOk = false;
            }
            BiometricAuth.clear(MainActivity.this);
            final boolean fOk = serverOk;
            if (expired) {
                ui.post(this::forceSignOutLocal);
                return;
            }
            ui.post(() -> {
                toast(fOk ? "Biometric sign-in is off" : "Biometric sign-in is off on this phone");
                settingsInfo = null;
                if (signedIn && currentTab == Tab.SETTINGS) renderCurrent();
            });
        });
    }

    private View buildBiometricCard(BiometricPolicy.Availability avail) {
        LinearLayout card = UiKit.card(this, 14);
        card.addView(UiKit.h2(this, "Biometric sign-in"));
        card.addView(UiKit.muted(this, "Sign back in with your fingerprint or face when your 7-day session ends. "
                + "Your password is never stored: a device-bound token is encrypted with a key that only unlocks after a biometric check."));
        UiKit.addGap(this, card, 8);
        final boolean enrolled = BiometricAuth.isEnrolled(this);
        Switch toggle = new Switch(this);
        toggle.setText("Sign in with biometrics");
        toggle.setTextColor(UiKit.TEXT);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        toggle.setChecked(enrolled);
        boolean canEnable = avail == BiometricPolicy.Availability.AVAILABLE && store.isTrusted();
        toggle.setEnabled(enrolled || canEnable);
        toggle.setOnCheckedChangeListener((v, on) -> {
            v.setEnabled(false);
            if (on) startBiometricEnrollment(null);
            else disableBiometric();
        });
        card.addView(toggle, UiKit.matchWrap(0));
        String status = enrolled
                ? "On · since " + fmtWhen(BiometricAuth.enrolledAt(this))
                : BiometricPolicy.availabilityText(avail);
        card.addView(GenericRenderer.kvRow(this, "Status", "biometric", status), UiKit.matchWrap(UiKit.dp(this, 6)));
        if (!enrolled && avail == BiometricPolicy.Availability.AVAILABLE && !store.isTrusted()) {
            card.addView(UiKit.muted(this, "Sign out and sign in with your password first so this phone is trusted."),
                    UiKit.matchWrap(UiKit.dp(this, 4)));
        }
        if (!enrolled && avail == BiometricPolicy.Availability.NOT_ENROLLED) {
            card.addView(UiKit.muted(this, "Add a fingerprint in your phone's Settings > Security, then come back here."),
                    UiKit.matchWrap(UiKit.dp(this, 4)));
        }
        return card;
    }

    // ---- Android Autofill (1Password etc.) -----------------------------------

    private void requestAutofillFor(View v) {
        try {
            AutofillManager afm = getSystemService(AutofillManager.class);
            if (afm != null && afm.isEnabled()) afm.requestAutofill(v);
        } catch (Exception ignored) {}
    }

    /** After a successful sign-in, let Android/1Password offer to save the credential. */
    private void commitAutofill() {
        try {
            AutofillManager afm = getSystemService(AutofillManager.class);
            if (afm != null && afm.isEnabled()) afm.commit();
        } catch (Exception ignored) {}
    }

    // ---- Adaptive Shell (Nav Rail >= 600dp / Bottom Bar < 600dp) ------------

    private void rebuildShell() {
        rootFrame.removeAllViews();
        boolean wide = isWide();

        shellRoot = new LinearLayout(this);
        shellRoot.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        shellRoot.setBackgroundColor(UiKit.BG);

        navContainer = new LinearLayout(this);
        navContainer.setBackgroundColor(UiKit.NAVY);
        contentHost = new FrameLayout(this);
        contentHost.setBackgroundColor(UiKit.BG);

        if (wide) {
            navContainer.setOrientation(LinearLayout.VERTICAL);
            navContainer.setGravity(Gravity.CENTER_HORIZONTAL);
            navContainer.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 14), UiKit.dp(this, 6), UiKit.dp(this, 14));
            shellRoot.addView(navContainer, new LinearLayout.LayoutParams(
                    UiKit.dp(this, 80), ViewGroup.LayoutParams.MATCH_PARENT));
            shellRoot.addView(contentHost, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            navContainer.setOrientation(LinearLayout.HORIZONTAL);
            navContainer.setGravity(Gravity.CENTER_VERTICAL);
            navContainer.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
            shellRoot.addView(contentHost, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            shellRoot.addView(navContainer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 66)));
        }

        buildNavItems(wide);
        rootFrame.addView(shellRoot, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyShellInsets();
    }

    private void buildNavItems(boolean wide) {
        navContainer.removeAllViews();
        if (wide) {
            ImageView mark = new ImageView(this);
            mark.setImageResource(R.drawable.ic_apg_mark);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36));
            mlp.bottomMargin = UiKit.dp(this, 18);
            navContainer.addView(mark, mlp);
        }

        int unreadTotal = lanesState != null ? lanesState.unreadTotal : store.getCachedUnreadTotal();
        Tab[] tabs = {Tab.HOME, Tab.REPORTS, Tab.SEARCH, Tab.SETTINGS};
        String[] labels = {"Home", "Reports", "Search", "Settings"};
        int[] icons = {
                R.drawable.ic_w_home,
                R.drawable.ic_w_reports,
                R.drawable.ic_nav_search,
                R.drawable.ic_nav_settings
        };

        for (int i = 0; i < tabs.length; i++) {
            final Tab t = tabs[i];
            boolean sel = currentTab == t;
            FrameLayout wrap = new FrameLayout(this);
            LinearLayout btn = new LinearLayout(this);
            btn.setOrientation(LinearLayout.VERTICAL);
            btn.setGravity(Gravity.CENTER);
            btn.setBackground(UiKit.rippleDark(
                    this,
                    sel ? UiKit.NAVY_CARD : Color.TRANSPARENT,
                    sel ? UiKit.NAVY_STROKE : Color.TRANSPARENT,
                    12));
            btn.setPadding(UiKit.dp(this, 4), UiKit.dp(this, 7), UiKit.dp(this, 4), UiKit.dp(this, 7));

            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            iv.setColorFilter(sel ? UiKit.LIME : UiKit.MUTED_LIGHT);
            btn.addView(iv, new LinearLayout.LayoutParams(UiKit.dp(this, 22), UiKit.dp(this, 22)));

            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextColor(sel ? UiKit.LIME : UiKit.MUTED_LIGHT);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setPadding(0, UiKit.dp(this, 3), 0, 0);
            tv.setSingleLine(true);
            btn.addView(tv);

            wrap.addView(btn, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            if (t == Tab.REPORTS && unreadTotal > 0) {
                TextView badge = UiKit.unreadBadge(this, unreadTotal);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.gravity = Gravity.TOP | Gravity.END;
                blp.topMargin = UiKit.dp(this, 1);
                blp.rightMargin = UiKit.dp(this, wide ? 2 : 10);
                wrap.addView(badge, blp);
            }

            wrap.setOnClickListener(v -> {
                if (restricted && t != Tab.SETTINGS) {
                    toast("Change your initial password first.");
                    return;
                }
                if (currentTab == t && t == Tab.REPORTS && activeLane != null) {
                    activeLane = null;
                    selectedRow = null;
                    activeReportType = null;
                }
                currentTab = t;
                buildNavItems(isWide());
                renderCurrent();
            });

            if (wide) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 62));
                lp.bottomMargin = UiKit.dp(this, 8);
                navContainer.addView(wrap, lp);
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                navContainer.addView(wrap, lp);
            }
        }
    }

    private void refreshNavBadges() {
        if (navContainer != null && signedIn) {
            buildNavItems(isWide());
        }
    }

    // ---- Router -------------------------------------------------------------

    private void renderCurrent() {
        if (contentHost == null) return;
        contentHost.removeAllViews();
        if (restricted) {
            renderSettingsScreen();
            return;
        }
        switch (currentTab) {
            case HOME:
                renderHomeScreen();
                break;
            case REPORTS:
                if (activeLane == null) renderReportsHubScreen();
                else renderReportDetailScreen(activeLane);
                break;
            case SEARCH:
                renderSearchScreen();
                break;
            case SETTINGS:
                renderSettingsScreen();
                break;
        }
    }

    // ---- HOME HUB SCREEN ----------------------------------------------------

    private void renderHomeScreen() {
        boolean wide = isWide();
        ScrollView sv = newScreenScroll();
        sv.setFillViewport(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, wide ? 20 : 14);
        body.setPadding(p, p, p, p);

        int unreadTotal = lanesState != null ? lanesState.unreadTotal : store.getCachedUnreadTotal();

        // Sleek Navy Header Banner
        LinearLayout hero = UiKit.darkHeroCard(this, wide ? 20 : 16);
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_apg_mark);
        topRow.addView(mark, new LinearLayout.LayoutParams(UiKit.dp(this, 36), UiKit.dp(this, 36)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(UiKit.dp(this, 12), 0, 0, 0);
        TextView appName = new TextView(this);
        appName.setText("App Playground");
        appName.setTextColor(Color.WHITE);
        appName.setTextSize(TypedValue.COMPLEX_UNIT_SP, wide ? 22 : 19);
        appName.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        TextView dateSub = new TextView(this);
        String today = lanesState != null && Models.isNonEmpty(lanesState.today)
                ? Models.fmtDay(lanesState.today) : "Connected";
        dateSub.setText(today + " · appplayground.space");
        dateSub.setTextColor(UiKit.MUTED_LIGHT);
        dateSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleCol.addView(appName);
        titleCol.addView(dateSub);
        topRow.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (unreadTotal > 0) {
            TextView pill = UiKit.unreadBadge(this, unreadTotal);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.rightMargin = UiKit.dp(this, 8);
            topRow.addView(pill, plp);
        }

        ImageView ref = new ImageView(this);
        ref.setImageResource(R.drawable.ic_refresh);
        ref.setColorFilter(UiKit.LIME);
        int rp = UiKit.dp(this, 8);
        ref.setPadding(rp, rp, rp, rp);
        ref.setBackground(UiKit.rippleDark(this, UiKit.NAVY_CARD, UiKit.NAVY_STROKE, 12));
        ref.setOnClickListener(v -> refreshLanesNow());
        topRow.addView(ref, new LinearLayout.LayoutParams(UiKit.dp(this, 38), UiKit.dp(this, 38)));
        hero.addView(topRow);
        body.addView(hero, UiKit.matchWrap(0));

        // Apps Section
        UiKit.addGap(this, body, 16);
        body.addView(UiKit.eyebrow(this, "APPS & WORKSPACE", UiKit.MUTED));
        UiKit.addGap(this, body, 8);

        List<View> appCards = new ArrayList<>();
        appCards.add(buildHomeAppCard("Reports", "All " + orderedLanes().size() + " live report lanes",
                R.drawable.ic_w_reports, 1, unreadTotal, () -> {
                    currentTab = Tab.REPORTS;
                    activeLane = null;
                    buildNavItems(isWide());
                    renderCurrent();
                }));

        List<Models.AppTile> apps = lanesState != null ? lanesState.apps : defaultApps();
        for (int i = 0; i < apps.size(); i++) {
            final Models.AppTile tile = apps.get(i);
            int iconRes = "rcalc".equals(tile.ssoSlug) ? R.drawable.ic_w_calc
                    : "options".equals(tile.ssoSlug) ? R.drawable.ic_w_options
                    : tile.url.contains("delivery") ? R.drawable.ic_w_delivery
                    : R.drawable.ic_w_home;
            String sub = tile.ssoSlug != null ? "One-tap SSO sign-in" : tile.url.replace("https://", "");
            int tone = i == 0 ? 0 : i == 1 ? 3 : 2;
            appCards.add(buildHomeAppCard(tile.label, sub, iconRes, tone, 0, () -> launchExternalApp(tile)));
        }

        // PB-291: equal-size app cards (2 equal columns unfolded, stacked folded).
        LinearLayout appGrid = UiKit.equalGrid(this, appCards, FoldGrid.sectionCols(appCards.size(), wide), 10);
        body.addView(appGrid, UiKit.matchWrap(UiKit.dp(this, 10)));

        // Quick unread lanes strip (when any lane has unread reports)
        if (unreadTotal > 0 && lanesState != null) {
            UiKit.addGap(this, body, 18);
            body.addView(UiKit.eyebrow(this, "NEW UPDATES", UiKit.BADGE_RED));
            UiKit.addGap(this, body, 8);
            LinearLayout strip = UiKit.card(this, 12);
            ViewGroup flow = UiKit.flowRow(this, 8, 8);
            for (String laneId : orderedLanes()) {
                int u = lanesState.unreadOf(laneId);
                if (u <= 0) continue;
                Button b = new Button(this);
                b.setAllCaps(false);
                b.setText(Models.laneTitle(laneId) + "  (" + Models.badgeText(u) + ")");
                b.setTextColor(UiKit.BAD_FG);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setBackground(UiKit.roundRect(UiKit.BAD_BG, 0xFFFDA4AF, UiKit.dp(this, 1), UiKit.dp(this, 14)));
                b.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 6), UiKit.dp(this, 12), UiKit.dp(this, 6));
                b.setOnClickListener(v -> openLane(laneId));
                flow.addView(b);
            }
            strip.addView(flow);
            body.addView(strip, UiKit.matchWrap(0));
        }

        sv.addView(body);
        mountScreen(sv);
    }

    private View buildHomeAppCard(String title, String subtitle, int iconRes, int tone, int unread, Runnable onClick) {
        FrameLayout frame = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.rippleCard(this, UiKit.CARD, UiKit.BORDER, 16));
        int p = UiKit.dp(this, 16);
        card.setPadding(p, p, p, p);

        card.addView(UiKit.iconBadge(this, iconRes, tone, 48));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(UiKit.dp(this, 14), 0, UiKit.dp(this, 10), 0);
        TextView t = UiKit.h2(this, title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        TextView s = UiKit.muted(this, subtitle);
        textCol.addView(t);
        textCol.addView(s);
        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("→");
        arrow.setTextColor(UiKit.GREEN);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        arrow.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(arrow);

        frame.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (unread > 0) {
            TextView badge = UiKit.unreadBadge(this, unread);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.TOP | Gravity.END;
            blp.topMargin = UiKit.dp(this, 8);
            blp.rightMargin = UiKit.dp(this, 8);
            frame.addView(badge, blp);
        }
        frame.setOnClickListener(v -> onClick.run());
        return frame;
    }

    // ---- REPORTS HUB SCREEN (Z Fold 8 Ultra NO-SCROLL Unfolded Fit!) --------

    private void renderReportsHubScreen() {
        boolean wide = isWide();
        boolean land = isLandscape();
        // PB-273: show ALL lanes /api/lanes returns (no 8-lane cap).
        List<String> lanes = orderedLanes();

        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, wide ? 14 : 12);
        wrapper.setPadding(p, p, p, p);

        // Compact crisp header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout hLeft = new LinearLayout(this);
        hLeft.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText("Reports");
        title.setTextColor(UiKit.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, wide ? 22 : 20);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        int unreadTotal = lanesState != null ? lanesState.unreadTotal : store.getCachedUnreadTotal();
        TextView sub = UiKit.muted(this, lanes.size() + " live lanes"
                + (unreadTotal > 0 ? " · " + unreadTotal + " unread" : " · all caught up"));
        hLeft.addView(title);
        hLeft.addView(sub);
        hdr.addView(hLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button ref = UiKit.outlineButton(this, "Refresh");
        ref.setOnClickListener(v -> refreshLanesNow());
        hdr.addView(ref);
        wrapper.addView(hdr, UiKit.matchWrap(0));

        UiKit.addGap(this, wrapper, wide ? 10 : 12);

        if (wide) {
            // EQUAL-WEIGHT GRID: 4 cols (landscape) or 2 cols (portrait unfolded).
            // PB-273: all lanes are shown. Rows are weighted inside a fillViewport
            // ScrollView with a minimum row height, so 8-10 lanes still fill the
            // screen with no scrolling, and a longer list scrolls instead of clipping.
            int cols = land ? 4 : 2;
            int rows = (int) Math.ceil(lanes.size() / (double) cols);
            int gap = UiKit.dp(this, 10);

            LinearLayout grid = new LinearLayout(this);
            grid.setOrientation(LinearLayout.VERTICAL);
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false); // PB-291: tiles never shift to a text baseline
                row.setMinimumHeight(UiKit.dp(this, 112));
                for (int c = 0; c < cols; c++) {
                    int idx = r * cols + c;
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                    if (c > 0) clp.leftMargin = gap;
                    if (idx < lanes.size()) {
                        row.addView(buildReportTile(lanes.get(idx), true), clp);
                    } else {
                        row.addView(new View(this), clp);
                    }
                }
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                if (r > 0) rlp.topMargin = gap;
                grid.addView(row, rlp);
            }
            ScrollView gsv = newScreenScroll();
            gsv.setFillViewport(true);
            gsv.addView(grid, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            wrapper.addView(gsv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mountScreen(wrapper);
        } else {
            // Cover screen (<600dp): smooth scrollable 2-column grid
            ScrollView sv = newScreenScroll();
            sv.setFillViewport(true);
            LinearLayout grid = new LinearLayout(this);
            grid.setOrientation(LinearLayout.VERTICAL);
            int gap = UiKit.dp(this, 10);
            for (int i = 0; i < lanes.size(); i += 2) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBaselineAligned(false); // PB-291
                for (int c = 0; c < 2; c++) {
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            0, UiKit.dp(this, 128), 1f);
                    if (c > 0) clp.leftMargin = gap;
                    if (i + c < lanes.size()) row.addView(buildReportTile(lanes.get(i + c), false), clp);
                    else row.addView(new View(this), clp);
                }
                LinearLayout.LayoutParams rlp = UiKit.matchWrap(i == 0 ? 0 : gap);
                grid.addView(row, rlp);
            }
            sv.addView(grid);
            wrapper.addView(sv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mountScreen(wrapper);
        }
    }

    private View buildReportTile(final String laneId, boolean expand) {
        int unread = lanesState != null ? lanesState.unreadOf(laneId)
                : (store.getCachedUnread().containsKey(laneId) ? store.getCachedUnread().get(laneId) : 0);

        FrameLayout frame = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(UiKit.rippleCard(this, UiKit.CARD, unread > 0 ? 0xFFFDA4AF : UiKit.BORDER, 16));
        int p = UiKit.dp(this, expand ? 14 : 12);
        card.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(UiKit.iconBadge(this, UiKit.laneIconRes(laneId), UiKit.laneTone(laneId), expand ? 44 : 38));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView arrow = new TextView(this);
        arrow.setText("→");
        arrow.setTextColor(UiKit.GREEN);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        arrow.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(arrow);
        card.addView(top);

        if (expand) {
            card.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        } else {
            UiKit.addGap(this, card, 10);
        }

        TextView title = new TextView(this);
        title.setText(Models.laneTitle(laneId));
        title.setTextColor(UiKit.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, expand ? 16.5f : 14.5f);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);

        TextView sub = UiKit.muted(this, Models.laneSubtitle(laneId));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, expand ? 12 : 11);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, UiKit.dp(this, 2), 0, 0);
        card.addView(sub);

        frame.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (unread > 0) {
            TextView badge = UiKit.unreadBadge(this, unread);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.TOP | Gravity.END;
            blp.topMargin = UiKit.dp(this, 8);
            blp.rightMargin = UiKit.dp(this, 8);
            frame.addView(badge, blp);
        }

        frame.setOnClickListener(v -> openLane(laneId));
        return frame;
    }

    // ---- REPORT DETAIL SCREEN (ALL LANES) -----------------------------------

    private void openLane(String laneId) {
        // PB-279: opening a lane clears it from the new-report badge / notification.
        final String opened = laneId;
        bg.execute(() -> {
            try { ReportNotifier.clearLane(getApplicationContext(), opened); } catch (Exception ignored) {}
        });
        currentTab = Tab.REPORTS;
        activeLane = laneId;
        selectedRow = null;
        activeReportType = null;
        activeReturnFilter = "All";
        laneWhatsNew.remove(laneId);
        claimErrFp = null;
        claimErrMsg = null;
        pendingDetailScrollY = -1;
        buildNavItems(isWide());
        renderReportDetailScreen(laneId);
        fetchLane(laneId, false);
    }

    private void fetchLane(final String laneId, final boolean showToast) {
        bg.execute(() -> {
            try {
                ApiClient.LanePayload payload = api.getLaneReports(laneId);
                ui.post(() -> {
                    laneReports.put(laneId, payload.reports);
                    laneToday.put(laneId, payload.today);
                    laneWhatsNew.put(laneId, Models.mergeWhatsNew(laneWhatsNew.get(laneId), payload.whatsNew));
                    // In-flight settlement changes win over an older snapshot.
                    if ("settlements".equals(laneId) && settleBusy == 0) settleStates = payload.settleStates;
                    if (laneId.equals(activeLane) && currentTab == Tab.REPORTS) {
                        if (selectedRow == null) {
                            selectedRow = pickInitialRow(laneId, payload.reports);
                        } else {
                            // Keep currently selected key if still present
                            Models.ReportRow match = null;
                            for (Models.ReportRow r : payload.reports) {
                                if (r.key.equals(selectedRow.key)) { match = r; break; }
                            }
                            selectedRow = match != null ? match : pickInitialRow(laneId, payload.reports);
                        }
                        renderReportDetailScreen(laneId);
                        markCurrentReadIfNeeded(laneId, selectedRow);
                        if (showToast) toast("Updated " + Models.laneTitle(laneId));
                    }
                });
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("Could not load " + Models.laneTitle(laneId)));
            }
        });
    }

    private void markCurrentReadIfNeeded(final String laneId, final Models.ReportRow row) {
        if (row == null || !row.isDaily() || !row.unread) return;
        bg.execute(() -> {
            try {
                Models.UnreadUpdate u = api.markRead(laneId, row.key, row.revision);
                ui.post(() -> {
                    if (lanesState != null) {
                        lanesState = new Models.LanesState(
                                lanesState.today, lanesState.lanes, lanesState.apps, u.unread, u.unreadTotal);
                    }
                    WidgetHelper.refreshAll(MainActivity.this);
                    refreshNavBadges();
                });
            } catch (Exception ignored) {}
        });
    }

    private void renderReportDetailScreen(final String laneId) {
        contentHost.removeAllViews();
        detailScroll = null;
        boolean wide = isWide();

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        // Clean top bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(UiKit.CARD);
        topBar.setPadding(UiKit.dp(this, 8), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        int bp = UiKit.dp(this, 8);
        back.setPadding(bp, bp, bp, bp);
        back.setBackground(UiKit.rippleCard(this, Color.TRANSPARENT, Color.TRANSPARENT, 20));
        back.setOnClickListener(v -> {
            activeLane = null;
            selectedRow = null;
            activeReportType = null;
            renderCurrent();
        });
        topBar.addView(back, new LinearLayout.LayoutParams(UiKit.dp(this, 40), UiKit.dp(this, 40)));

        topBar.addView(UiKit.iconBadge(this, UiKit.laneIconRes(laneId), UiKit.laneTone(laneId), 32));

        LinearLayout tCol = new LinearLayout(this);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.setPadding(UiKit.dp(this, 10), 0, 0, 0);
        TextView t = UiKit.h2(this, Models.laneTitle(laneId));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        String stamp = selectedRow != null ? Models.updatedLabel(selectedRow) : "Loading…";
        TextView s = UiKit.muted(this, stamp);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        s.setSingleLine(true);
        tCol.addView(t);
        tCol.addView(s);
        topBar.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // PB-373: "N new" + Clear New whenever the lane has unread reports.
        View wnStrip = WhatsNewCard.headerStrip(this, Models.unreadOthers(laneReports.get(laneId), selectedRow),
                laneId.equals(wnBusyLane), wnActions(laneId));
        if (wnStrip != null) topBar.addView(wnStrip);

        Button refBtn = UiKit.outlineButton(this, "Refresh");
        refBtn.setOnClickListener(v -> fetchLane(laneId, true));
        topBar.addView(refBtn);

        page.addView(topBar, UiKit.matchWrap(0));
        View divider = new View(this);
        divider.setBackgroundColor(UiKit.BORDER);
        page.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(this, 1)));

        List<Models.ReportRow> rows = laneReports.get(laneId);
        if (rows == null) {
            LinearLayout loading = new LinearLayout(this);
            loading.setGravity(Gravity.CENTER);
            loading.setOrientation(LinearLayout.VERTICAL);
            ProgressBar pb = new ProgressBar(this);
            pb.getIndeterminateDrawable().setColorFilter(UiKit.NAVY, android.graphics.PorterDuff.Mode.SRC_IN);
            loading.addView(pb);
            TextView lt = UiKit.muted(this, "Loading " + Models.laneTitle(laneId) + "…");
            lt.setPadding(0, UiKit.dp(this, 10), 0, 0);
            loading.addView(lt);
            page.addView(loading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mountScreen(page);
            return;
        }

        if (rows.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(this, 24), UiKit.dp(this, 24), UiKit.dp(this, 24), UiKit.dp(this, 24));
            empty.addView(UiKit.muted(this, "No reports yet in " + Models.laneTitle(laneId) + "."));
            page.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mountScreen(page);
            return;
        }

        if (selectedRow == null) selectedRow = pickInitialRow(laneId, rows);

        // PB-281 v2.6.0: Travel Reports draws its own tabs, calendar and archive.
        if ("travel".equals(laneId)) {
            renderTravel(page, rows, wide);
            return;
        }

        // Controls bar: StockBot archive Spinner OR multi-type selector chips OR Return Track filters
        int pad = UiKit.dp(this, wide ? 16 : 12);
        LinearLayout ctrlWrap = new LinearLayout(this);
        ctrlWrap.setOrientation(LinearLayout.VERTICAL);
        ctrlWrap.setPadding(pad, UiKit.dp(this, 10), pad, 0);

        if ("stock".equals(laneId) && rows.size() > 1) {
            List<String> labels = new ArrayList<>();
            int selIdx = 0;
            for (int i = 0; i < rows.size(); i++) {
                Models.ReportRow r = rows.get(i);
                String lbl = r.displayDate() + " · " + Models.humanLabel(r.reportType)
                        + (r.unread ? "  ●" : "");
                labels.add(lbl);
                if (selectedRow != null && r.key.equals(selectedRow.key)) selIdx = i;
            }
            Spinner sp = new Spinner(this);
            sp.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(this, 1), UiKit.dp(this, 12)));
            sp.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
            ArrayAdapter<String> ad = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            sp.setAdapter(ad);
            final int initIdx = selIdx;
            sp.setSelection(selIdx, false);
            sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                private boolean first = true;
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                    if (first) { first = false; if (pos == initIdx) return; }
                    selectedRow = rows.get(pos);
                    renderReportDetailScreen(laneId);
                    markCurrentReadIfNeeded(laneId, selectedRow);
                }
                @Override public void onNothingSelected(AdapterView<?> parent) {}
            });
            ctrlWrap.addView(sp, UiKit.matchWrap(0));
            page.addView(ctrlWrap);
        } else {
            // PB-276: the legacy united_pay_claims chip is hidden once v2 exists;
            // PB-275: cards shows "Rewards Offers Report" first.
            List<String> types = Models.visibleReportTypes(laneId, rows);
            boolean hiddenOpen = selectedRow != null && Models.isHiddenType(laneId, rows, selectedRow.reportType);
            boolean unitedLedger = "united".equals(laneId) && UnitedModel.hasLedger(rows);
            if (unitedLedger) {
                // PB-286: the ledger draws its own year selector + "Earlier reports & archive";
                // no competing "Pay" pill. A legacy report opened from the archive gets a way back.
                if (selectedRow != null && !UnitedModel.isUnitedPay(selectedRow)) {
                    ViewGroup chips = UiKit.flowRow(this, 6, 5);
                    Button backToLedger = smallFilterChip("← Pay & Flights", false, true);
                    backToLedger.setOnClickListener(v -> {
                        activeReportType = UnitedModel.PAY_TYPE;
                        selectedRow = UnitedModel.unitedDefault(rows);
                        renderReportDetailScreen(laneId);
                        markCurrentReadIfNeeded(laneId, selectedRow);
                    });
                    chips.addView(backToLedger);
                    ctrlWrap.addView(chips);
                    TextView archNote = UiKit.muted(this, "Archived " + Models.humanLabel(selectedRow.reportType)
                            + " report · " + selectedRow.displayDate());
                    archNote.setPadding(0, UiKit.dp(this, 6), 0, 0);
                    ctrlWrap.addView(archNote);
                    page.addView(ctrlWrap);
                }
            } else if (hiddenOpen) {
                // A legacy report opened directly (search / history) still renders, with a way back.
                ViewGroup chips = UiKit.flowRow(this, 6, 5);
                Button backToV2 = smallFilterChip("← Active / Archived claims", false);
                backToV2.setOnClickListener(v -> {
                    activeReportType = Models.CLAIMS_V2;
                    selectedRow = Models.newestOfType(rows, Models.CLAIMS_V2);
                    renderReportDetailScreen(laneId);
                    markCurrentReadIfNeeded(laneId, selectedRow);
                });
                chips.addView(backToV2);
                ctrlWrap.addView(chips);
                page.addView(ctrlWrap);
            } else if (types.size() > 1) {
                ViewGroup chips = UiKit.flowRow(this, 6, 5);
                for (final String tp : types) {
                    boolean active = selectedRow != null && tp.equals(selectedRow.reportType);
                    Button b = smallFilterChip(Models.typeLabel(laneId, tp), active, "united".equals(laneId));
                    b.setOnClickListener(v -> {
                        activeReportType = tp;
                        for (Models.ReportRow r : rows) {
                            if (tp.equals(r.reportType)) { selectedRow = r; break; }
                        }
                        renderReportDetailScreen(laneId);
                        markCurrentReadIfNeeded(laneId, selectedRow);
                    });
                    chips.addView(b);
                }
                ctrlWrap.addView(chips);
                page.addView(ctrlWrap);
            }
            // PB-289: Return Track status filters (with counts), search and sort live in the returns table.
        }

        // Special virtualized ListView screen for Credit Card Max (2,790+ offers!)
        if ("cards".equals(laneId)) {
            String cardsToday = laneToday.containsKey(laneId) ? laneToday.get(laneId)
                    : (lanesState != null ? lanesState.today : "");
            View cardsHeader = ReportKit.header(this, laneId, rows, selectedRow, ReportKit.state(laneId, selectedRow),
                    Models.newestOfType(rows, selectedRow.reportType), r -> openLaneRow(laneId, r));
            View cardsWn = whatsNewCard(laneId, rows);
            if (cardsWn != null) {
                LinearLayout withWn = new LinearLayout(this);
                withWn.setOrientation(LinearLayout.VERTICAL);
                withWn.addView(cardsHeader, UiKit.matchWrap(0));
                withWn.addView(cardsWn, UiKit.matchWrap(12));
                cardsHeader = withWn;
            }
            // PB-291: the comment card is the last ListView footer of the offers screen.
            View cardsFooter = null;
            if (prepareCommentCard(laneId, selectedRow)) {
                LinearLayout holder = new LinearLayout(this);
                holder.setOrientation(LinearLayout.VERTICAL);
                holder.setPadding(0, UiKit.dp(this, 16), 0, 0);
                commentCard.attachTo(holder, UiKit.matchWrap(0));
                cardsFooter = holder;
            }
            // PB-375: "Newest Added" diffs against the newest offers_v2 report older than this one
            // (taken from the lane rows already loaded; no new request).
            offersState.prev = Offers.previousV2(rows, selectedRow);
            View cardsView = OffersScreen.build(this, selectedRow, cardsToday, wide, offersState, cardsHeader, cardsFooter);
            cardsView.setPadding(pad, UiKit.dp(this, 10), pad, 0);
            page.addView(cardsView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            mountScreen(page);
            return;
        }

        ScrollView sv = newScreenScroll();
        detailScroll = sv;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, UiKit.dp(this, 10), pad, UiKit.dp(this, 24));

        // PB-289 v2.6.2: United-style lane header strip ("Last updated" pill + collapsible
        // "Earlier reports & archive (N)") on every non-stock lane except the United ledger.
        boolean designLane = !"stock".equals(laneId) && !"united".equals(laneId);
        if (designLane) {
            body.addView(ReportKit.header(this, laneId, rows, selectedRow, ReportKit.state(laneId, selectedRow),
                    Models.newestOfType(rows, selectedRow.reportType), r -> openLaneRow(laneId, r)), UiKit.matchWrap(0));
        }
        // PB-373: What's New card at the top of the report.
        View wnCard = whatsNewCard(laneId, rows);
        if (wnCard != null) body.addView(wnCard, UiKit.matchWrap(designLane ? 12 : 0));

        // Optional rollup metrics banner (PB-289: clean table for non-stock lanes)
        if (designLane && selectedRow.metrics != null && selectedRow.metrics.length() > 0) {
            ReportKit.LaneState rls = ReportKit.state(laneId, selectedRow);
            LinearLayout mCard = ReportKit.section(this, "ROLLUP",
                    Models.fmtDay(selectedRow.from) + " – " + Models.fmtDay(selectedRow.to),
                    ReportDesign.count(selectedRow.count) + " reports · last snapshot in this period");
            LinearLayout mb = ReportKit.vbox(this);
            ReportKit.any(this, mb, "metrics", selectedRow.metrics, 0, rls, wide);
            if (selectedRow.flags != null && selectedRow.flags.length() > 0) {
                mb.addView(ReportKit.eyebrow(this, "Key flags", ReportKit.MUT), ReportKit.top(this, 12));
                ReportKit.any(this, mb, "flags", selectedRow.flags, 0, rls, wide);
            }
            mCard.addView(mb, ReportKit.top(this, 8));
            ReportKit.add(this, body, mCard);
        } else if (selectedRow.metrics != null && selectedRow.metrics.length() > 0) {
            LinearLayout mCard = UiKit.card(this, 14);
            mCard.addView(UiKit.eyebrow(this, "ROLLUP SUMMARY", UiKit.GREEN));
            mCard.addView(UiKit.h2(this, selectedRow.displayDate() + " · " + selectedRow.count + " reports"));
            UiKit.addGap(this, mCard, 8);
            GenericRenderer.renderInto(this, mCard, "metrics", selectedRow.metrics, 0);
            if (selectedRow.flags != null && selectedRow.flags.length() > 0) {
                UiKit.addGap(this, mCard, 8);
                mCard.addView(UiKit.eyebrow(this, "KEY FLAGS", UiKit.MUTED));
                GenericRenderer.renderInto(this, mCard, "flags", selectedRow.flags, 0);
            }
            body.addView(mCard, UiKit.matchWrap(0));
            UiKit.addGap(this, body, 12);
        }

        String today = laneToday.containsKey(laneId) ? laneToday.get(laneId)
                : (lanesState != null ? lanesState.today : "");
        boolean isLatest = !rows.isEmpty() && selectedRow.key.equals(rows.get(0).key);

        switch (laneId) {
            case "stock":
                ReportRenderers.renderStock(this, body, selectedRow, wide);
                break;
            case "returns":
                ReportRenderers.renderReturns(this, body, selectedRow, isLatest, today, wide, activeReturnFilter,
                        new ReportRenderers.ReturnActions() {
                            @Override public void onDownloadFridayPdf() { downloadFridayPdf(); }
                            @Override public void onSaveReturn(String date, int revision, String id,
                                                               String requested, String sent, String received,
                                                               String hitQuicken, String notes, Dialog dlg, Button saveBtn) {
                                saveBtn.setEnabled(false);
                                saveBtn.setText("Saving…");
                                bg.execute(() -> {
                                    try {
                                        api.editReturn(date, revision, id, requested, sent, received, hitQuicken, notes);
                                        ui.post(() -> {
                                            dlg.dismiss();
                                            toast("Timeline saved");
                                            fetchLane("returns", false);
                                        });
                                    } catch (Exception ex) {
                                        ui.post(() -> {
                                            saveBtn.setEnabled(true);
                                            saveBtn.setText("Save timeline");
                                            toast(ex.getMessage() == null ? "Could not save timeline." : ex.getMessage());
                                        });
                                    }
                                });
                            }
                        }, returnHost);
                break;
            case "health":
                final Models.ReportRow healthRow = selectedRow;
                ReportRenderers.renderHealth(this, body, selectedRow, wide, () -> exportHealthPdf(healthRow));
                break;
            case "claims":
                if (Models.isClaimsV2(selectedRow)) {
                    // Buttons only on the newest v2 report (the one the server moves on).
                    Models.ReportRow newestV2 = Models.newestOfType(rows, Models.CLAIMS_V2);
                    boolean isNewestV2 = newestV2 != null && newestV2.key.equals(selectedRow.key);
                    ReportRenderers.renderClaimsV2(this, body, selectedRow, wide, isNewestV2,
                            new ReportRenderers.ClaimsUiState(claimsSide, claimBusyFp, claimErrFp, claimErrMsg),
                            new ReportRenderers.ClaimActions() {
                                @Override public void onClaimsSide(String side) { setClaimsSide(side); }
                                @Override public void onClaimMove(String direction, int index, String fp) {
                                    moveClaimRow(direction, index, fp);
                                }
                            });
                } else {
                    ReportRenderers.renderClaims(this, body, selectedRow, wide);
                }
                break;
            case "settlements":
                ReportRenderers.renderSettlements(this, body, selectedRow, wide,
                        new ReportRenderers.SettleUiState(settleSide, settleStates, settleOpenNotes,
                                settleDetailsOpen, today),
                        new ReportRenderers.SettleActions() {
                            @Override public void onSettleSide(String side) {
                                settleSide = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
                                rerenderDetailKeepScroll();
                            }
                            @Override public void onSettleAction(String id, String action, String name) {
                                settleAct(id, action, name, false);
                            }
                            @Override public void onToggleNotes(String id) {
                                if (!settleOpenNotes.remove(id)) settleOpenNotes.add(id);
                                rerenderDetailKeepScroll();
                            }
                            @Override public void onToggleDetails() {
                                settleDetailsOpen = !settleDetailsOpen;
                                rerenderDetailKeepScroll();
                            }
                        });
                break;
            case "usage":
                ReportRenderers.renderUsage(this, body, selectedRow, wide, proposalHost);
                break;
            case "united":
                if (UnitedModel.isUnitedPay(selectedRow)) {
                    // PB-286 v2.6.1: native United Day/Light Mode Pay & Flights ledger.
                    UnitedScreen.render(this, body, rows, selectedRow, unitedState, wide, new UnitedScreen.Actions() {
                        @Override public void onOpen(Models.ReportRow row) {
                            selectedRow = row;
                            activeReportType = row.reportType;
                            renderReportDetailScreen("united");
                            markCurrentReadIfNeeded("united", row);
                        }
                        @Override public void onRerender() { rerenderDetailKeepScroll(); }
                    });
                } else {
                    ReportRenderers.renderGenericCard(this, body,
                            Models.humanLabel(selectedRow.reportType), selectedRow.data);
                }
                break;
            case "privacy":
                // PB-289 v2.6.2: dedicated Privacy Scrubber screen (KPIs, summary, tables).
                ReportRenderers.renderPrivacy(this, body, selectedRow, wide);
                break;
            case "rep":
                if (RepModel.isRep(selectedRow)) {
                    // PB-338 v2.6.11: Website Analytics in the native Claims & Payouts layout.
                    RepReport.render(this, body, rows, selectedRow, wide, repSide, side -> {
                        repSide = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
                        rerenderDetailKeepScroll();
                    });
                } else {
                    ReportRenderers.renderGeneric(this, body, laneId, selectedRow, wide);
                }
                break;
            case "pricedrop":
                if (PriceDropModel.TYPE.equals(selectedRow.reportType) && selectedRow.metrics == null) {
                    final Models.ReportRow pdRow = selectedRow;
                    PriceDropReport.render(this, body, selectedRow, wide, pdSide, pdBusyRow, new PriceDropReport.Actions() {
                        @Override public void onSide(String side) {
                            pdSide = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
                            rerenderDetailKeepScroll();
                        }
                        @Override public void onOkToContact(String rowId, boolean ok) { decidePriceDrop(pdRow, rowId, ok); }
                        @Override public void onExport(String format) { exportPriceDrop(pdRow, format); }
                    });
                } else {
                    ReportRenderers.renderGeneric(this, body, laneId, selectedRow, wide);
                }
                break;
            default:
                ReportRenderers.renderGeneric(this, body, laneId, selectedRow, wide);
                break;
        }

        // PB-291: universal comment card at the bottom of every report (stock + United ledger too).
        addCommentCard(body, laneId, selectedRow);

        sv.addView(body);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mountScreen(page);
        if (pendingDetailScrollY >= 0) {
            final int y = pendingDetailScrollY;
            pendingDetailScrollY = -1;
            sv.post(() -> sv.scrollTo(0, y));
        }
    }

    /** PB-291: keeps one comment card per shown report; a different report gets a new card. */
    private boolean prepareCommentCard(String laneId, Models.ReportRow row) {
        if (row == null || laneId == null) return false;
        if (commentCard != null && commentCard.isFor(laneId, row)) return true;
        if (commentCard != null) commentCard.dispose();
        commentCard = CommentCard.create(this, commentHost, laneId, row);
        return commentCard != null;
    }

    /** PB-291: appends the "Comment / Request Bot Update" card (same view while the report is unchanged). */
    private void addCommentCard(LinearLayout parent, String laneId, Models.ReportRow row) {
        if (!prepareCommentCard(laneId, row)) return;
        commentCard.attachTo(parent, UiKit.matchWrap(UiKit.dp(this, 16)));
    }

    // ---- PB-373: What's New + Clear New ---------------------------------------------

    private WhatsNewCard.Actions wnActions(final String laneId) {
        return new WhatsNewCard.Actions() {
            @Override public void onOpen(Models.ReportRow r) {
                if ("travel".equals(laneId)) {
                    if (!TravelModel.isBrief(r)) travelState.view = "overview";
                    selectedRow = r;
                    renderReportDetailScreen("travel");
                    markCurrentReadIfNeeded("travel", r);
                } else openLaneRow(laneId, r);
            }
            @Override public void onClear() { clearNew(laneId); }
        };
    }

    private View whatsNewCard(String laneId, List<Models.ReportRow> rows) {
        return WhatsNewCard.build(this, laneWhatsNew.get(laneId), rows, selectedRow,
                laneId.equals(wnBusyLane), wnActions(laneId));
    }

    /** Marks every report of the lane read on the server (POST /api/:lane/read-all). */
    private void clearNew(final String laneId) {
        if (wnBusyLane != null) return;
        wnBusyLane = laneId;
        rerenderDetailKeepScroll();
        bg.execute(() -> {
            try {
                Models.UnreadUpdate u = api.markAllRead(laneId);
                ui.post(() -> {
                    wnBusyLane = null;
                    laneWhatsNew.remove(laneId);
                    if (lanesState != null) {
                        lanesState = new Models.LanesState(
                                lanesState.today, lanesState.lanes, lanesState.apps, u.unread, u.unreadTotal);
                    }
                    try { ReportNotifier.clearLane(getApplicationContext(), laneId); } catch (Exception ignored) {}
                    WidgetHelper.refreshAll(MainActivity.this);
                    refreshNavBadges();
                    toast("Cleared. No new reports in " + Models.laneTitle(laneId) + ".");
                    fetchLane(laneId, false);
                });
            } catch (ApiClient.ApiException e) {
                ui.post(() -> {
                    wnBusyLane = null;
                    if (e.status == 401) forceSignOutLocal();
                    else { toast(e.getMessage()); rerenderDetailKeepScroll(); }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    wnBusyLane = null;
                    toast("Could not clear new reports.");
                    rerenderDetailKeepScroll();
                });
            }
        });
    }

    /** PB-289: open another report of the lane from the header archive / notice. */
    private void openLaneRow(String laneId, Models.ReportRow r) {
        if (r == null) return;
        selectedRow = r;
        activeReportType = r.reportType;
        renderReportDetailScreen(laneId);
        markCurrentReadIfNeeded(laneId, r);
    }

    private Models.ReportRow pickInitialRow(String laneId, List<Models.ReportRow> rows) {
        if (rows == null || rows.isEmpty()) return null;
        if (activeReportType != null && !Models.isHiddenType(laneId, rows, activeReportType)) {
            for (Models.ReportRow r : rows) {
                if (activeReportType.equals(r.reportType)) return r;
            }
        }
        // Claims lane: prefer the v2 Active / Archived report (client.js claimsDefault).
        if ("claims".equals(laneId)) return Models.claimsDefault(rows);
        // Travel (PB-281): the living overview; briefs open from the calendar / archive.
        if ("travel".equals(laneId)) return TravelModel.latestOverview(rows);
        // Cards lane (PB-275): newest offers_v2 unless a newer legacy report exists.
        if ("cards".equals(laneId)) return Offers.cardsDefault(rows);
        // United (PB-286): newest Pay & Flights schedule is the default view.
        if ("united".equals(laneId)) return UnitedModel.unitedDefault(rows);
        return rows.get(0);
    }

    // ---- CLAIMS v2: Active / Archived toggle + Archive / Restore -------------

    /** Re-render the report detail in place, keeping the scroll position. */
    private void rerenderDetailKeepScroll() {
        if (activeLane == null || currentTab != Tab.REPORTS) return;
        if (detailScroll != null) pendingDetailScrollY = detailScroll.getScrollY();
        renderReportDetailScreen(activeLane);
    }

    private void setClaimsSide(String side) {
        claimsSide = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
        claimErrFp = null;
        claimErrMsg = null;
        rerenderDetailKeepScroll();
    }

    private void moveClaimRow(final String direction, final int index, final String fp) {
        final Models.ReportRow report = selectedRow;
        if (claimBusyFp != null || report == null || !Models.isClaimsV2(report)) return;
        claimBusyFp = fp;
        claimErrFp = null;
        claimErrMsg = null;
        rerenderDetailKeepScroll();
        final String date = Models.dateOf(report);
        final int revision = report.revision;
        bg.execute(() -> {
            try {
                final Models.ReportRow updated = api.moveClaim(date, revision, direction, index, fp);
                ui.post(() -> {
                    claimBusyFp = null;
                    List<Models.ReportRow> rows = laneReports.get("claims");
                    if (rows != null) laneReports.put("claims", Models.replaceRow(rows, updated));
                    if (selectedRow != null && selectedRow.key.equals(updated.key)) selectedRow = updated;
                    rerenderDetailKeepScroll();
                    toast("archive".equals(direction) ? "Moved to Archived" : "Moved to Active");
                });
            } catch (ApiClient.ApiException e) {
                ui.post(() -> {
                    claimBusyFp = null;
                    if (e.status == 401) {
                        // Session expired: the normal sign-in screen.
                        forceSignOutLocal();
                    } else if (e.status == 409 || e.status == 404) {
                        claimErrFp = fp;
                        claimErrMsg = "This list changed since it loaded. It has been refreshed; please try again.";
                        rerenderDetailKeepScroll();
                        if (detailScroll != null) pendingDetailScrollY = detailScroll.getScrollY();
                        fetchLane("claims", false);
                    } else {
                        claimErrFp = fp;
                        claimErrMsg = e.getMessage() == null || e.getMessage().isEmpty()
                                ? "Could not move this claim. Try again." : e.getMessage();
                        rerenderDetailKeepScroll();
                    }
                });
            } catch (Exception e) {
                ui.post(() -> {
                    claimBusyFp = null;
                    claimErrFp = fp;
                    claimErrMsg = "Network error. Try again.";
                    rerenderDetailKeepScroll();
                });
            }
        });
    }

    // ---- SETTLEMENTS (PB-274): swipe Archive / Restore / Delete + Undo ------

    /**
     * Optimistic: the card moves and counts update at once, then
     * POST /api/settlements/state confirms. On failure the card is put back and
     * a message is shown; 401 goes to sign-in.
     */
    private void settleAct(final String id, final String action, final String name, final boolean undo) {
        final String prev = Models.settleStateOf(settleStates, id);
        final String next = Models.settleTarget(action);
        if (next == null || !Models.isSettleId(id) || (!undo && prev.equals(next))) return;
        settleStates = Models.withSettleState(settleStates, id, next);
        settleBusy++;
        if (undo) hideUndoBar();
        else showUndoBar(id, prev, next, name);
        rerenderSettlements();
        bg.execute(() -> {
            try {
                final Map<String, String> states = api.setSettlementState(id, action);
                ui.post(() -> {
                    settleBusy = Math.max(0, settleBusy - 1);
                    if (undo) toast("Undone");
                    if (settleBusy == 0 && !states.equals(settleStates)) {
                        settleStates = states;
                        rerenderSettlements();
                    }
                });
            } catch (ApiClient.ApiException e) {
                ui.post(() -> {
                    settleBusy = Math.max(0, settleBusy - 1);
                    if (e.status == 401) {
                        forceSignOutLocal();
                        return;
                    }
                    settleFailed(id, prev, e.getMessage() == null || e.getMessage().isEmpty()
                            ? "Could not update this settlement. Try again." : e.getMessage());
                });
            } catch (Exception e) {
                ui.post(() -> {
                    settleBusy = Math.max(0, settleBusy - 1);
                    settleFailed(id, prev, "Network error. The settlement was put back.");
                });
            }
        });
    }

    private void settleFailed(String id, String prev, String msg) {
        settleStates = Models.withSettleState(settleStates, id, prev);
        if (id.equals(undoId)) hideUndoBar();
        rerenderSettlements();
        toast(msg);
    }

    private void rerenderSettlements() {
        if ("settlements".equals(activeLane)) rerenderDetailKeepScroll();
    }

    /** Bottom Undo banner for ~6 s after Archive / Delete / Restore. */
    private void showUndoBar(String id, String prev, String next, String name) {
        undoId = id;
        undoPrev = prev;
        undoName = name;
        if (undoBar == null) {
            undoBar = new LinearLayout(this);
            undoBar.setOrientation(LinearLayout.HORIZONTAL);
            undoBar.setGravity(Gravity.CENTER_VERTICAL);
            undoBar.setBackground(UiKit.roundRect(0xFF103338, 0xFF103338, 0, UiKit.dp(this, 12)));
            undoBar.setElevation(UiKit.dp(this, 8));
            int p = UiKit.dp(this, 8);
            undoBar.setPadding(UiKit.dp(this, 16), p, p, p);
            undoBar.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            undoText = new TextView(this);
            undoText.setTextColor(Color.WHITE);
            undoText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            undoText.setSingleLine(true);
            undoText.setEllipsize(TextUtils.TruncateAt.END);
            undoBar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button undoBtn = new Button(this);
            undoBtn.setText("Undo");
            undoBtn.setAllCaps(false);
            undoBtn.setTypeface(Typeface.DEFAULT_BOLD);
            undoBtn.setTextColor(UiKit.NAVY);
            undoBtn.setBackground(UiKit.roundRect(UiKit.LIME, UiKit.LIME, 0, UiKit.dp(this, 18)));
            undoBtn.setMinHeight(UiKit.dp(this, 40));
            undoBtn.setMinimumHeight(UiKit.dp(this, 40));
            undoBtn.setPadding(UiKit.dp(this, 18), 0, UiKit.dp(this, 18), 0);
            undoBtn.setStateListAnimator(null);
            undoBtn.setContentDescription("Undo last settlement change");
            undoBtn.setOnClickListener(v -> undoSettle());
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = UiKit.dp(this, 12);
            undoBar.addView(undoBtn, blp);
        }
        String what = Models.SETTLE_ARCHIVED.equals(next) ? "Archived"
                : Models.SETTLE_DELETED.equals(next) ? "Deleted" : "Restored to Active";
        undoText.setText(what + " · " + name);
        // Sit just above the bottom navigation (or the screen edge).
        int bottom = UiKit.dp(this, 12);
        if (contentHost != null && rootFrame != null && contentHost.getHeight() > 0) {
            int[] a = new int[2], b = new int[2];
            contentHost.getLocationInWindow(a);
            rootFrame.getLocationInWindow(b);
            int gap = (b[1] + rootFrame.getHeight() - rootFrame.getPaddingBottom()) - (a[1] + contentHost.getHeight());
            bottom += Math.max(0, gap);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        int side = UiKit.dp(this, 12);
        lp.setMargins(side, 0, side, bottom);
        if (undoBar.getParent() != rootFrame) {
            if (undoBar.getParent() instanceof ViewGroup) ((ViewGroup) undoBar.getParent()).removeView(undoBar);
            rootFrame.addView(undoBar, lp);
        } else {
            undoBar.setLayoutParams(lp);
            undoBar.bringToFront();
        }
        undoBar.setVisibility(View.VISIBLE);
        ui.removeCallbacks(undoHide);
        ui.postDelayed(undoHide, 6000);
    }

    private void hideUndoBar() {
        ui.removeCallbacks(undoHide);
        undoId = null;
        undoPrev = null;
        undoName = null;
        if (undoBar != null) undoBar.setVisibility(View.GONE);
    }

    private void undoSettle() {
        if (undoId == null) return;
        String id = undoId, prev = undoPrev, name = undoName;
        hideUndoBar();
        // Undo = the inverse action, back to the previous state.
        settleAct(id, Models.settleUndoAction(prev), name, true);
    }

    private Button smallFilterChip(String text, boolean active) {
        return smallFilterChip(text, active, false);
    }

    /** legacyLook = the exact v2.6.1 chip (United lane keeps its v2.6.1 controls). */
    private Button smallFilterChip(String text, boolean active, boolean legacyLook) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        if (legacyLook) {
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            b.setTextColor(active ? Color.WHITE : UiKit.NAVY);
            b.setBackground(UiKit.roundRect(
                    active ? UiKit.NAVY : UiKit.CARD,
                    active ? UiKit.NAVY : UiKit.BORDER,
                    UiKit.dp(this, 1), UiKit.dp(this, 14)));
            b.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 4), UiKit.dp(this, 11), UiKit.dp(this, 4));
            b.setMinHeight(UiKit.dp(this, 32));
            b.setMinimumHeight(UiKit.dp(this, 32));
            return b;
        }
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        // PB-289: United ledger tab look (blue when active). Stock never uses these chips;
        // the United lane passes legacyLook so it stays exactly as in v2.6.1.
        b.setTextColor(active ? Color.WHITE : ReportKit.NAVY);
        b.setBackground(UiKit.roundRect(
                active ? ReportKit.BLUE : Color.WHITE,
                active ? ReportKit.BLUE : ReportKit.PILL_LINE,
                UiKit.dp(this, 1), UiKit.dp(this, 14)));
        b.setStateListAnimator(null);
        b.setPadding(UiKit.dp(this, 11), UiKit.dp(this, 4), UiKit.dp(this, 11), UiKit.dp(this, 4));
        b.setMinHeight(UiKit.dp(this, 32));
        b.setMinimumHeight(UiKit.dp(this, 32));
        return b;
    }

    // ---- GLOBAL SEARCH SCREEN -----------------------------------------------

    private void renderSearchScreen() {
        boolean wide = isWide();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, wide ? 20 : 14);
        page.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("Search");
        title.setTextColor(UiKit.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        page.addView(title);
        page.addView(UiKit.muted(this, "Instant search across all " + orderedLanes().size() + " App Playground report lanes."));

        EditText box = UiKit.input(this, "Search tickers, returns, cards, labs, claims…");
        box.setSingleLine(true);
        if (!searchQuery.isEmpty()) box.setText(searchQuery);
        page.addView(box, UiKit.matchWrap(UiKit.dp(this, 10)));

        final ScrollView sv = newScreenScroll();
        final LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 24));
        sv.addView(results);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final Runnable paint = () -> {
            results.removeAllViews();
            String q = searchQuery.trim();
            if (q.isEmpty()) {
                results.addView(UiKit.muted(this, "Type a keyword to search across loaded reports."));
                return;
            }
            if (laneReports.size() < orderedLanes().size() && searchLoading) {
                results.addView(UiKit.muted(this, "Loading all " + orderedLanes().size() + " lanes… (" + laneReports.size() + "/" + orderedLanes().size() + ")"));
            }
            int hits = 0;
            for (final String l : orderedLanes()) {
                if (Models.matchesSearch(q, Models.laneTitle(l), l)) {
                    results.addView(searchHitCard(Models.laneTitle(l), "Open lane", l, null),
                            UiKit.matchWrap(hits == 0 ? 0 : UiKit.dp(this, 7)));
                    hits++;
                }
                List<Models.ReportRow> rows = laneReports.get(l);
                if (rows == null) continue;
                for (final Models.ReportRow r : rows) {
                    if (hits >= 80) break;
                    if (Models.matchesSearch(q, Models.laneTitle(l), r.reportType, r.date, r.data)) {
                        results.addView(searchHitCard(
                                Models.laneTitle(l) + " · " + Models.humanLabel(r.reportType),
                                r.displayDate(), l, r),
                                UiKit.matchWrap(hits == 0 ? 0 : UiKit.dp(this, 7)));
                        hits++;
                    }
                }
            }
            if (hits == 0 && !searchLoading) {
                results.addView(UiKit.muted(this, "No matching reports found for \"" + q + "\"."));
            }
        };

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                searchQuery = s.toString();
                if (!searchQuery.trim().isEmpty() && laneReports.size() < orderedLanes().size() && !searchLoading) {
                    searchLoading = true;
                    bg.execute(() -> {
                        for (String l : orderedLanes()) {
                            if (laneReports.containsKey(l)) continue;
                            try {
                                ApiClient.LanePayload pl = api.getLaneReports(l);
                                ui.post(() -> {
                                    laneReports.put(l, pl.reports);
                                    laneToday.put(l, pl.today);
                                    if (currentTab == Tab.SEARCH) paint.run();
                                });
                            } catch (Exception ignored) {}
                        }
                        ui.post(() -> { searchLoading = false; if (currentTab == Tab.SEARCH) paint.run(); });
                    });
                }
                paint.run();
            }
        });

        paint.run();
        mountScreen(page);
    }

    private View searchHitCard(String title, String rightLabel, final String laneId, final Models.ReportRow row) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setBackground(UiKit.rippleCard(this, UiKit.CARD, UiKit.BORDER, 12));
        int p = UiKit.dp(this, 13);
        c.setPadding(p, p, p, p);
        c.addView(UiKit.iconBadge(this, UiKit.laneIconRes(laneId), UiKit.laneTone(laneId), 34));
        TextView t = UiKit.h2(this, title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 8), 0);
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(UiKit.muted(this, rightLabel));
        c.setOnClickListener(v -> {
            currentTab = Tab.REPORTS;
            activeLane = laneId;
            selectedRow = row;
            activeReportType = row != null ? row.reportType : null;
            buildNavItems(isWide());
            renderReportDetailScreen(laneId);
            if (!laneReports.containsKey(laneId)) fetchLane(laneId, false);
            else markCurrentReadIfNeeded(laneId, row);
        });
        return c;
    }

    // ---- SETTINGS SCREEN ----------------------------------------------------

    private void renderSettingsScreen() {
        boolean wide = isWide();
        ScrollView sv = newScreenScroll();
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = UiKit.dp(this, wide ? 20 : 14);
        // Extra bottom padding so the last card clears the bottom bar / gesture area cleanly.
        body.setPadding(p, p, p, p + UiKit.dp(this, 24));

        TextView title = new TextView(this);
        title.setText("Settings");
        title.setTextColor(UiKit.TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        body.addView(title);
        body.addView(UiKit.muted(this, "App Playground v" + installedVersion() + " Native · Direct HTTPS REST"));

        if (restricted) {
            LinearLayout banner = UiKit.darkHeroCard(this, 14);
            banner.addView(UiKit.eyebrow(this, "ACTION REQUIRED", UiKit.LIME));
            TextView msg = new TextView(this);
            msg.setText("Change your initial password to unlock your reports.");
            msg.setTextColor(Color.WHITE);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            banner.addView(msg);
            body.addView(banner, UiKit.matchWrap(UiKit.dp(this, 12)));
        }

        // Connection status card
        LinearLayout statusCard = UiKit.card(this, 14);
        statusCard.addView(UiKit.h2(this, "Connection"));
        UiKit.addGap(this, statusCard, 6);
        statusCard.addView(GenericRenderer.kvRow(this, "Server", "url", Models.ORIGIN));
        statusCard.addView(GenericRenderer.kvRow(this, "Session", "session", sessionSummary()),
                UiKit.matchWrap(UiKit.dp(this, 4)));
        statusCard.addView(GenericRenderer.kvRow(this, "Engine", "engine", "100% Native Android (no WebView)"),
                UiKit.matchWrap(UiKit.dp(this, 4)));
        if (settingsInfo != null) {
            statusCard.addView(GenericRenderer.kvRow(this, "Passkey", "passkey",
                    settingsInfo.passkeyEnrolled ? "Enrolled" : "Not enrolled"),
                    UiKit.matchWrap(UiKit.dp(this, 4)));
        }
        UiKit.addGap(this, statusCard, 12);
        LinearLayout actRow = UiKit.gridRow(this, 8);
        Button refWidgets = UiKit.outlineButton(this, "Refresh Widgets");
        refWidgets.setOnClickListener(v -> {
            WidgetHelper.refreshAll(this);
            refreshLanesNow();
            toast("Widgets refreshed");
        });
        actRow.addView(refWidgets, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button signOut = UiKit.primaryButton(this, "Sign Out / Lock");
        signOut.setOnClickListener(v -> bg.execute(() -> {
            api.lock();
            ui.post(this::signOutLocalManual);
        }));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = UiKit.dp(this, 8);
        actRow.addView(signOut, slp);
        statusCard.addView(actRow);
        body.addView(statusCard, UiKit.matchWrap(UiKit.dp(this, 12)));

        // PB-279: trusted phone + devices, and new-report notifications.
        if (!restricted) {
            // PB-279 v2.5.1: hidden on API 26-27 and on phones without biometric hardware.
            BiometricPolicy.Availability bioAvail = BiometricAuth.availability(this);
            if (BiometricPolicy.showSettingsCard(bioAvail) || BiometricAuth.isEnrolled(this)) {
                body.addView(buildBiometricCard(bioAvail), UiKit.matchWrap(UiKit.dp(this, 12)));
            }
            body.addView(buildDevicesCard(), UiKit.matchWrap(UiKit.dp(this, 12)));
            body.addView(buildNotificationsCard(), UiKit.matchWrap(UiKit.dp(this, 12)));
        }

        // App Updates card (GitHub Releases)
        body.addView(buildUpdatesCard(), UiKit.matchWrap(UiKit.dp(this, 12)));

        // Change password card
        LinearLayout pwCard = UiKit.card(this, 14);
        pwCard.addView(UiKit.h2(this, "Change password"));
        pwCard.addView(UiKit.muted(this, "Changing your password signs out every other session."));
        UiKit.addGap(this, pwCard, 8);
        final EditText curEt = UiKit.input(this, "Current password");
        curEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText newEt = UiKit.input(this, "New password");
        newEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText cfmEt = UiKit.input(this, "Confirm new password");
        cfmEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pwCard.addView(curEt, UiKit.matchWrap(0));
        pwCard.addView(newEt, UiKit.matchWrap(UiKit.dp(this, 8)));
        pwCard.addView(cfmEt, UiKit.matchWrap(UiKit.dp(this, 8)));

        final TextView note = new TextView(this);
        note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        note.setPadding(0, UiKit.dp(this, 6), 0, 0);
        pwCard.addView(note);

        final Button chgBtn = UiKit.limeButton(this, "Update Password");
        chgBtn.setOnClickListener(v -> {
            String c = curEt.getText().toString();
            String n = newEt.getText().toString();
            String cf = cfmEt.getText().toString();
            if (c.isEmpty() || n.isEmpty() || !n.equals(cf)) {
                note.setTextColor(UiKit.BAD_FG);
                note.setText("Enter current password and matching new passwords.");
                return;
            }
            chgBtn.setEnabled(false);
            bg.execute(() -> {
                try {
                    api.changePassword(c, n, cf);
                    // PB-279 v2.5.1: the server revoked every biometric token.
                    final boolean hadBio = BiometricAuth.isEnrolled(MainActivity.this);
                    BiometricAuth.clear(MainActivity.this);
                    settingsInfo = null;
                    if (restricted) {
                        Models.LanesState s = api.getLanes();
                        ui.post(() -> {
                            restricted = false;
                            lanesState = s;
                            currentTab = Tab.HOME;
                            buildNavItems(isWide());
                            renderCurrent();
                            toast("Password updated!");
                        });
                    } else {
                        ui.post(() -> {
                            curEt.setText(""); newEt.setText(""); cfmEt.setText("");
                            note.setTextColor(UiKit.GOOD_FG);
                            note.setText("Password changed. Other sessions were signed out."
                                    + (hadBio ? " Biometric sign-in was turned off; turn it on again above." : ""));
                            chgBtn.setEnabled(true);
                        });
                    }
                } catch (Exception ex) {
                    ui.post(() -> {
                        note.setTextColor(UiKit.BAD_FG);
                        note.setText(ex.getMessage());
                        chgBtn.setEnabled(true);
                    });
                }
            });
        });
        pwCard.addView(chgBtn, UiKit.matchWrap(UiKit.dp(this, 8)));
        body.addView(pwCard, UiKit.matchWrap(UiKit.dp(this, 12)));

        sv.addView(body);
        mountScreen(sv);

        // v2.1.1 (PB-266): v2.1.0 called renderSettingsScreen() again from this callback
        // WITHOUT clearing contentHost, so a second transparent ScrollView was stacked on
        // top of the first and the original Settings stayed visible behind it while
        // scrolling. Now the loaded passkey row is patched into the live Connection card
        // in place (no stacking, no lost password input), and only one fetch runs at a time.
        if (settingsInfo == null && !settingsFetchInFlight) {
            settingsFetchInFlight = true;
            final LinearLayout liveStatusCard = statusCard;
            bg.execute(() -> {
                try {
                    final long fetchStartedAt = System.currentTimeMillis();
                    Models.SettingsInfo info = api.getSettings();
                    if (info != null) store.setSessionInfo(info.sessionTrusted, info.sessionExpiresAt);
                    // PB-279 v2.5.1: revoked elsewhere (password change / sign out all
                    // devices on another device)? Drop the now useless local token.
                    // (Ignore a response that started before a fresh local enrollment.)
                    final boolean bioDropped = info != null
                            && BiometricAuth.enrolledAt(MainActivity.this) < fetchStartedAt
                            && BiometricPolicy.shouldDropLocal(
                            BiometricAuth.isEnrolled(MainActivity.this), info.sessionTrusted, info.biometricEnrolled);
                    if (bioDropped) BiometricAuth.clear(MainActivity.this);
                    ui.post(() -> {
                        settingsFetchInFlight = false;
                        settingsInfo = info;
                        if (info == null || isFinishing()) return;
                        if (bioDropped && (restricted || currentTab == Tab.SETTINGS)) {
                            toast("Biometric sign-in was turned off on the server");
                            renderCurrent();
                            return;
                        }
                        paintDevices();
                        boolean settingsVisible = restricted || currentTab == Tab.SETTINGS;
                        if (settingsVisible && liveStatusCard.isAttachedToWindow()
                                && liveStatusCard.getChildCount() >= SETTINGS_PASSKEY_ROW_INDEX) {
                            liveStatusCard.addView(GenericRenderer.kvRow(this, "Passkey", "passkey",
                                    info.passkeyEnrolled ? "Enrolled" : "Not enrolled"),
                                    SETTINGS_PASSKEY_ROW_INDEX, UiKit.matchWrap(UiKit.dp(this, 4)));
                        } else if (settingsVisible) {
                            renderCurrent(); // renderCurrent() clears contentHost first
                        }
                    });
                } catch (ApiClient.ApiException e) {
                    ui.post(() -> settingsFetchInFlight = false);
                    if (e.status == 401) ui.post(this::forceSignOutLocal);
                } catch (Exception ignored) {
                    ui.post(() -> settingsFetchInFlight = false);
                }
            });
        }
    }

    // ---- PB-279: trusted phone, devices and notifications ----------------------

    private LinearLayout devicesBody = null;

    private static String fmtWhen(long ms) {
        if (ms <= 0L) return "unknown";
        return new java.text.SimpleDateFormat("EEE, MMM d, h:mm a", Locale.US).format(new java.util.Date(ms));
    }

    private String sessionSummary() {
        if (store.isTrusted()) {
            return "Trusted phone · signed in until " + fmtWhen(store.getExpiresAt());
        }
        return "Active (Keystore AES-256-GCM)";
    }

    private View buildDevicesCard() {
        LinearLayout card = UiKit.card(this, 14);
        card.addView(UiKit.h2(this, "Devices"));
        card.addView(UiKit.muted(this, "This phone stays signed in for 7 days after each sign-in, even when idle or after the server restarts."));
        devicesBody = new LinearLayout(this);
        devicesBody.setOrientation(LinearLayout.VERTICAL);
        card.addView(devicesBody, UiKit.matchWrap(UiKit.dp(this, 8)));
        paintDevices();
        UiKit.addGap(this, card, 10);
        Button revoke = UiKit.outlineButton(this, "Sign out all devices");
        revoke.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Sign out all devices?")
                .setMessage("Every other phone, tablet and browser session is signed out. This phone stays signed in. "
                        + "Biometric sign-in is turned off on every device, including this one (you can turn it on again).")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign out all", (d, w) -> revokeAllDevices(revoke))
                .show());
        card.addView(revoke, UiKit.matchWrap(0));
        return card;
    }

    private void paintDevices() {
        final LinearLayout b = devicesBody;
        if (b == null || !b.isAttachedToWindow() && b.getParent() == null) return;
        b.removeAllViews();
        long until = store.getExpiresAt();
        if (store.isTrusted()) {
            b.addView(GenericRenderer.kvRow(this, "This phone", "this_phone", "Trusted · signed in until " + fmtWhen(until)));
        } else {
            b.addView(GenericRenderer.kvRow(this, "This phone", "this_phone",
                    "Not trusted yet · sign out and sign in again to stay signed in for 7 days"));
        }
        Models.SettingsInfo info = settingsInfo;
        if (info == null) {
            b.addView(UiKit.muted(this, "Loading trusted devices…"), UiKit.matchWrap(UiKit.dp(this, 4)));
            return;
        }
        if (info.trustedDevices.isEmpty()) {
            b.addView(UiKit.muted(this, "No trusted devices."), UiKit.matchWrap(UiKit.dp(this, 4)));
            return;
        }
        for (Models.TrustedDevice d : info.trustedDevices) {
            String label = (d.label == null || d.label.isEmpty() ? "Trusted device" : d.label) + (d.current ? " (this phone)" : "");
            String detail = "Last seen " + fmtWhen(SessionPolicy.parseIso(d.lastSeen))
                    + " · until " + fmtWhen(SessionPolicy.parseIso(d.expiresAt));
            b.addView(GenericRenderer.kvRow(this, label, "device", detail), UiKit.matchWrap(UiKit.dp(this, 4)));
        }
    }

    private void revokeAllDevices(final Button btn) {
        btn.setEnabled(false);
        bg.execute(() -> {
            try {
                int n = api.revokeAllDevices();
                // PB-279 v2.5.1: revoke-all also revoked this phone's biometric token.
                final boolean hadBio = BiometricAuth.isEnrolled(MainActivity.this);
                BiometricAuth.clear(MainActivity.this);
                Models.SettingsInfo info = api.getSettings();
                ui.post(() -> {
                    settingsInfo = info;
                    btn.setEnabled(true);
                    if (hadBio && currentTab == Tab.SETTINGS) renderCurrent();
                    else paintDevices();
                    toast(n == 1 ? "Signed out 1 other session" : "Signed out " + n + " other sessions");
                });
            } catch (ApiClient.ApiException e) {
                if (SessionPolicy.shouldClearOn(e.status)) ui.post(this::forceSignOutLocal);
                else ui.post(() -> { btn.setEnabled(true); toast(e.getMessage()); });
            } catch (Exception e) {
                ui.post(() -> { btn.setEnabled(true); toast("Could not sign out other devices"); });
            }
        });
    }

    private View buildNotificationsCard() {
        LinearLayout card = UiKit.card(this, 14);
        card.addView(UiKit.h2(this, "Notifications"));
        card.addView(UiKit.muted(this, "Notify me when a new report or revision arrives. The app icon badge counts lanes with a new report you have not opened."));
        UiKit.addGap(this, card, 8);

        Switch toggle = new Switch(this);
        toggle.setText("New-report notifications");
        toggle.setTextColor(UiKit.TEXT);
        toggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        toggle.setChecked(ReportNotifier.isEnabled(this));
        toggle.setOnCheckedChangeListener((v, on) -> {
            ReportNotifier.setEnabled(this, on);
            if (on) {
                maybeAskNotificationPermission();
                bg.execute(this::runReportCheck);
            }
            renderCurrent();
        });
        card.addView(toggle, UiKit.matchWrap(0));

        boolean perm = ReportNotifier.hasPermission(this);
        boolean can = ReportNotifier.canPost(this);
        String status = can ? "Allowed"
                : !perm ? (ReportNotifier.permissionAsked(this) ? "Denied" : "Not requested yet")
                : "Blocked in system settings";
        card.addView(GenericRenderer.kvRow(this, "Permission", "permission", status), UiKit.matchWrap(UiKit.dp(this, 6)));
        int badge = ReportNotifier.badgeCount(this);
        card.addView(GenericRenderer.kvRow(this, "Unread (icon badge)", "badge", badge == 0 ? "None" : String.valueOf(badge)),
                UiKit.matchWrap(UiKit.dp(this, 4)));
        long last = ReportNotifier.lastCheck(this);
        String lr = ReportNotifier.lastResult(this);
        card.addView(GenericRenderer.kvRow(this, "Last check", "last_check",
                last == 0L ? "Not yet" : fmtWhen(last) + ("ok".equals(lr) ? "" : " (" + lr + ")")),
                UiKit.matchWrap(UiKit.dp(this, 4)));

        UiKit.addGap(this, card, 10);
        LinearLayout row = UiKit.gridRow(this, 8);
        if (!can) {
            Button fix = UiKit.limeButton(this,
                    !perm && Build.VERSION.SDK_INT >= 33 && !ReportNotifier.permissionAsked(this)
                            ? "Allow notifications" : "Open notification settings");
            fix.setOnClickListener(v -> {
                if (!ReportNotifier.hasPermission(this) && Build.VERSION.SDK_INT >= 33
                        && (!ReportNotifier.permissionAsked(this)
                            || shouldShowRequestPermissionRationale(ReportNotifier.PERM))) {
                    ReportNotifier.markPermissionAsked(this);
                    requestPermissions(new String[]{ReportNotifier.PERM}, REQ_NOTIFICATIONS);
                } else {
                    try { startActivity(ReportNotifier.systemSettingsIntent(this)); }
                    catch (ActivityNotFoundException e) { toast("Open Settings > Apps > App Playground > Notifications"); }
                }
            });
            row.addView(fix, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        Button test = UiKit.outlineButton(this, "Send test notification");
        test.setOnClickListener(v -> {
            if (ReportNotifier.postTest(this)) toast("Test notification sent. Check the bar and the app icon badge.");
            else toast("Notifications are blocked. Allow them first.");
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!can) tlp.leftMargin = UiKit.dp(this, 8);
        row.addView(test, tlp);
        card.addView(row);
        if (can) {
            UiKit.addGap(this, card, 6);
            TextView hint = UiKit.muted(this, "No badge on the icon? Turn on Settings > Notifications > App icon badges.");
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            card.addView(hint);
        }
        return card;
    }

    /** Connection card children: h2, gap, Server, Session, Engine -> Passkey goes at index 5. */
    private static final int SETTINGS_PASSKEY_ROW_INDEX = 5;

    // ---- App Updates (GitHub Releases) ---------------------------------------

    private String installedVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "?" : v;
        } catch (Exception e) {
            return "?";
        }
    }

    private View buildUpdatesCard() {
        LinearLayout card = UiKit.card(this, 14);
        card.addView(UiKit.h2(this, "Updates"));
        UiKit.addGap(this, card, 6);
        card.addView(GenericRenderer.kvRow(this, "Installed version", "installed", "v" + installedVersion()));
        updatesBody = new LinearLayout(this);
        updatesBody.setOrientation(LinearLayout.VERTICAL);
        card.addView(updatesBody, UiKit.matchWrap(UiKit.dp(this, 8)));
        paintUpdates();
        return card;
    }

    private void paintUpdates() {
        final LinearLayout b = updatesBody;
        if (b == null) return;
        b.removeAllViews();
        UpdateChecker.Result r = updateResult;

        if (updateProgress != null) {
            TextView t = UiKit.bodyText(this, updateProgress);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            b.addView(t);
            ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            pb.setIndeterminate(true);
            b.addView(pb, UiKit.matchWrap(UiKit.dp(this, 6)));
            return;
        }

        if (r != null) {
            if (r.status == UpdateChecker.Status.UPDATE_AVAILABLE && r.release != null) {
                TextView hd = UiKit.bodyText(this, "New version available: v" + r.release.version);
                hd.setTextColor(UiKit.GREEN);
                hd.setTypeface(Typeface.DEFAULT_BOLD);
                b.addView(hd);
                if (r.release.notes != null && !r.release.notes.isEmpty()) {
                    UiKit.addGap(this, b, 4);
                    b.addView(UiKit.eyebrow(this, "Release notes", UiKit.MUTED));
                    String notes = r.release.notes.length() > 2000 ? r.release.notes.substring(0, 2000) + "…" : r.release.notes;
                    b.addView(UiKit.bodyText(this, notes));
                }
                UiKit.addGap(this, b, 8);
                if (r.release.apkUrl != null) {
                    Button dl = UiKit.limeButton(this, "Download & Install");
                    dl.setOnClickListener(v -> startUpdateDownload(r.release));
                    b.addView(dl, UiKit.matchWrap(0));
                } else {
                    b.addView(UiKit.muted(this, "This release has no APK attached yet."));
                }
            } else {
                TextView msg = UiKit.bodyText(this, r.message);
                if (r.status == UpdateChecker.Status.UP_TO_DATE) {
                    msg.setTextColor(UiKit.GOOD_FG);
                    msg.setTypeface(Typeface.DEFAULT_BOLD);
                } else if (r.status != UpdateChecker.Status.NO_RELEASES) {
                    msg.setTextColor(UiKit.WARN_FG);
                }
                b.addView(msg);
            }
            UiKit.addGap(this, b, 8);
        }

        Button check = UiKit.outlineButton(this, updateChecking ? "Checking…" : "Check for Updates");
        check.setEnabled(!updateChecking);
        check.setOnClickListener(v -> checkForUpdates());
        b.addView(check, UiKit.matchWrap(0));
    }

    private void checkForUpdates() {
        if (updateChecking) return;
        updateChecking = true;
        paintUpdates();
        final String installed = installedVersion();
        bg.execute(() -> {
            UpdateChecker.Result res = UpdateChecker.checkLatest(installed);
            ui.post(() -> {
                updateChecking = false;
                updateResult = res;
                paintUpdates();
            });
        });
    }

    private void startUpdateDownload(final UpdateChecker.Release rel) {
        if (updateProgress != null) return;
        updateProgress = "Downloading v" + rel.version + "…";
        paintUpdates();
        final java.io.File dest = ApkFileProvider.apkFile(this);
        bg.execute(() -> {
            try {
                final long[] lastUi = {0};
                UpdateChecker.downloadApk(rel.apkUrl, dest, (done, total) -> {
                    long now = System.currentTimeMillis();
                    if (now - lastUi[0] < 250) return;
                    lastUi[0] = now;
                    String txt = "Downloading v" + rel.version + "… " + (done / (1024 * 1024)) + " MB"
                            + (total > 0 ? " of " + (total / (1024 * 1024)) + " MB" : "");
                    ui.post(() -> {
                        if (updateProgress != null) {
                            updateProgress = txt;
                            if (updatesBody != null && updatesBody.getChildCount() > 0
                                    && updatesBody.getChildAt(0) instanceof TextView) {
                                ((TextView) updatesBody.getChildAt(0)).setText(txt);
                            }
                        }
                    });
                });
                ui.post(() -> {
                    updateProgress = null;
                    paintUpdates();
                    installDownloadedApk();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    updateProgress = null;
                    paintUpdates();
                    toast("Download failed. Check your connection and try again.");
                });
            }
        });
    }

    private boolean canInstallPackages() {
        try {
            return getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return false;
        }
    }

    private void installDownloadedApk() {
        if (canInstallPackages()) {
            launchInstaller();
            return;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Allow app updates")
                .setMessage("To install the update, Android needs you to allow App Playground to install apps. "
                        + "Turn on \"Allow from this source\", then come back — the installer will open automatically.")
                .setPositiveButton("Open settings", (d, w) -> {
                    installPendingPermission = true;
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException e) {
                        installPendingPermission = false;
                        toast("Couldn't open install settings.");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchInstaller() {
        java.io.File f = ApkFileProvider.apkFile(this);
        if (!f.isFile()) {
            toast("Update file is missing. Download it again.");
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ApkFileProvider.contentUri(), UpdateChecker.APK_MIME);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast("No package installer found.");
        }
    }

    // ---- External Apps (SSO 302 redirect -> Custom Tabs / Browser) ----------

    private void launchExternalApp(final Models.AppTile tile) {
        if (tile.ssoSlug == null) {
            openExternalUrl(tile.url);
            return;
        }
        toast("Opening " + tile.label + "…");
        bg.execute(() -> {
            try {
                String ssoUrl = api.resolveSsoLaunch(tile.ssoSlug);
                ui.post(() -> openExternalUrl(ssoUrl));
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("Could not launch " + tile.label));
            }
        });
    }

    private void openExternalUrl(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        // Hint Chrome / Custom Tabs compatible browsers to open cleanly with App Playground navy bar
        Bundle extras = new Bundle();
        extras.putBinder("android.support.customtabs.extra.SESSION", null);
        i.putExtras(extras);
        i.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", UiKit.NAVY);
        i.putExtra("android.support.customtabs.extra.SHOW_TITLE", true);
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            toast("No browser app found to open link.");
        }
    }

    // ---- PB-281 v2.6.0: Travel Reports ------------------------------------------

    private void renderTravel(LinearLayout page, final List<Models.ReportRow> rows, boolean wide) {
        int pad = UiKit.dp(this, wide ? 16 : 12);
        ScrollView sv = newScreenScroll();
        detailScroll = sv;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(pad, UiKit.dp(this, 10), pad, UiKit.dp(this, 24));
        String today = laneToday.containsKey("travel") ? laneToday.get("travel")
                : (lanesState != null ? lanesState.today : "");
        // PB-289 v2.6.2: United-style header + KPI strip (trips, risk flags, conflicts, briefs)
        // on the overview. Briefs keep their own hero; the briefs archive stays in TravelScreen.
        View wnCard = whatsNewCard("travel", rows);
        if (selectedRow != null && !TravelModel.isBrief(selectedRow)) {
            body.addView(ReportKit.header(this, "travel", new ArrayList<Models.ReportRow>(), selectedRow,
                    ReportKit.state("travel", selectedRow), null, r -> openLaneRow("travel", r)), UiKit.matchWrap(0));
            UiKit.addGap(this, body, 12);
            // PB-373: What's New (incl. unread trip briefs) right under the header.
            if (wnCard != null) {
                body.addView(wnCard, UiKit.matchWrap(0));
                UiKit.addGap(this, body, 12);
            }
            body.addView(ReportKit.kpiGrid(this, ReportDesign.travelKpis(rows), wide), UiKit.matchWrap(0));
            UiKit.addGap(this, body, 12);
        } else if (wnCard != null) {
            body.addView(wnCard, UiKit.matchWrap(0));
            UiKit.addGap(this, body, 12);
        }
        TravelScreen.render(this, body, rows, selectedRow, travelState, today, wide, new TravelScreen.Actions() {
            @Override public void onView(String view) {
                travelState.view = "archive".equals(view) ? "archive" : "overview";
                renderReportDetailScreen("travel");
            }
            @Override public void onMonth(int delta) {
                String t = laneToday.containsKey("travel") ? laneToday.get("travel") : null;
                if (delta == 0) {
                    String d = t != null && t.length() >= 10 ? t : java.time.LocalDate.now().toString();
                    travelState.month = d.substring(0, 7);
                    travelState.day = d.substring(0, 10);
                } else travelState.month = TravelModel.shiftMonth(travelState.month, delta);
                rerenderDetailKeepScroll();
            }
            @Override public void onDay(String day) {
                travelState.day = day;
                if (day != null) travelState.month = day.substring(0, 7);
                rerenderDetailKeepScroll();
            }
            @Override public void onOpen(Models.ReportRow brief) {
                selectedRow = brief;
                renderReportDetailScreen("travel");
                markCurrentReadIfNeeded("travel", brief);
            }
            @Override public void onBack() {
                selectedRow = TravelModel.latestOverview(rows);
                renderReportDetailScreen("travel");
            }
            @Override public void onAttachment(TravelModel.Attachment a) { downloadTravelAttachment(a); }
        });
        // PB-291: an opened trip brief takes comments on that brief (date + trip id); the
        // overview and the briefs archive list attach them to the overview report.
        Models.ReportRow cmtRow = selectedRow != null && TravelModel.isBrief(selectedRow) ? selectedRow
                : TravelModel.latestOverview(rows);
        addCommentCard(body, "travel", cmtRow != null ? cmtRow : selectedRow);
        sv.addView(body);
        page.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        mountScreen(page);
        if (pendingDetailScrollY >= 0) {
            final int y = pendingDetailScrollY;
            pendingDetailScrollY = -1;
            sv.post(() -> sv.scrollTo(0, y));
        }
    }

    /** Downloads a Travel attachment with the session cookie to Downloads, then opens it. */
    private void downloadTravelAttachment(final TravelModel.Attachment a) {
        toast("Downloading " + a.filename + "…");
        bg.execute(() -> {
            try {
                ApiClient.PdfResult res = api.downloadTravelAttachment(this, a.url, a.filename, a.mime);
                ui.post(() -> {
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(res.uri, a.mime);
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        startActivity(view);
                        toast("Saved " + res.displayName + " to Downloads");
                    } catch (ActivityNotFoundException ex) {
                        toast("Saved " + res.displayName + " to Downloads. No app is installed to open "
                                + ("application/pdf".equals(a.mime) ? "PDF files" : a.mime) + ".");
                    } catch (RuntimeException ex) {
                        toast("Saved " + res.displayName + " to Downloads. Open it from the Files app.");
                    }
                });
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("Could not download " + a.filename + "."));
            }
        });
    }

    /** PB-393: ticks / unticks "OK to contact vendor"; the box shows the saved state on success. */
    private void decidePriceDrop(final Models.ReportRow row, final String rowId, final boolean ok) {
        if (pdBusyRow != null) return;
        pdBusyRow = rowId;
        rerenderDetailKeepScroll();
        bg.execute(() -> {
            String err = null;
            int status = 0;
            try {
                api.decidePriceDrop(Models.dateOf(row), rowId, ok);
            } catch (ApiClient.ApiException e) {
                status = e.status;
                err = e.getMessage();
            } catch (Exception e) {
                err = "Could not save. Check your connection and try again.";
            }
            final String fErr = err;
            final int fStatus = status;
            ui.post(() -> {
                pdBusyRow = null;
                if (fStatus == 401) { forceSignOutLocal(); return; }
                if (fErr == null) {
                    for (String k : new String[]{"active_rows", "archived_rows"}) {
                        org.json.JSONArray a = row.data == null ? null : row.data.optJSONArray(k);
                        for (int i = 0; a != null && i < a.length(); i++) {
                            org.json.JSONObject r = a.optJSONObject(i);
                            if (r != null && rowId.equals(r.optString("row_id"))) {
                                try { r.put("ok_to_contact_vendor", ok); } catch (Exception ignored) {}
                            }
                        }
                    }
                    toast(ok ? "OK to contact vendor saved" : "Vendor contact approval removed");
                } else {
                    toast(fErr);
                }
                rerenderDetailKeepScroll();
            });
        });
    }

    /** PB-393: Price Drop Report export (PDF / Excel / JSON / Markdown) to Downloads, then opens it. */
    private void exportPriceDrop(final Models.ReportRow row, final String format) {
        toast("Preparing export\u2026");
        bg.execute(() -> {
            try {
                ApiClient.PdfResult res = api.downloadPriceDropExport(this, row.key, format);
                ui.post(() -> {
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(res.uri, getContentResolver().getType(res.uri));
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try {
                        startActivity(view);
                        toast("Saved " + res.displayName + " to Downloads");
                    } catch (RuntimeException ex) {
                        toast("Saved " + res.displayName + " to Downloads. Open it from the Files app.");
                    }
                });
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("Export failed. Check your connection and try again."));
            }
        });
    }

    private void downloadFridayPdf() {
        toast("Downloading Friday PDF…");
        bg.execute(() -> {
            try {
                ApiClient.PdfResult res = api.downloadFridayPdf(this);
                ui.post(() -> {
                    toast("Saved " + res.displayName);
                    Intent view = new Intent(Intent.ACTION_VIEW);
                    view.setDataAndType(res.uri, "application/pdf");
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(view); } catch (ActivityNotFoundException ignored) {}
                });
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("PDF download failed."));
            }
        });
    }

    /**
     * PB-336 v2.6.10: Export PDF on the Health report. Downloads the server-rendered
     * Health Report PDF with the session cookie, saves it to Downloads (MediaStore)
     * and opens the share sheet (ACTION_SEND, content Uri, application/pdf). If
     * nothing can share it, opens it in a PDF viewer; else a toast says where it is.
     */
    private boolean healthExportBusy = false;

    private void exportHealthPdf(final Models.ReportRow row) {
        if (row == null || healthExportBusy) return;
        healthExportBusy = true;
        toast("Preparing Health PDF\u2026");
        bg.execute(() -> {
            try {
                ApiClient.PdfResult res = api.downloadHealthPdf(this, row.key);
                ui.post(() -> {
                    healthExportBusy = false;
                    shareHealthPdf(res);
                });
            } catch (ApiClient.ApiException e) {
                ui.post(() -> {
                    healthExportBusy = false;
                    if (e.status == 401) forceSignOutLocal();
                    else toast(e.getMessage());
                });
            } catch (Exception e) {
                ui.post(() -> {
                    healthExportBusy = false;
                    toast("Health PDF export failed. Check your connection and try again.");
                });
            }
        });
    }

    private void shareHealthPdf(ApiClient.PdfResult res) {
        String where = "Downloads/" + res.displayName;
        // Share the private cache copy through ShareFileProvider (real file name and
        // size for the share sheet and the receiving app); fall back to the
        // Downloads (MediaStore) Uri.
        Uri shareUri = res.shareName != null && ShareFileProvider.file(this, res.shareName).isFile()
                ? ShareFileProvider.contentUri(res.shareName)
                : ("content".equals(res.uri.getScheme()) ? res.uri : null);
        if (shareUri != null) {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("application/pdf");
            send.putExtra(Intent.EXTRA_STREAM, shareUri);
            send.putExtra(Intent.EXTRA_SUBJECT, (res.shareName != null ? res.shareName : res.displayName).replace(".pdf", "").replace('-', ' '));
            send.setClipData(android.content.ClipData.newRawUri(res.shareName != null ? res.shareName : res.displayName, shareUri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            Intent chooser = Intent.createChooser(send, "Share Health Report");
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(chooser);
                toast("Saved to " + where);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // fall through to open / toast
            }
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(shareUri, "application/pdf");
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivity(view);
                toast("Saved to " + where);
                return;
            } catch (ActivityNotFoundException | SecurityException ignored) {
                // fall through to toast
            }
        }
        Toast.makeText(this, "Health PDF saved to " + where, Toast.LENGTH_LONG).show();
    }

    // ---- Refresh & Deep Links -----------------------------------------------

    private void refreshLanesNow() {
        bg.execute(() -> {
            try {
                Models.LanesState s = api.getLanes();
                ui.post(() -> {
                    lanesState = s;
                    WidgetHelper.refreshAll(this);
                    refreshNavBadges();
                    renderCurrent();
                    toast("Synced");
                });
            } catch (ApiClient.ApiException e) {
                if (e.status == 401) ui.post(this::forceSignOutLocal);
                else ui.post(() -> toast(e.getMessage()));
            } catch (Exception e) {
                ui.post(() -> toast("Sync failed"));
            }
        });
    }

    private void captureDeepLink(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        pendingDeepLink = intent.getData().toString();
    }

    private void handlePendingDeepLink() {
        String link = pendingDeepLink;
        pendingDeepLink = null;
        if (link == null) return;
        Uri u = Uri.parse(link);
        String scheme = u.getScheme();
        if ("appplayground".equals(scheme) && "open".equals(u.getHost())) {
            List<String> segs = u.getPathSegments();
            if (segs.isEmpty() || "home".equals(segs.get(0))) {
                currentTab = Tab.HOME;
                activeLane = null;
                buildNavItems(isWide());
                renderCurrent();
                return;
            }
            if ("reports".equals(segs.get(0))) {
                if (segs.size() >= 2) openLane(segs.get(1));
                else {
                    currentTab = Tab.REPORTS;
                    activeLane = null;
                    buildNavItems(isWide());
                    renderCurrent();
                }
                return;
            }
            if ("sso".equals(segs.get(0)) && segs.size() >= 2) {
                String slug = segs.get(1);
                launchExternalApp("delivery".equals(slug) ? Models.PARCEL_DIRECTOR : new Models.AppTile(slug, Models.ORIGIN, slug));
                renderCurrent();
                return;
            }
            if ("ext".equals(segs.get(0)) && segs.size() >= 2 && "delivery".equals(segs.get(1))) {
                launchExternalApp(Models.PARCEL_DIRECTOR);
                renderCurrent();
                return;
            }
        } else if ("https".equals(scheme) && "appplayground.space".equals(u.getHost())) {
            List<String> segs = u.getPathSegments();
            if (segs.size() >= 2 && "reports".equals(segs.get(0))) {
                openLane(segs.get(1));
            } else if (segs.size() == 1 && "reports".equals(segs.get(0))) {
                currentTab = Tab.REPORTS;
                activeLane = null;
                buildNavItems(isWide());
                renderCurrent();
            } else if (segs.size() == 1 && "settings".equals(segs.get(0))) {
                currentTab = Tab.SETTINGS;
                buildNavItems(isWide());
                renderCurrent();
            }
        }
    }

    private List<String> orderedLanes() {
        // Every lane /api/lanes returns (no cap); known lanes first in display order.
        return Models.orderLanes(lanesState != null ? lanesState.lanes : null);
    }

    private static List<Models.AppTile> defaultApps() {
        List<Models.AppTile> list = new ArrayList<>();
        list.add(new Models.AppTile("RegisterCalc", "https://rcalc.appplayground.space", "rcalc"));
        list.add(new Models.AppTile("Options Tracker", "https://options.appplayground.space", "options"));
        list.add(Models.PARCEL_DIRECTOR);
        return list;
    }

    private void toast(String msg) {
        if (msg == null || msg.isEmpty()) return;
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
