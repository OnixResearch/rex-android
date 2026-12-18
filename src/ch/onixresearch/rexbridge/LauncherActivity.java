package ch.onixresearch.rexbridge;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Calm, Minimalist, Wallpaper-Aware Android HOME Launcher where every Rex session
 * IS a first-class Android app icon on your Home screen and opens as its own standalone
 * Android Recents window ({@link SessionWindowActivity}).
 *
 * - Page 0 (Serene Home): Material 3 At-a-Glance date + Apple Handoff Continuity Assist Chip,
 *   optional expandable 2x2 live libghostty-vt mini-terminal cards, spacious Liquid Glass
 *   superellipse grid of folders, Rex sessions (with warm-live glow rings), and pinned favorite
 *   Android apps, subtle 2-page dot indicator, floating glass dock, and Pixel search pill.
 * - 1:1 Finger-Tracked Interactive Gestures with 120Hz Spring Physics:
 *   - Swipe LEFT -> Page 1 (Fleet Space: hosts, Kiln decisions, live Port Mesh).
 *   - Swipe UP -> All Apps Drawer & Fleet tools.
 *   - Swipe DOWN -> Instant Spotlight search with keyboard ready.
 * - API 34+ Predictive Back smoothly scales/translates the App Drawer or Fleet Space with finger progress.
 */
public final class LauncherActivity extends Activity {
    private static final int UNFOLDED_DP_THRESHOLD = 580;
    private static final long DATE_TICK_MS = 30000L;
    private static final long CONTINUITY_HANDOFF_MAX_AGE_MS = 10L * 60L * 1000L;

    // 1:1 Interactive Gesture Modes
    private static final int DRAG_NONE = 0;
    private static final int DRAG_OPEN_FLEET = 1;
    private static final int DRAG_CLOSE_FLEET = 2;
    private static final int DRAG_OPEN_DRAWER = 3;
    private static final int DRAG_CLOSE_DRAWER = 4;
    private static final int DRAG_OPEN_SPOTLIGHT = 5;

    private static final float SPRING_STIFFNESS = 340f;
    private static final float SPRING_DAMPING = 0.84f;
    private static final float SPRING_POP_STIFFNESS = 380f;
    private static final float SPRING_POP_DAMPING = 0.74f;

    // Direct Home Grid Drag-and-Drop Constants
    private static final int DRAG_START_SLOP_DP = 14;
    private static final long FOLDER_HOVER_DWELL_MS = 220L;
    private static final int TOP_DROP_NONE = 0;
    private static final int TOP_DROP_EXPAND = 1;
    private static final int TOP_DROP_REMOVE = 2;

    // Active Hardware Theme Pack Palette (defaults to exact OP-XY OLED matte monochrome)
    private ThemePackRegistry.Pack activeThemePack = ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
    private int OPXY_BLACK = 0xFF000000;
    private int OPXY_DECK = 0xFF0F0F0F;
    private int OPXY_CARD = 0xFF111111;
    private int OPXY_SURFACE = 0xFF141414;
    private int OPXY_KEYCAP = 0xFF181818;
    private int OPXY_ACTIVE_PILL = 0xFF1E1E1E;
    private int OPXY_HAIRLINE = 0xFF242424;
    private int OPXY_HANDLE = 0xFF333333;
    private int OPXY_RIM = 0xFF383838;
    private int OPXY_ORANGE = 0xFFFF4500;
    private int OPXY_GREEN = 0xFF2EBD6E;
    private int OPXY_OCHRE = 0xFFE5A93C;
    private int OPXY_RED = 0xFFE53935;
    private int OPXY_STEEL = 0xFF7890A8;
    private int OPXY_INK = 0xFFF2F1ED;
    private int OPXY_SECONDARY = 0xFF8A8A88;
    private int OPXY_MUTED = 0xFF555553;
    private int OPXY_INVERSE = 0xFF000000;
    private int OPXY_RIPPLE = 0x22FFFFFF;
    private int OPXY_ATTENTION_CARD = 0xFF14100E;
    private int OPXY_ATTENTION_RIM = 0x66FF4500;

    // Pro App Drawer Categories
    private static final String CAT_ALL = "All";
    private static final String CAT_COMMS = "Comms";
    private static final String CAT_MEDIA = "Media";
    private static final String CAT_PRODUCTIVITY = "Productivity";
    private static final String CAT_TOOLS = "Tools";
    private static final String CAT_GAMES = "Games";
    private static final String[] DRAWER_CATEGORIES = new String[] {
            CAT_ALL, CAT_COMMS, CAT_MEDIA, CAT_PRODUCTIVITY, CAT_TOOLS, CAT_GAMES
    };
    private static final int REQ_OPTIONAL_PERMS = 4201;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean sseRunning = new AtomicBoolean(false);
    private Thread sseThread;

    // Inter 4.1 variable typography (with sans-serif* fallback when font asset absent)
    private Typeface interLight;
    private Typeface interRegular;
    private Typeface interMedium;
    private Typeface interSemiBold;

    // Page 0: Home Canvas
    private FrameLayout rootLayout;
    private OpWallpaperView opWallpaperView;
    private LinearLayout homeCanvas;
    private View glanceContainer;
    private TextView dateView;
    private ImageButton airplayBtn;
    private ImageButton customizeBtn;
    private LinearLayout whisperRow;
    private View liveDotView;
    private TextView whisperView;
    private LinearLayout mediaControls;
    private TextView mediaPrevBtn;
    private TextView mediaPlayPauseBtn;
    private TextView mediaNextBtn;
    private TextView glanceSecondaryChip;
    private LinearLayout kilnBanner;
    private TextView toastView;
    private LinearLayout homeBody;
    private LinearLayout primaryColumn;
    private View foldDividerView;
    private LinearLayout liveCardsRow;
    private HorizontalScrollView hostFilterScroll;
    private LinearLayout hostFilterRow;
    private String selectedHostFilter = "";
    private GridView sessionsGrid;
    private ScrollView foldedWidgetsHost;
    private LinearLayout foldedWidgetsContainer;
    private LinearLayout widgetsColumn;
    private ScrollView widgetsScroll;
    private LinearLayout widgetsContainer;
    private TextView addWidgetBtn;
    private TextView manageWidgetsBtn;
    private LinearLayout dockLayout;
    private LinearLayout pixelSearchPill;
    private TextView searchHintView;

    // Real Android AppWidgetHost Manager
    private LauncherWidgetHost widgetHost;

    // Direct Home Grid Drag-and-Drop Overlays
    private LinearLayout dragDropBar;
    private TextView dropExpandTarget;
    private TextView dropRemoveTarget;
    private FrameLayout dragGhost;

    // Page 1: Fleet / Kiln / Port Mesh Space
    private LinearLayout fleetPage;
    private TextView fleetPageSubtitle;
    private ScrollView fleetPageScroll;
    private LinearLayout fleetHostsRow;
    private LinearLayout fleetKilnContainer;
    private LinearLayout fleetPortsContainer;
    private LinearLayout fleetActionsRow;

    // Slide-Up Drawer / Spotlight
    private LinearLayout drawerOverlay;
    private EditText drawerSearch;
    private ImageButton drawerSearchClear;
    private LinearLayout drawerToolsRow;
    private LinearLayout drawerBrowseChrome;
    private LinearLayout drawerPredictedRow;
    private LinearLayout drawerCategoryRow;
    private ScrollView drawerSearchResultsScroll;
    private LinearLayout drawerSearchResults;
    private FrameLayout drawerAppsFrame;
    private GridView drawerAppsGrid;
    private AlphaScrubberView drawerAlphaScrubber;
    private TextView drawerScrubBubble;

    // State
    private FleetModels.FleetSnapshot currentSnapshot;
    private FleetModels.SessionInfo handoffSession;
    private String activeContinuityHandoffKey;
    private AtAGlanceEngine.GlanceSnapshot currentGlance;
    private final List<FleetModels.SessionInfo> homeSessions = new ArrayList<>();
    private final Map<String, FleetModels.SessionInfo> sessionsByKey = new LinkedHashMap<>();
    private final Map<String, String> sessionCommandHints = new HashMap<>();
    private final Map<String, String> sessionRawCommands = new HashMap<>();
    private final Map<String, String> homeSessionDisplayLabels = new HashMap<>();
    private final List<AppCatalog.AppEntry> pinnedHomeApps = new ArrayList<>();
    private final Map<String, AppCatalog.AppEntry> appsByPackage = new HashMap<>();
    private final Map<String, String> appCategoryCache = new HashMap<>();
    private final List<HomeGridItem> homeItems = new ArrayList<>();
    private List<AppCatalog.AppEntry> allApps = new ArrayList<>();
    private final List<AppCatalog.AppEntry> filteredDrawerApps = new ArrayList<>();
    private List<AppCatalog.AppEntry> currentDockApps = new ArrayList<>();
    private String selectedDrawerCategory = CAT_ALL;
    private int searchGeneration = 0;

    private final List<LiveCardBinding> activeLiveCards = new ArrayList<>();
    private String lastLiveCardKeys = "";

    private SessionGridAdapter sessionGridAdapter;
    private AppGridAdapter appGridAdapter;
    private boolean sseConnected = false;
    private boolean isUnfolded = false;
    private boolean activityResumed = false;
    private boolean continuityReceiverRegistered = false;
    private String lastFingerprint = "";

    private final BroadcastReceiver continuityReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (isFinishing() || isDestroyed()) return;
            String action = intent != null ? intent.getAction() : null;
            if (FleetClient.ACTION_THEME_CHANGED.equals(action)) {
                ThemePackRegistry.Pack synced = ThemePackRegistry.resolve(
                        BridgePrefs.getThemePack(LauncherActivity.this));
                applyThemePack(synced);
                return;
            }
            onContinuityStateUpdated();
        }
    };

    // Open overlay dialogs tracked for clean lifecycle teardown
    private Dialog activePopoverDialog;

    // 1:1 Gesture Tracking State (multi-touch active pointer guarded)
    private int touchSlop;
    private int dragMode = DRAG_NONE;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float dragDownX;
    private float dragDownY;
    private float lastTouchRawX;
    private float lastTouchRawY;
    private boolean dragDownInBottomBar;
    private boolean dragDownInHomeHostFilter;
    private boolean dragDownInFleetHScroll;
    private boolean dragDownInWidgetsScroll;
    private boolean dragDownInDrawerScrubber;
    private boolean dragDownInDrawerHScroll;
    private VelocityTracker velocityTracker;
    private int transitionGen = 0;

    // Direct Home Grid Drag-and-Drop State
    private HomeGridItem dragPendingItem;
    private View dragPendingAnchorView;
    private float dragPendingDownX;
    private float dragPendingDownY;
    private HomeGridItem draggingHomeItem;
    private String draggingHomeItemKey;
    private int dragGhostMeasuredW;
    private int dragGhostMeasuredH;
    private float dragGhostOffsetX;
    private float dragGhostOffsetY;
    private int hoveredTopTarget = TOP_DROP_NONE;
    private String hoverFolderTargetKey;
    private HomeGridItem hoverFolderTargetItem;
    private boolean hoverRingActive = false;
    private final int[] tmpScreenLoc = new int[2];

    private final Runnable badgeChangeListener = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            refreshAtAGlance();
            updateAirPlayButtonTint();
            renderHomeHostFilters();
            if (sessionGridAdapter != null) {
                sessionGridAdapter.notifyDataSetChanged();
            }
            if (!currentDockApps.isEmpty()) {
                renderDock(currentDockApps);
            }
            if (drawerOverlay != null && drawerOverlay.getVisibility() == View.VISIBLE) {
                renderPredictedRow();
                if (appGridAdapter != null) {
                    appGridAdapter.notifyDataSetChanged();
                }
            }
        }
    };

    private final Runnable hoverFolderRunnable = new Runnable() {
        @Override
        public void run() {
            if (draggingHomeItem == null || hoverFolderTargetKey == null || hoverFolderTargetItem == null) {
                return;
            }
            if (!hoverRingActive) {
                hoverRingActive = true;
                Haptics.tick(LauncherActivity.this);
                updateGridHoverVisuals();
            }
        }
    };

    private final Runnable dateTicker = new Runnable() {
        @Override
        public void run() {
            updateDateHeader();
            refreshAtAGlance();
            mainHandler.postDelayed(this, DATE_TICK_MS);
        }
    };

    private final Runnable clearToastRunnable = new Runnable() {
        @Override
        public void run() {
            toastView.animate().alpha(0f).setDuration(180L).withEndAction(new Runnable() {
                @Override
                public void run() {
                    toastView.setVisibility(View.GONE);
                    toastView.setAlpha(1f);
                }
            }).start();
        }
    };

    private static final class HomeGridItem {
        static final int TYPE_FOLDER = 0;
        static final int TYPE_SESSION = 1;
        static final int TYPE_APP = 2;
        static final int TYPE_NEW = 3;
        static final int TYPE_WEB_APP = 4;
        static final int TYPE_APP_PAIR = 5;

        final int type;
        final String folderName;
        final List<String> folderKeys;
        final FleetModels.SessionInfo session;
        final String sessionDisplayLabel;
        final AppCatalog.AppEntry app;
        final BridgePrefs.WebAppItem webApp;
        final BridgePrefs.AppPairItem appPair;

        private HomeGridItem(int type, String folderName, List<String> folderKeys,
                             FleetModels.SessionInfo session, String sessionDisplayLabel,
                             AppCatalog.AppEntry app,
                             BridgePrefs.WebAppItem webApp, BridgePrefs.AppPairItem appPair) {
            this.type = type;
            this.folderName = folderName;
            this.folderKeys = folderKeys;
            this.session = session;
            this.sessionDisplayLabel = sessionDisplayLabel;
            this.app = app;
            this.webApp = webApp;
            this.appPair = appPair;
        }

        static HomeGridItem folder(String name, List<String> keys) {
            return new HomeGridItem(TYPE_FOLDER, name, keys, null, null, null, null, null);
        }

        static HomeGridItem session(FleetModels.SessionInfo s) {
            return new HomeGridItem(TYPE_SESSION, null, null, s, null, null, null, null);
        }

        static HomeGridItem session(FleetModels.SessionInfo s, String displayLabel) {
            return new HomeGridItem(TYPE_SESSION, null, null, s, displayLabel, null, null, null);
        }

        static HomeGridItem app(AppCatalog.AppEntry a) {
            return new HomeGridItem(TYPE_APP, null, null, null, null, a, null, null);
        }

        static HomeGridItem webApp(BridgePrefs.WebAppItem w) {
            return new HomeGridItem(TYPE_WEB_APP, null, null, null, null, null, w, null);
        }

        static HomeGridItem appPair(BridgePrefs.AppPairItem p) {
            return new HomeGridItem(TYPE_APP_PAIR, null, null, null, null, null, null, p);
        }

        static HomeGridItem newButton() {
            return new HomeGridItem(TYPE_NEW, null, null, null, null, null, null, null);
        }

        String stableKey() {
            if (type == TYPE_SESSION && session != null) return session.uniqueKey();
            if (type == TYPE_APP && app != null) return app.packageName;
            if (type == TYPE_WEB_APP && webApp != null) return "webapp:" + webApp.id;
            if (type == TYPE_APP_PAIR && appPair != null) return "pair:" + appPair.id;
            if (type == TYPE_FOLDER && folderName != null) return "folder:" + folderName;
            return "__new__";
        }

        String itemPayloadKey() {
            if (type == TYPE_SESSION && session != null) return session.uniqueKey();
            if (type == TYPE_APP && app != null) return app.packageName;
            if (type == TYPE_WEB_APP && webApp != null) return "webapp:" + webApp.id;
            if (type == TYPE_APP_PAIR && appPair != null) return "pair:" + appPair.id;
            return null;
        }

        String displayLabel() {
            if (type == TYPE_SESSION && session != null) {
                return (sessionDisplayLabel != null && !sessionDisplayLabel.isEmpty())
                        ? sessionDisplayLabel
                        : session.cleanTitle();
            }
            if (type == TYPE_APP && app != null) return app.label;
            if (type == TYPE_WEB_APP && webApp != null) return webApp.title;
            if (type == TYPE_APP_PAIR && appPair != null) return appPair.title;
            if (type == TYPE_FOLDER && folderName != null) return folderName;
            return "New";
        }
    }

    private static final class LiveCardBinding {
        final String sessionKey;
        FleetModels.SessionInfo session;
        final RexSessionPool.PooledSession pooledSession;
        final RexSessionPool.SessionUiListener uiListener;
        final GhosttyTerminalView terminalView;
        final View cardRoot;
        final View statusDot;
        final TextView titleView;
        final TextView statusTagView;
        final TextView tailView;
        final View approveBtn;
        boolean attached;

        LiveCardBinding(String sessionKey,
                        FleetModels.SessionInfo session,
                        RexSessionPool.PooledSession pooledSession,
                        RexSessionPool.SessionUiListener uiListener,
                        GhosttyTerminalView terminalView,
                        View cardRoot,
                        View statusDot,
                        TextView titleView,
                        TextView statusTagView,
                        TextView tailView,
                        View approveBtn) {
            this.sessionKey = sessionKey;
            this.session = session;
            this.pooledSession = pooledSession;
            this.uiListener = uiListener;
            this.terminalView = terminalView;
            this.cardRoot = cardRoot;
            this.statusDot = statusDot;
            this.titleView = titleView;
            this.statusTagView = statusTagView;
            this.tailView = tailView;
            this.approveBtn = approveBtn;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_launcher);

        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();

        widgetHost = new LauncherWidgetHost(this, new LauncherWidgetHost.Listener() {
            @Override
            public void onWidgetsChanged() {
                refreshWidgetsUI();
            }
        });

        bindViews();
        activeThemePack = ThemePackRegistry.resolve(BridgePrefs.getThemePack(this));
        updatePaletteFromPack(activeThemePack);
        applyTeChrome();
        applyEdgeToEdgeInsets();
        wireControls();
        startPulseAnimation(liveDotView);

        sessionGridAdapter = new SessionGridAdapter();
        sessionsGrid.setAdapter(sessionGridAdapter);

        appGridAdapter = new AppGridAdapter();
        drawerAppsGrid.setAdapter(appGridAdapter);

        FleetMonitorService.start(this);

        // Instant frame-0 cached render + background bitmap pre-warming
        FleetModels.FleetSnapshot cached = FleetClient.getCachedSnapshot(this);
        if (cached != null) {
            currentSnapshot = cached;
            prewarmSessionIconsAsync(cached);
            renderSnapshot(cached, true);
        } else {
            prewarmSessionIconsAsync(null);
            rebuildHomeItems();
            updateWhisper(null);
            renderFleetPage(null);
        }

        applyFoldColumns(getResources().getConfiguration());
        refreshWidgetsUI();
        buildDrawerCategoryChips();
        loadAppsAsync();
        registerBackCallbacks();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (widgetHost != null) {
            widgetHost.startListening();
        }
        BadgeNotificationListener.addListener(badgeChangeListener);
        registerContinuityReceiver();
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityResumed = true;
        ThemePackRegistry.Pack savedPack = ThemePackRegistry.resolve(BridgePrefs.getThemePack(this));
        if (activeThemePack == null || !activeThemePack.id.equals(savedPack.id)) {
            applyThemePack(savedPack);
        } else {
            applySystemBarsAppearance(activeThemePack);
            if (opWallpaperView != null) {
                opWallpaperView.setThemePack(activeThemePack);
                opWallpaperView.setStyle(BridgePrefs.getWallpaperStyle(this));
            }
        }
        updateDateHeader();
        mainHandler.removeCallbacks(dateTicker);
        mainHandler.postDelayed(dateTicker, DATE_TICK_MS);
        applyFoldColumns(getResources().getConfiguration());
        refreshWidgetsUI();
        refreshAtAGlance();
        updateAirPlayButtonTint();
        // Immediately reflect any newly warm live sessions from RexSessionPool & re-attach preview cards
        rebuildHomeItems();
        renderLiveCards(true);
        startLiveSync();
        loadAppsAsync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        activityResumed = false;
        mainHandler.removeCallbacks(dateTicker);
        stopLiveSync();
        detachAllLiveCards();
        stopAllBlockedLedBreathing();
        cancelHomeItemDrag();
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        recycleVelocityTracker();
    }

    @Override
    protected void onStop() {
        unregisterContinuityReceiver();
        BadgeNotificationListener.removeListener(badgeChangeListener);
        if (widgetHost != null) {
            widgetHost.stopListening();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        activityResumed = false;
        unregisterContinuityReceiver();
        BadgeNotificationListener.removeListener(badgeChangeListener);
        if (widgetHost != null) {
            widgetHost.stopListening();
        }
        detachAllLiveCards();
        stopAllBlockedLedBreathing();
        cancelHomeItemDrag();
        dismissActivePopover();
        recycleVelocityTracker();
        super.onDestroy();
    }

    private void registerContinuityReceiver() {
        if (continuityReceiverRegistered) return;
        IntentFilter filter = new IntentFilter(FleetMonitorService.ACTION_CONTINUITY_UPDATED);
        filter.addAction(FleetClient.ACTION_THEME_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(continuityReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerContinuityReceiverLegacy(filter);
            }
            continuityReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerContinuityReceiverLegacy(IntentFilter filter) {
        registerReceiver(continuityReceiver, filter);
    }

    private void unregisterContinuityReceiver() {
        if (!continuityReceiverRegistered) return;
        continuityReceiverRegistered = false;
        try {
            unregisterReceiver(continuityReceiver);
        } catch (Exception ignored) {}
    }

    private void onContinuityStateUpdated() {
        if (isFinishing() || isDestroyed()) return;
        updateWhisper(currentSnapshot);
        renderAtAGlance(currentGlance);
        updateAirPlayButtonTint();
        if (drawerOverlay != null && drawerOverlay.getVisibility() == View.VISIBLE && drawerSearch != null) {
            String q = drawerSearch.getText() != null ? drawerSearch.getText().toString().trim() : "";
            if (!q.isEmpty()) {
                renderSearchResults(q);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (widgetHost != null && widgetHost.handleActivityResult(requestCode, resultCode, data)) {
            refreshWidgetsUI();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_OPTIONAL_PERMS) {
            refreshAtAGlance();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            cancelHomeItemDrag();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        cancelHomeItemDrag();
        dismissActivePopover();
        if (drawerOverlay.getVisibility() == View.VISIBLE) {
            closeDrawer();
        }
        if (fleetPage.getVisibility() == View.VISIBLE) {
            closeFleetPage();
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        ThemedIconFactory.clearCache();
        applyFoldColumns(newConfig);
        refreshWidgetsUI();
        rebuildHomeItems();
        if (!currentDockApps.isEmpty()) {
            renderDock(currentDockApps);
        }
        rebuildDrawerBrowseUi();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        handleBackAction();
    }

    private void registerBackCallbacks() {
        if (Build.VERSION.SDK_INT >= 34) {
            registerPredictiveBackApi34();
        } else if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    new OnBackInvokedCallback() {
                        @Override
                        public void onBackInvoked() {
                            handleBackAction();
                        }
                    });
        }
    }

    private void registerPredictiveBackApi34() {
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                new OnBackAnimationCallback() {
                    private boolean trackingDrawer = false;
                    private boolean trackingFleet = false;

                    @Override
                    public void onBackStarted(BackEvent backEvent) {
                        trackingDrawer = drawerOverlay.getVisibility() == View.VISIBLE;
                        trackingFleet = !trackingDrawer && fleetPage.getVisibility() == View.VISIBLE;
                        if (trackingDrawer) {
                            SpringAnimator.cancel(drawerOverlay);
                            SpringAnimator.cancel(homeCanvas);
                            drawerOverlay.animate().cancel();
                            homeCanvas.animate().cancel();
                        } else if (trackingFleet) {
                            SpringAnimator.cancel(fleetPage);
                            SpringAnimator.cancel(homeCanvas);
                            fleetPage.animate().cancel();
                            homeCanvas.animate().cancel();
                        }
                    }

                    @Override
                    public void onBackProgressed(BackEvent backEvent) {
                        float p = backEvent != null ? backEvent.getProgress() : 0f;
                        if (trackingDrawer && drawerOverlay.getVisibility() == View.VISIBLE) {
                            float scale = 1.0f - (0.08f * p);
                            drawerOverlay.setScaleX(scale);
                            drawerOverlay.setScaleY(scale);
                            drawerOverlay.setTranslationY(dp(72) * p);
                            drawerOverlay.setAlpha(1.0f - (0.28f * p));
                        } else if (trackingFleet && fleetPage.getVisibility() == View.VISIBLE) {
                            float scale = 1.0f - (0.05f * p);
                            fleetPage.setScaleX(scale);
                            fleetPage.setScaleY(scale);
                            fleetPage.setTranslationX(dp(140) * p);
                            fleetPage.setAlpha(1.0f - (0.30f * p));
                            homeCanvas.setAlpha(0.35f + (0.65f * p));
                            homeCanvas.setTranslationX(-dp(48) * (1.0f - p));
                        }
                    }

                    @Override
                    public void onBackInvoked() {
                        trackingDrawer = false;
                        trackingFleet = false;
                        handleBackAction();
                    }

                    @Override
                    public void onBackCancelled() {
                        if (trackingDrawer && drawerOverlay.getVisibility() == View.VISIBLE) {
                            SpringAnimator.animateScale(drawerOverlay, 1f, SPRING_STIFFNESS, SPRING_DAMPING);
                            SpringAnimator.animateTranslationY(drawerOverlay, 0f, 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                            drawerOverlay.animate().alpha(1f).setDuration(140L).start();
                            SpringAnimator.animateScale(homeCanvas, 1f, SPRING_STIFFNESS, SPRING_DAMPING);
                            SpringAnimator.animateTranslationX(homeCanvas, 0f, 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                            homeCanvas.animate().alpha(1f).setDuration(140L).start();
                        } else if (trackingFleet && fleetPage.getVisibility() == View.VISIBLE) {
                            SpringAnimator.animateScale(fleetPage, 1f, SPRING_STIFFNESS, SPRING_DAMPING);
                            SpringAnimator.animateTranslationX(fleetPage, 0f, 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                            fleetPage.animate().alpha(1f).setDuration(140L).start();
                            SpringAnimator.animateTranslationX(homeCanvas, -dp(48), 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                            homeCanvas.animate().alpha(0.35f).setDuration(140L).start();
                        }
                        trackingDrawer = false;
                        trackingFleet = false;
                    }
                });
    }

    private void handleBackAction() {
        if (draggingHomeItem != null || dragPendingItem != null) {
            cancelHomeItemDrag();
            return;
        }
        if (activePopoverDialog != null && activePopoverDialog.isShowing()) {
            dismissActivePopover();
            return;
        }
        if (drawerOverlay.getVisibility() == View.VISIBLE) {
            if (drawerSearch.getText().length() > 0) {
                drawerSearch.setText("");
                hideKeyboard(drawerSearch);
                resetDrawerTransform();
            } else {
                closeDrawer();
            }
            return;
        }
        if (fleetPage.getVisibility() == View.VISIBLE) {
            closeFleetPage();
        }
        // Launcher never finishes on Back.
    }

    private void bindViews() {
        rootLayout = findViewById(R.id.launcher_root);
        opWallpaperView = findViewById(R.id.launcher_op_wallpaper);
        homeCanvas = findViewById(R.id.launcher_home_canvas);
        glanceContainer = findViewById(R.id.launcher_glance);
        dateView = findViewById(R.id.launcher_date);
        airplayBtn = findViewById(R.id.launcher_btn_airplay);
        customizeBtn = findViewById(R.id.launcher_btn_customize);
        whisperRow = findViewById(R.id.launcher_whisper_row);
        liveDotView = findViewById(R.id.launcher_live_dot);
        whisperView = findViewById(R.id.launcher_whisper);
        mediaControls = findViewById(R.id.launcher_media_controls);
        mediaPrevBtn = findViewById(R.id.launcher_media_prev);
        mediaPlayPauseBtn = findViewById(R.id.launcher_media_play_pause);
        mediaNextBtn = findViewById(R.id.launcher_media_next);
        glanceSecondaryChip = findViewById(R.id.launcher_glance_secondary_chip);
        kilnBanner = findViewById(R.id.launcher_kiln_banner);
        toastView = findViewById(R.id.launcher_toast);
        homeBody = findViewById(R.id.launcher_home_body);
        primaryColumn = findViewById(R.id.launcher_primary_column);
        liveCardsRow = findViewById(R.id.launcher_live_cards_row);
        sessionsGrid = findViewById(R.id.launcher_sessions_grid);
        foldedWidgetsHost = findViewById(R.id.launcher_folded_widgets_host);
        foldedWidgetsContainer = findViewById(R.id.launcher_folded_widgets_container);
        widgetsColumn = findViewById(R.id.launcher_widgets_column);
        widgetsScroll = findViewById(R.id.launcher_widgets_scroll);
        widgetsContainer = findViewById(R.id.launcher_widgets_container);
        addWidgetBtn = findViewById(R.id.launcher_btn_add_widget);
        dockLayout = findViewById(R.id.launcher_dock);
        pixelSearchPill = findViewById(R.id.launcher_pixel_search);
        searchHintView = findViewById(R.id.launcher_search_hint);

        dragDropBar = findViewById(R.id.launcher_drag_drop_bar);
        dropExpandTarget = findViewById(R.id.launcher_drop_expand);
        dropRemoveTarget = findViewById(R.id.launcher_drop_remove);
        dragGhost = findViewById(R.id.launcher_drag_ghost);

        fleetPage = findViewById(R.id.launcher_fleet_page);
        fleetPageSubtitle = findViewById(R.id.fleet_page_subtitle);
        fleetPageScroll = findViewById(R.id.fleet_page_scroll);
        fleetHostsRow = findViewById(R.id.fleet_hosts_row);
        fleetKilnContainer = findViewById(R.id.fleet_kiln_container);
        fleetPortsContainer = findViewById(R.id.fleet_ports_container);
        fleetActionsRow = findViewById(R.id.fleet_actions_row);

        drawerOverlay = findViewById(R.id.launcher_drawer_overlay);
        drawerSearch = findViewById(R.id.drawer_search);
        drawerSearchClear = findViewById(R.id.drawer_search_clear);
        drawerToolsRow = findViewById(R.id.drawer_tools_row);
        drawerBrowseChrome = findViewById(R.id.drawer_browse_chrome);
        drawerPredictedRow = findViewById(R.id.drawer_predicted_row);
        drawerCategoryRow = findViewById(R.id.drawer_category_row);
        drawerSearchResultsScroll = findViewById(R.id.drawer_search_results_scroll);
        drawerSearchResults = findViewById(R.id.drawer_search_results);
        drawerAppsFrame = findViewById(R.id.drawer_apps_frame);
        drawerAppsGrid = findViewById(R.id.drawer_apps_grid);
        drawerAlphaScrubber = findViewById(R.id.drawer_alpha_scrubber);
        drawerScrubBubble = findViewById(R.id.drawer_scrub_bubble);
    }

    private void initInterFonts() {
        if (interRegular != null) return;
        interLight = OpFonts.light(this);
        interRegular = OpFonts.regular(this);
        interMedium = OpFonts.medium(this);
        interSemiBold = OpFonts.semiBold(this);
    }

    private Typeface interLight() {
        initInterFonts();
        return interLight;
    }

    private Typeface interRegular() {
        initInterFonts();
        return interRegular;
    }

    private Typeface interMedium() {
        initInterFonts();
        return interMedium;
    }

    private Typeface interSemiBold() {
        initInterFonts();
        return interSemiBold;
    }

    private void updatePaletteFromPack(ThemePackRegistry.Pack pack) {
        ThemePackRegistry.Pack p = pack != null
                ? pack
                : ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
        activeThemePack = p;
        if (p.isDefaultOpxy()) {
            OPXY_BLACK = 0xFF000000;
            OPXY_DECK = 0xFF0F0F0F;
            OPXY_CARD = 0xFF111111;
            OPXY_SURFACE = 0xFF141414;
            OPXY_KEYCAP = 0xFF181818;
            OPXY_ACTIVE_PILL = 0xFF1E1E1E;
            OPXY_HAIRLINE = 0xFF242424;
            OPXY_HANDLE = 0xFF333333;
            OPXY_RIM = 0xFF383838;
            OPXY_ORANGE = 0xFFFF4500;
            OPXY_GREEN = 0xFF2EBD6E;
            OPXY_OCHRE = 0xFFE5A93C;
            OPXY_RED = 0xFFE53935;
            OPXY_STEEL = 0xFF7890A8;
            OPXY_INK = 0xFFF2F1ED;
            OPXY_SECONDARY = 0xFF8A8A88;
            OPXY_MUTED = 0xFF555553;
            OPXY_INVERSE = 0xFF000000;
            OPXY_RIPPLE = 0x22FFFFFF;
            OPXY_ATTENTION_CARD = 0xFF14100E;
            OPXY_ATTENTION_RIM = 0x66FF4500;
        } else {
            OPXY_BLACK = p.surfaceCanvas;
            OPXY_DECK = p.surfacePanel;
            OPXY_CARD = p.surfacePanel;
            OPXY_SURFACE = p.surfaceElevated;
            OPXY_KEYCAP = p.surfaceElevated;
            OPXY_ACTIVE_PILL = p.selection;
            OPXY_HAIRLINE = p.hairline;
            OPXY_HANDLE = p.hairline;
            OPXY_RIM = p.hairline;
            OPXY_ORANGE = p.accentPrimary;
            OPXY_GREEN = p.ok;
            OPXY_OCHRE = p.warn;
            OPXY_RED = p.err;
            OPXY_STEEL = p.accentSecondary;
            OPXY_INK = p.inkPrimary;
            OPXY_SECONDARY = p.inkMuted;
            OPXY_MUTED = p.inkSubtle;
            OPXY_INVERSE = p.inkInverse;
            OPXY_RIPPLE = p.isDark() ? 0x22FFFFFF : 0x1A000000;
            OPXY_ATTENTION_CARD = ThemePackRegistry.blendArgb(
                    p.surfacePanel, p.accentPrimary, p.isDark() ? 0.10f : 0.08f);
            OPXY_ATTENTION_RIM = ThemePackRegistry.withAlpha(p.accentPrimary, 0x66);
        }
    }

    private void applySystemBarsAppearance(ThemePackRegistry.Pack pack) {
        Window w = getWindow();
        if (w == null) return;
        WindowInsetsController controller = w.getInsetsController();
        if (controller != null) {
            int lightFlags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            boolean isLight = pack != null && pack.isLight();
            controller.setSystemBarsAppearance(isLight ? lightFlags : 0, lightFlags);
        }
    }

    private void applyThemePack(ThemePackRegistry.Pack pack) {
        ThemePackRegistry.Pack resolved = pack != null
                ? pack
                : ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
        updatePaletteFromPack(resolved);
        applyTeChrome();
        applySystemBarsAppearance(resolved);
        updateWhisper(currentSnapshot);
        renderAtAGlance(currentGlance);
        renderHomeHostFilters();
        rebuildHomeItems();
        renderLiveCards(true);
        if (!currentDockApps.isEmpty()) {
            renderDock(currentDockApps);
        }
        buildDrawerCategoryChips();
        rebuildDrawerBrowseUi();
        renderFleetPage(currentSnapshot);
        if (sessionGridAdapter != null) {
            sessionGridAdapter.notifyDataSetChanged();
        }
        if (appGridAdapter != null) {
            appGridAdapter.notifyDataSetChanged();
        }
    }

    /**
     * Applies active hardware theme pack chrome (default OP-XY matte black), Inter 4.1
     * typography, procedural hardware surface, circular OP-1 physical action buttons,
     * host filter pills, and the Fold 2-pane hairline divider. Safe to re-run on live theme switches.
     */
    private void applyTeChrome() {
        initInterFonts();
        Typeface sansLight = interLight();
        Typeface sansRegular = interRegular();
        Typeface sansMedium = interMedium();
        Typeface sansSemiBold = interSemiBold();

        String surfaceStyle = BridgePrefs.getWallpaperStyle(this);
        if (rootLayout != null) {
            if (OpWallpaperView.STYLE_SYSTEM.equals(surfaceStyle)) {
                rootLayout.setBackgroundResource(R.drawable.bg_launcher_scrim);
            } else {
                rootLayout.setBackgroundColor(OPXY_BLACK);
            }
        }
        if (opWallpaperView != null) {
            opWallpaperView.setThemePack(activeThemePack);
            opWallpaperView.setStyle(surfaceStyle);
        }
        applySystemBarsAppearance(activeThemePack);

        // At-a-Glance Calm Swiss Header
        dateView.setTypeface(sansLight);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f);
        dateView.setLetterSpacing(-0.02f);
        dateView.setTextColor(OPXY_INK);
        dateView.setShadowLayer(0f, 0f, 0f, 0);

        if (airplayBtn != null) {
            airplayBtn.setBackground(teCircleRipple(OPXY_KEYCAP, OPXY_HAIRLINE));
        }
        updateAirPlayButtonTint();

        customizeBtn.setBackground(teCircleRipple(OPXY_KEYCAP, OPXY_HAIRLINE));
        customizeBtn.setImageTintList(ColorStateList.valueOf(OPXY_INK));

        whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
        liveDotView.setBackground(teCircleLedDrawable(OPXY_ORANGE));
        whisperView.setTypeface(sansMedium);
        whisperView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        whisperView.setLetterSpacing(0f);
        whisperView.setTextColor(OPXY_INK);

        mediaControls.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
        mediaPrevBtn.setTypeface(sansMedium);
        mediaPrevBtn.setTextColor(OPXY_INK);
        mediaPrevBtn.setBackground(teCircleRipple(0, 0));
        mediaPlayPauseBtn.setTypeface(sansMedium);
        mediaPlayPauseBtn.setTextColor(OPXY_ORANGE);
        mediaPlayPauseBtn.setBackground(teCircleRipple(0, 0));
        mediaNextBtn.setTypeface(sansMedium);
        mediaNextBtn.setTextColor(OPXY_INK);
        mediaNextBtn.setBackground(teCircleRipple(0, 0));

        glanceSecondaryChip.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
        glanceSecondaryChip.setTypeface(sansMedium);
        glanceSecondaryChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        glanceSecondaryChip.setLetterSpacing(0f);
        glanceSecondaryChip.setTextColor(OPXY_SECONDARY);

        // Kiln & Blocked-Agent Inline Approval Stack
        kilnBanner.setBackground(null);
        kilnBanner.setPadding(0, 0, 0, 0);

        // Floating Status Toast
        toastView.setBackground(teRect(OPXY_SURFACE, OPXY_HAIRLINE, 18f));
        toastView.setTypeface(sansMedium);
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        toastView.setLetterSpacing(0f);
        toastView.setTextColor(OPXY_INK);

        // Inject compact Home Host Filter Strip right below liveCardsRow (idempotent)
        if (hostFilterScroll == null) {
            hostFilterScroll = new HorizontalScrollView(this);
            hostFilterScroll.setHorizontalScrollBarEnabled(false);
            hostFilterScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            hostFilterScroll.setVisibility(View.GONE);
            LinearLayout.LayoutParams hfLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hfLp.setMarginStart(dp(16));
            hfLp.setMarginEnd(dp(16));
            hfLp.bottomMargin = dp(8);
            hostFilterScroll.setLayoutParams(hfLp);

            hostFilterRow = new LinearLayout(this);
            hostFilterRow.setOrientation(LinearLayout.HORIZONTAL);
            hostFilterRow.setGravity(Gravity.CENTER_VERTICAL);
            hostFilterScroll.addView(hostFilterRow, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            int liveCardsIdx = primaryColumn.indexOfChild(liveCardsRow);
            primaryColumn.addView(hostFilterScroll, liveCardsIdx >= 0 ? (liveCardsIdx + 1) : 0);
        }

        // Inject subtle 1dp Fold 2-Pane vertical divider between primaryColumn and widgetsColumn (idempotent)
        if (foldDividerView == null) {
            foldDividerView = new View(this);
            foldDividerView.setVisibility(View.GONE);
            LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                    Math.max(1, dp(1)), ViewGroup.LayoutParams.MATCH_PARENT);
            divLp.topMargin = dp(6);
            divLp.bottomMargin = dp(8);
            divLp.setMarginStart(dp(4));
            divLp.setMarginEnd(dp(8));
            int widgetsIdx = homeBody.indexOfChild(widgetsColumn);
            homeBody.addView(foldDividerView, widgetsIdx >= 0 ? widgetsIdx : homeBody.getChildCount(), divLp);
        }
        foldDividerView.setBackgroundColor(OPXY_HAIRLINE);

        // Unfolded Right Widgets Column "+ Add widget" + "Manage" calm pill footer row
        addWidgetBtn.setText("+ Add widget");
        addWidgetBtn.setTypeface(sansMedium);
        addWidgetBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        addWidgetBtn.setLetterSpacing(0f);
        addWidgetBtn.setTextColor(OPXY_INK);
        addWidgetBtn.setBackground(teRippleRect(OPXY_KEYCAP, OPXY_HAIRLINE, 17f));

        if (manageWidgetsBtn == null) {
            manageWidgetsBtn = new TextView(this);
            manageWidgetsBtn.setText("Manage");
            manageWidgetsBtn.setTypeface(sansMedium);
            manageWidgetsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            manageWidgetsBtn.setLetterSpacing(0f);
            manageWidgetsBtn.setGravity(Gravity.CENTER);
            manageWidgetsBtn.setPadding(dp(14), 0, dp(14), 0);
            manageWidgetsBtn.setVisibility(View.GONE);
            SpringAnimator.attachPressSpring(manageWidgetsBtn, 0.94f);
        }
        manageWidgetsBtn.setTextColor(OPXY_SECONDARY);
        manageWidgetsBtn.setBackground(teRippleRect(OPXY_SURFACE, 0, 17f));

        if (addWidgetBtn.getParent() == widgetsColumn) {
            int btnIdx = widgetsColumn.indexOfChild(addWidgetBtn);
            widgetsColumn.removeView(addWidgetBtn);

            LinearLayout widgetsFooterRow = new LinearLayout(this);
            widgetsFooterRow.setOrientation(LinearLayout.HORIZONTAL);
            widgetsFooterRow.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            footerLp.topMargin = dp(8);
            widgetsFooterRow.setLayoutParams(footerLp);

            LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            widgetsFooterRow.addView(addWidgetBtn, addLp);

            LinearLayout.LayoutParams manageLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            manageLp.setMarginStart(dp(8));
            widgetsFooterRow.addView(manageWidgetsBtn, manageLp);

            widgetsColumn.addView(widgetsFooterRow, btnIdx);
        }

        // Minimalist 2-Page Indicator
        View dot0 = findViewById(R.id.launcher_page_dot_0);
        if (dot0 != null) {
            ViewGroup.LayoutParams d0lp = dot0.getLayoutParams();
            d0lp.width = dp(16);
            d0lp.height = dp(3);
            dot0.setLayoutParams(d0lp);
            dot0.setBackgroundTintList(null);
            dot0.setBackground(teRect(OPXY_ORANGE, 0, 2f));
        }
        View dot1 = findViewById(R.id.launcher_page_dot_1);
        if (dot1 != null) {
            ViewGroup.LayoutParams d1lp = dot1.getLayoutParams();
            d1lp.width = dp(6);
            d1lp.height = dp(3);
            dot1.setLayoutParams(d1lp);
            dot1.setBackgroundTintList(null);
            dot1.setBackground(teRect(OPXY_RIM, 0, 2f));
        }

        // Matte Neutral Dock
        dockLayout.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 24f));

        // Bottom Search Pill
        pixelSearchPill.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 24f));
        if (searchHintView != null) {
            searchHintView.setText("Search");
            searchHintView.setTypeface(sansRegular);
            searchHintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            searchHintView.setLetterSpacing(0f);
            searchHintView.setTextColor(OPXY_SECONDARY);
        }
        for (int i = 0; i < pixelSearchPill.getChildCount(); i++) {
            View child = pixelSearchPill.getChildAt(i);
            if (child instanceof ImageView && !(child instanceof ImageButton)) {
                ((ImageView) child).setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
            } else if (child instanceof TextView && !(child instanceof ImageButton) && child != searchHintView) {
                TextView tv = (TextView) child;
                tv.setText("Search");
                tv.setTypeface(sansRegular);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tv.setLetterSpacing(0f);
                tv.setTextColor(OPXY_SECONDARY);
            }
        }
        View pillVoice = findViewById(R.id.launcher_pill_voice);
        if (pillVoice instanceof ImageButton) {
            ImageButton vb = (ImageButton) pillVoice;
            vb.setBackground(teCircleRipple(OPXY_ORANGE, 0));
            vb.setImageTintList(ColorStateList.valueOf(OPXY_INVERSE));
        }
        View pillFleet = findViewById(R.id.launcher_pill_fleet);
        if (pillFleet instanceof ImageButton) {
            ImageButton fb = (ImageButton) pillFleet;
            fb.setBackground(teCircleRipple(OPXY_KEYCAP, OPXY_HAIRLINE));
            fb.setImageTintList(ColorStateList.valueOf(OPXY_INK));
        }

        // Top Drag-and-Drop Strip
        dragDropBar.setBackground(teRect(OPXY_SURFACE, OPXY_HAIRLINE, 20f));
        dropExpandTarget.setTypeface(sansMedium);
        dropExpandTarget.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        dropExpandTarget.setLetterSpacing(0f);
        dropRemoveTarget.setTypeface(sansMedium);
        dropRemoveTarget.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        dropRemoveTarget.setLetterSpacing(0f);

        // Page 1: Fleet Space
        fleetPage.setBackgroundColor(OPXY_BLACK);
        View fleetBack = findViewById(R.id.fleet_btn_back);
        if (fleetBack instanceof ImageButton) {
            ImageButton fb = (ImageButton) fleetBack;
            fb.setBackground(teCircleRipple(OPXY_KEYCAP, OPXY_HAIRLINE));
            fb.setImageTintList(ColorStateList.valueOf(OPXY_INK));
        }
        View fleetSpawn = findViewById(R.id.fleet_btn_spawn);
        if (fleetSpawn instanceof ImageButton) {
            ImageButton fs = (ImageButton) fleetSpawn;
            fs.setBackground(teCircleRipple(OPXY_ORANGE, 0));
            fs.setImageTintList(ColorStateList.valueOf(OPXY_INVERSE));
        }
        fleetPageSubtitle.setTypeface(sansRegular);
        fleetPageSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        fleetPageSubtitle.setLetterSpacing(0f);
        fleetPageSubtitle.setTextColor(OPXY_SECONDARY);
        styleFleetPageHeaders(fleetPage, sansMedium, sansSemiBold);

        // Slide-Up App Drawer / Spotlight
        drawerOverlay.setBackground(createTopHairlineDeck(OPXY_BLACK, OPXY_HAIRLINE));
        View drawerHandle = findViewById(R.id.drawer_handle);
        if (drawerHandle != null) {
            ViewGroup.LayoutParams hlp = drawerHandle.getLayoutParams();
            hlp.width = dp(36);
            hlp.height = dp(4);
            drawerHandle.setLayoutParams(hlp);
            drawerHandle.setBackground(teRect(OPXY_HANDLE, 0, 2f));
        }
        if (drawerSearch.getParent() instanceof View) {
            View searchParent = (View) drawerSearch.getParent();
            searchParent.setBackground(teRect(OPXY_SURFACE, OPXY_HAIRLINE, 21f));
            if (searchParent instanceof ViewGroup) {
                ViewGroup spg = (ViewGroup) searchParent;
                for (int i = 0; i < spg.getChildCount(); i++) {
                    View c = spg.getChildAt(i);
                    if (c instanceof ImageView && !(c instanceof ImageButton)) {
                        ((ImageView) c).setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
                    }
                }
            }
        }
        drawerSearch.setTypeface(sansRegular);
        drawerSearch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        drawerSearch.setTextColor(OPXY_INK);
        drawerSearch.setHintTextColor(OPXY_SECONDARY);
        drawerSearch.setHint("Search");
        drawerSearchClear.setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));

        View drawerVoice = findViewById(R.id.drawer_btn_voice);
        if (drawerVoice instanceof ImageButton) {
            ImageButton dv = (ImageButton) drawerVoice;
            dv.setBackground(teCircleRipple(OPXY_ORANGE, 0));
            dv.setImageTintList(ColorStateList.valueOf(OPXY_INVERSE));
        }
        View drawerClose = findViewById(R.id.drawer_btn_close);
        if (drawerClose instanceof ImageButton) {
            ImageButton dc = (ImageButton) drawerClose;
            dc.setBackground(teCircleRipple(OPXY_KEYCAP, OPXY_HAIRLINE));
            dc.setImageTintList(ColorStateList.valueOf(OPXY_INK));
        }
        drawerPredictedRow.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 16f));

        // Clean circular scrub bubble
        GradientDrawable bubbleBg = new GradientDrawable();
        bubbleBg.setShape(GradientDrawable.OVAL);
        bubbleBg.setColor(OPXY_ORANGE);
        drawerScrubBubble.setBackground(bubbleBg);
        drawerScrubBubble.setTypeface(sansMedium);
        drawerScrubBubble.setTextColor(OPXY_INVERSE);
    }

    private void styleFleetPageHeaders(ViewGroup root, Typeface sansMedium, Typeface sansSemiBold) {
        if (root == null) return;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof TextView && child != fleetPageSubtitle) {
                TextView tv = (TextView) child;
                CharSequence raw = tv.getText();
                if (raw != null) {
                    String s = raw.toString().trim().toLowerCase(Locale.US);
                    if (s.contains("fleet")) {
                        tv.setText("Fleet");
                        tv.setTypeface(sansSemiBold);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
                        tv.setLetterSpacing(-0.01f);
                        tv.setTextColor(OPXY_INK);
                    } else if (s.contains("host")) {
                        tv.setText("Hosts");
                        tv.setTypeface(sansMedium);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        tv.setTextColor(OPXY_SECONDARY);
                        tv.setLetterSpacing(0f);
                    } else if (s.contains("kiln")) {
                        tv.setText("Kiln");
                        tv.setTypeface(sansMedium);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        tv.setTextColor(OPXY_SECONDARY);
                        tv.setLetterSpacing(0f);
                    } else if (s.contains("port")) {
                        tv.setText("Port mesh");
                        tv.setTypeface(sansMedium);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        tv.setTextColor(OPXY_SECONDARY);
                        tv.setLetterSpacing(0f);
                    } else if (s.contains("action") || s.contains("control")) {
                        tv.setText("Actions");
                        tv.setTypeface(sansMedium);
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                        tv.setTextColor(OPXY_SECONDARY);
                        tv.setLetterSpacing(0f);
                    }
                }
            } else if (child instanceof ViewGroup
                    && child != fleetHostsRow
                    && child != fleetKilnContainer
                    && child != fleetPortsContainer
                    && child != fleetActionsRow) {
                styleFleetPageHeaders((ViewGroup) child, sansMedium, sansSemiBold);
            }
        }
    }

    private GradientDrawable teRect(int fillColor, int strokeColor, float cornerDp) {
        return LiquidGlass.createTeSurface(this, fillColor, strokeColor, cornerDp);
    }

    private RippleDrawable teRippleRect(int fillColor, int strokeColor, float cornerDp) {
        return new RippleDrawable(
                ColorStateList.valueOf(OPXY_RIPPLE),
                teRect(fillColor, strokeColor, cornerDp),
                null);
    }

    private GradientDrawable teCircle(int fillColor, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(fillColor);
        if (strokeColor != 0) {
            gd.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return gd;
    }

    private RippleDrawable teCircleRipple(int fillColor, int strokeColor) {
        return new RippleDrawable(
                ColorStateList.valueOf(OPXY_RIPPLE),
                teCircle(fillColor, strokeColor),
                null);
    }

    private GradientDrawable teCircleLedDrawable(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private LayerDrawable teLeftAccentCard(int fillColor, int strokeColor, int accentColor, float cornerDp) {
        float r = cornerDp * getResources().getDisplayMetrics().density;
        GradientDrawable accentBar = new GradientDrawable();
        accentBar.setShape(GradientDrawable.RECTANGLE);
        accentBar.setCornerRadius(r);
        accentBar.setColor(accentColor);

        GradientDrawable surface = teRect(fillColor, strokeColor, cornerDp);
        LayerDrawable ld = new LayerDrawable(new Drawable[] { accentBar, surface });
        ld.setLayerInset(1, dp(3), 0, 0, 0);
        return ld;
    }

    private LayerDrawable createTopHairlineDeck(int fillColor, int hairlineColor) {
        GradientDrawable topLine = new GradientDrawable();
        topLine.setShape(GradientDrawable.RECTANGLE);
        topLine.setColor(hairlineColor);

        GradientDrawable body = new GradientDrawable();
        body.setShape(GradientDrawable.RECTANGLE);
        body.setColor(fillColor);

        LayerDrawable ld = new LayerDrawable(new Drawable[] { topLine, body });
        ld.setLayerInset(1, 0, Math.max(1, dp(1)), 0, 0);
        return ld;
    }

    private static String statusMicroTag(String status, boolean warmLive) {
        if ("blocked".equalsIgnoreCase(status)) return "Attention";
        if ("error".equalsIgnoreCase(status)) return "Error";
        if ("working".equalsIgnoreCase(status) || warmLive) return "Active";
        if ("done".equalsIgnoreCase(status)) return "Done";
        return "Idle";
    }

    private int teStatusColor(String status, boolean warmLive) {
        if ("blocked".equalsIgnoreCase(status)) return OPXY_ORANGE;
        if ("error".equalsIgnoreCase(status)) return OPXY_RED;
        if ("working".equalsIgnoreCase(status) || warmLive) return OPXY_GREEN;
        if ("done".equalsIgnoreCase(status)) return OPXY_SECONDARY;
        return OPXY_MUTED;
    }

    @SuppressWarnings("deprecation")
    private void applyEdgeToEdgeInsets() {
        getWindow().setDecorFitsSystemWindows(false);
        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int mask = WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime();
                android.graphics.Insets sys = insets.getInsets(mask);
                // Keep rootLayout unpadded so OpWallpaperView fills 100% edge-to-edge behind system bars
                v.setPadding(0, 0, 0, 0);
                if (opWallpaperView != null) {
                    opWallpaperView.setTopInsetPx(sys.top);
                }
                if (homeCanvas != null) {
                    homeCanvas.setPadding(sys.left, sys.top, sys.right, sys.bottom);
                }
                if (fleetPage != null) {
                    fleetPage.setPadding(
                            dp(20) + sys.left,
                            dp(18) + sys.top,
                            dp(20) + sys.right,
                            dp(12) + sys.bottom);
                }
                if (drawerOverlay != null) {
                    drawerOverlay.setPadding(
                            dp(16) + sys.left,
                            dp(10) + sys.top,
                            dp(16) + sys.right,
                            dp(10) + sys.bottom);
                }
                if (dragDropBar != null && dragDropBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                    FrameLayout.LayoutParams dlp = (FrameLayout.LayoutParams) dragDropBar.getLayoutParams();
                    dlp.leftMargin = dp(16) + sys.left;
                    dlp.topMargin = dp(10) + sys.top;
                    dlp.rightMargin = dp(16) + sys.right;
                    dragDropBar.setLayoutParams(dlp);
                }
                return insets;
            }
        });
    }

    private void applyFoldColumns(Configuration cfg) {
        int sw = cfg != null ? cfg.screenWidthDp : getResources().getConfiguration().screenWidthDp;
        isUnfolded = sw >= UNFOLDED_DP_THRESHOLD;
        int homeCols = isUnfolded ? (sw >= 840 ? 5 : 4) : 4;
        int drawerCols = isUnfolded ? 6 : 4;
        sessionsGrid.setNumColumns(homeCols);
        drawerAppsGrid.setNumColumns(drawerCols);

        if (isUnfolded) {
            homeBody.setOrientation(LinearLayout.HORIZONTAL);
            primaryColumn.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1.15f));
            if (foldDividerView != null) {
                foldDividerView.setVisibility(View.VISIBLE);
            }
            widgetsColumn.setLayoutParams(new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f));
            widgetsColumn.setVisibility(View.VISIBLE);
            foldedWidgetsHost.setVisibility(View.GONE);
        } else {
            homeBody.setOrientation(LinearLayout.VERTICAL);
            primaryColumn.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));
            if (foldDividerView != null) {
                foldDividerView.setVisibility(View.GONE);
            }
            widgetsColumn.setVisibility(View.GONE);
            boolean hasWidgets = widgetHost != null && widgetHost.getPinnedWidgetCount() > 0;
            foldedWidgetsHost.setVisibility(hasWidgets ? View.VISIBLE : View.GONE);
        }
    }

    private void refreshWidgetsUI() {
        if (widgetHost == null || widgetsContainer == null || foldedWidgetsContainer == null) {
            return;
        }
        int sw = getResources().getConfiguration().screenWidthDp;
        int count = widgetHost.getPinnedWidgetCount();
        if (manageWidgetsBtn != null) {
            manageWidgetsBtn.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        }
        if (isUnfolded) {
            foldedWidgetsHost.setVisibility(View.GONE);
            widgetsColumn.setVisibility(View.VISIBLE);
            int availWidthDp = Math.max(200, Math.round(sw * (0.85f / 2.0f)) - 24);
            widgetHost.populateWidgetsContainer(widgetsContainer, availWidthDp);
            foldedWidgetsContainer.removeAllViews();
        } else {
            widgetsColumn.setVisibility(View.GONE);
            if (count > 0) {
                int availWidthDp = Math.max(240, sw - 32);
                widgetHost.populateWidgetsContainer(foldedWidgetsContainer, availWidthDp);
                widgetsContainer.removeAllViews();
                int rendered = foldedWidgetsContainer.getChildCount();
                if (rendered > 0) {
                    foldedWidgetsContainer.addView(buildFoldedWidgetsHeader(rendered), 0);
                    foldedWidgetsHost.setVisibility(View.VISIBLE);
                } else {
                    foldedWidgetsHost.setVisibility(View.GONE);
                }
            } else {
                foldedWidgetsHost.setVisibility(View.GONE);
                foldedWidgetsContainer.removeAllViews();
                widgetsContainer.removeAllViews();
            }
        }
    }

    private View buildFoldedWidgetsHeader(int widgetCount) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        bar.setLayoutParams(lp);

        TextView label = new TextView(this);
        label.setText("Widgets (" + widgetCount + ")");
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        label.setTextColor(OPXY_SECONDARY);
        bar.addView(label, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView manageChip = new TextView(this);
        manageChip.setText("Manage");
        manageChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        manageChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        manageChip.setTextColor(OPXY_INK);
        manageChip.setPadding(dp(11), dp(4), dp(11), dp(4));
        manageChip.setBackground(teRippleRect(OPXY_KEYCAP, 0, 14f));
        SpringAnimator.attachPressSpring(manageChip, 0.94f);
        manageChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                if (widgetHost != null) {
                    widgetHost.showManageWidgetsSheet();
                }
            }
        });
        bar.addView(manageChip);
        return bar;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void wireControls() {
        // Pinned Circular OP-1 AirPlay Button (Header Top-Right)
        if (airplayBtn != null) {
            SpringAnimator.attachOpKeyPhysics(airplayBtn);
            airplayBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    AirPlayBridge.showSheet(LauncherActivity.this);
                }
            });
        }

        // Material 3 Home Customize Action + Long-Press At-a-Glance
        SpringAnimator.attachPressSpring(customizeBtn, 0.90f);
        customizeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                showHomeCustomizeSheet();
            }
        });

        // At-a-Glance Continuity Assist Chip
        SpringAnimator.attachPressSpring(whisperRow, 0.95f);
        View.OnClickListener handoffClick = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                FleetModels.SessionInfo target = handoffSession;
                if (target == null && currentSnapshot != null && !currentSnapshot.sessions.isEmpty()) {
                    target = currentSnapshot.topAttentionSession();
                }
                if (target != null && currentSnapshot != null) {
                    SessionWindowActivity.launchFromView(
                            LauncherActivity.this, target, currentSnapshot.activeBaseUrl, whisperRow);
                    return;
                }
                fetchOnceAsync();
            }
        };
        whisperRow.setOnClickListener(handoffClick);
        glanceContainer.setOnClickListener(handoffClick);
        View.OnLongClickListener customizeLongClick = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.tick(LauncherActivity.this);
                showHomeCustomizeSheet();
                return true;
            }
        };
        glanceContainer.setOnLongClickListener(customizeLongClick);
        whisperRow.setOnLongClickListener(customizeLongClick);

        // Compact Material 3 Media Controls
        SpringAnimator.attachPressSpring(mediaPrevBtn, 0.88f);
        mediaPrevBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                BadgeNotificationListener.mediaPrev();
            }
        });
        SpringAnimator.attachPressSpring(mediaPlayPauseBtn, 0.88f);
        mediaPlayPauseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                BadgeNotificationListener.mediaPlayPause();
            }
        });
        SpringAnimator.attachPressSpring(mediaNextBtn, 0.88f);
        mediaNextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                BadgeNotificationListener.mediaNext();
            }
        });

        SpringAnimator.attachPressSpring(glanceSecondaryChip, 0.95f);

        // "+ ADD WIDGET" & "MANAGE" machined keycaps in Unfolded Right Widgets Column
        SpringAnimator.attachPressSpring(addWidgetBtn, 0.94f);
        addWidgetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                if (widgetHost != null) {
                    widgetHost.showWidgetPickerSheet();
                }
            }
        });
        addWidgetBtn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.tick(LauncherActivity.this);
                if (widgetHost != null) {
                    widgetHost.showManageWidgetsSheet();
                }
                return true;
            }
        });
        if (manageWidgetsBtn != null) {
            manageWidgetsBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    if (widgetHost != null) {
                        widgetHost.showManageWidgetsSheet();
                    }
                }
            });
        }

        View pageDots = findViewById(R.id.launcher_page_dots);
        SpringAnimator.attachPressSpring(pageDots, 0.92f);
        pageDots.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                openFleetPage();
            }
        });

        SpringAnimator.attachPressSpring(pixelSearchPill, 0.97f);
        pixelSearchPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                openDrawer(true);
            }
        });

        View pillVoice = findViewById(R.id.launcher_pill_voice);
        SpringAnimator.attachPressSpring(pillVoice, 0.90f);
        pillVoice.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                startActivity(new Intent(LauncherActivity.this, AssistActivity.class));
            }
        });

        View pillFleet = findViewById(R.id.launcher_pill_fleet);
        SpringAnimator.attachPressSpring(pillFleet, 0.90f);
        pillFleet.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                openFleetPage();
            }
        });

        View fleetBack = findViewById(R.id.fleet_btn_back);
        SpringAnimator.attachPressSpring(fleetBack, 0.90f);
        fleetBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeFleetPage();
            }
        });

        View fleetSpawn = findViewById(R.id.fleet_btn_spawn);
        SpringAnimator.attachPressSpring(fleetSpawn, 0.90f);
        fleetSpawn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                showSpawnSheet();
            }
        });

        // Drawer controls
        findViewById(R.id.drawer_handle).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                closeDrawer();
            }
        });

        View drawerClose = findViewById(R.id.drawer_btn_close);
        SpringAnimator.attachPressSpring(drawerClose, 0.90f);
        drawerClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
            }
        });

        View drawerVoice = findViewById(R.id.drawer_btn_voice);
        SpringAnimator.attachPressSpring(drawerVoice, 0.90f);
        drawerVoice.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                startActivity(new Intent(LauncherActivity.this, AssistActivity.class));
            }
        });

        drawerSearchClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                drawerSearch.setText("");
                hideKeyboard(drawerSearch);
            }
        });

        drawerSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String q = s.toString().trim();
                drawerSearchClear.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                if (q.isEmpty()) {
                    ++searchGeneration;
                    drawerSearchResultsScroll.setVisibility(View.GONE);
                    drawerBrowseChrome.setVisibility(View.VISIBLE);
                    drawerAppsFrame.setVisibility(View.VISIBLE);
                } else {
                    drawerBrowseChrome.setVisibility(View.GONE);
                    drawerAppsFrame.setVisibility(View.GONE);
                    drawerSearchResultsScroll.setVisibility(View.VISIBLE);
                    renderSearchResults(q);
                }
            }
        });

        drawerSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEARCH
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    String q = drawerSearch.getText().toString().trim();
                    if (!q.isEmpty()) {
                        dispatchVoiceCommand(q);
                    }
                    return true;
                }
                return false;
            }
        });

        // Haptic A-Z Alpha Scrubber + Floating Matte M3 Letter Bubble
        drawerAlphaScrubber.setListener(new AlphaScrubberView.Listener() {
            @Override
            public void onLetterSelected(char letter, float centerY) {
                showScrubBubble(letter, centerY);
                scrollDrawerToLetter(letter);
            }

            @Override
            public void onScrubEnd() {
                hideScrubBubble();
            }
        });

        buildDrawerTools();
        buildFleetActions();
    }

    // -------------------------------------------------------------------------
    // 1:1 Finger-Tracked Interactive Drawer, Page Swipe & Home Grid Drag-and-Drop
    // -------------------------------------------------------------------------

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev == null || rootLayout == null) {
            return super.dispatchTouchEvent(ev);
        }

        int action = ev.getActionMasked();

        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                activePointerId = ev.getPointerId(0);
                float rawX = ev.getRawX(0);
                float rawY = ev.getRawY(0);
                lastTouchRawX = rawX;
                lastTouchRawY = rawY;
                dragMode = DRAG_NONE;
                dragDownX = rawX;
                dragDownY = rawY;
                dragDownInBottomBar = isPointInsideView(dockLayout, rawX, rawY)
                        || isPointInsideView(pixelSearchPill, rawX, rawY);
                dragDownInHomeHostFilter = hostFilterScroll != null
                        && hostFilterScroll.getVisibility() == View.VISIBLE
                        && isPointInsideView(hostFilterScroll, rawX, rawY);
                dragDownInFleetHScroll = fleetPage.getVisibility() == View.VISIBLE
                        && (isPointInsideScrollableHView(fleetHostsRow, rawX, rawY)
                        || isPointInsideScrollableHView(fleetActionsRow, rawX, rawY));
                dragDownInWidgetsScroll = (widgetsColumn.getVisibility() == View.VISIBLE
                        && isPointInsideView(widgetsColumn, rawX, rawY))
                        || (foldedWidgetsHost.getVisibility() == View.VISIBLE
                        && isPointInsideView(foldedWidgetsHost, rawX, rawY));
                dragDownInDrawerScrubber = drawerOverlay.getVisibility() == View.VISIBLE
                        && drawerAppsFrame.getVisibility() == View.VISIBLE
                        && isPointInsideView(drawerAlphaScrubber, rawX, rawY);
                dragDownInDrawerHScroll = drawerOverlay.getVisibility() == View.VISIBLE
                        && (isPointInsideView(drawerToolsRow, rawX, rawY)
                        || isPointInsideView(drawerCategoryRow, rawX, rawY));
                recycleVelocityTracker();
                velocityTracker = VelocityTracker.obtain();
                addRawVelocityPoint(ev, 0);
                return super.dispatchTouchEvent(ev);
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                if (draggingHomeItem != null || dragPendingItem != null || dragMode != DRAG_NONE) {
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int actionIndex = ev.getActionIndex();
                int pointerId = ev.getPointerId(actionIndex);
                if (pointerId == activePointerId) {
                    int newIndex = (actionIndex == 0) ? 1 : 0;
                    if (newIndex < ev.getPointerCount()) {
                        float oldX = ev.getRawX(actionIndex);
                        float oldY = ev.getRawY(actionIndex);
                        float newX = ev.getRawX(newIndex);
                        float newY = ev.getRawY(newIndex);
                        float shiftX = newX - oldX;
                        float shiftY = newY - oldY;
                        dragDownX += shiftX;
                        dragDownY += shiftY;
                        dragPendingDownX += shiftX;
                        dragPendingDownY += shiftY;
                        if (draggingHomeItem != null) {
                            dragGhostOffsetX += (oldX - newX);
                            dragGhostOffsetY += (oldY - newY);
                        }
                        lastTouchRawX = newX;
                        lastTouchRawY = newY;
                        activePointerId = ev.getPointerId(newIndex);
                        if (velocityTracker != null) {
                            velocityTracker.clear();
                        }
                    } else {
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                    }
                }
                if (draggingHomeItem != null || dragPendingItem != null || dragMode != DRAG_NONE) {
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }

            case MotionEvent.ACTION_MOVE: {
                int pointerIndex = resolveActivePointerIndex(ev);
                if (pointerIndex < 0) {
                    return (draggingHomeItem != null || dragPendingItem != null || dragMode != DRAG_NONE)
                            || super.dispatchTouchEvent(ev);
                }
                float rawX = ev.getRawX(pointerIndex);
                float rawY = ev.getRawY(pointerIndex);
                lastTouchRawX = rawX;
                lastTouchRawY = rawY;

                // Active Home Grid Drag-and-Drop suppresses page/drawer swipes
                if (draggingHomeItem != null) {
                    updateHomeItemDrag(rawX, rawY);
                    return true;
                }

                // Armed long-press: stay quiet until > 14dp lift, or open sheet on lift
                if (dragPendingItem != null) {
                    float pDx = rawX - dragPendingDownX;
                    float pDy = rawY - dragPendingDownY;
                    float thresholdPx = dp(DRAG_START_SLOP_DP);
                    if ((pDx * pDx) + (pDy * pDy) > (thresholdPx * thresholdPx)) {
                        startHomeItemDrag(dragPendingItem, dragPendingAnchorView, rawX, rawY, ev);
                    }
                    return true;
                }

                if (ev.getPointerCount() > 1 && dragMode == DRAG_NONE) {
                    return super.dispatchTouchEvent(ev);
                }

                addRawVelocityPoint(ev, pointerIndex);
                float dx = rawX - dragDownX;
                float dy = rawY - dragDownY;

                if (dragMode == DRAG_NONE) {
                    boolean drawerVisible = drawerOverlay.getVisibility() == View.VISIBLE;
                    boolean fleetVisible = fleetPage.getVisibility() == View.VISIBLE;

                    if (!drawerVisible && !fleetVisible) {
                        // Page 0: Home Canvas
                        if (!dragDownInHomeHostFilter && dx < -touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                            beginInteractiveDrag(DRAG_OPEN_FLEET, ev);
                        } else if (dy < -touchSlop && Math.abs(dy) > Math.abs(dx) * 1.35f) {
                            // Never steal vertical swipes starting inside Android widgets (Calendar/Gmail/Tasks)
                            if (dragDownInBottomBar || (!dragDownInWidgetsScroll && !sessionsGrid.canScrollVertically(1))) {
                                beginInteractiveDrag(DRAG_OPEN_DRAWER, ev);
                            }
                        } else if (dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.35f) {
                            if (!dragDownInBottomBar && !dragDownInWidgetsScroll && !sessionsGrid.canScrollVertically(-1)) {
                                beginInteractiveDrag(DRAG_OPEN_SPOTLIGHT, ev);
                            }
                        }
                    } else if (fleetVisible && !drawerVisible) {
                        // Page 1: Fleet Space -> Swipe RIGHT glides back to Home
                        if (!dragDownInFleetHScroll && dx > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                            beginInteractiveDrag(DRAG_CLOSE_FLEET, ev);
                        }
                    } else if (drawerVisible) {
                        // App Drawer -> Swipe DOWN glides drawer closed when list is at top
                        boolean activeAtTop = drawerSearchResultsScroll.getVisibility() == View.VISIBLE
                                ? !drawerSearchResultsScroll.canScrollVertically(-1)
                                : !drawerAppsGrid.canScrollVertically(-1);
                        if (!dragDownInDrawerScrubber && !dragDownInDrawerHScroll
                                && dy > touchSlop && Math.abs(dy) > Math.abs(dx) * 1.35f && activeAtTop) {
                            beginInteractiveDrag(DRAG_CLOSE_DRAWER, ev);
                        }
                    }
                }

                if (dragMode != DRAG_NONE) {
                    updateInteractiveDrag(dx, dy);
                    return true;
                }
                return super.dispatchTouchEvent(ev);
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean cancelled = (action == MotionEvent.ACTION_CANCEL);
                int pointerIndex = resolveActivePointerIndex(ev);
                float rawX = pointerIndex >= 0 ? ev.getRawX(pointerIndex) : lastTouchRawX;
                float rawY = pointerIndex >= 0 ? ev.getRawY(pointerIndex) : lastTouchRawY;
                activePointerId = MotionEvent.INVALID_POINTER_ID;

                if (draggingHomeItem != null) {
                    if (cancelled) {
                        cancelHomeItemDrag();
                    } else {
                        finishHomeItemDrag(rawX, rawY);
                    }
                    recycleVelocityTracker();
                    return true;
                }

                if (dragPendingItem != null) {
                    HomeGridItem pending = dragPendingItem;
                    View anchor = dragPendingAnchorView;
                    dragPendingItem = null;
                    dragPendingAnchorView = null;
                    if (anchor != null) {
                        SpringAnimator.animateScale(anchor, 1f, SPRING_STIFFNESS, SPRING_DAMPING);
                    }
                    MotionEvent cancelEv = MotionEvent.obtain(ev);
                    cancelEv.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancelEv);
                    cancelEv.recycle();
                    recycleVelocityTracker();
                    if (!cancelled) {
                        openHomeItemShortcutMenu(pending, anchor);
                    }
                    return true;
                }

                if (dragMode != DRAG_NONE) {
                    if (pointerIndex >= 0) {
                        addRawVelocityPoint(ev, pointerIndex);
                    }
                    float vx = 0f;
                    float vy = 0f;
                    if (velocityTracker != null) {
                        velocityTracker.computeCurrentVelocity(1000);
                        vx = velocityTracker.getXVelocity();
                        vy = velocityTracker.getYVelocity();
                    }
                    finishInteractiveDrag(rawX - dragDownX, rawY - dragDownY, vx, vy, cancelled);
                    dragMode = DRAG_NONE;
                    recycleVelocityTracker();
                    return true;
                }
                recycleVelocityTracker();
                return super.dispatchTouchEvent(ev);
            }

            default:
                return super.dispatchTouchEvent(ev);
        }
    }

    private int resolveActivePointerIndex(MotionEvent ev) {
        if (ev == null || ev.getPointerCount() <= 0) return -1;
        if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
            int idx = ev.findPointerIndex(activePointerId);
            if (idx >= 0 && idx < ev.getPointerCount()) {
                return idx;
            }
        }
        return 0;
    }

    private void addRawVelocityPoint(MotionEvent ev, int pointerIndex) {
        if (velocityTracker == null || ev == null
                || pointerIndex < 0 || pointerIndex >= ev.getPointerCount()) {
            return;
        }
        int vtAction = ev.getActionMasked() == MotionEvent.ACTION_DOWN
                ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE;
        MotionEvent copy = MotionEvent.obtain(
                ev.getDownTime(),
                ev.getEventTime(),
                vtAction,
                ev.getRawX(pointerIndex),
                ev.getRawY(pointerIndex),
                0);
        velocityTracker.addMovement(copy);
        copy.recycle();
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    // -------------------------------------------------------------------------
    // Direct Home Grid Drag-and-Drop (Lift -> Top Bar / Folder Merge / Reorder)
    // -------------------------------------------------------------------------

    private boolean armHomeItemLongPress(HomeGridItem item, View anchor) {
        if (item == null) return false;
        if (drawerOverlay.getVisibility() == View.VISIBLE
                || fleetPage.getVisibility() == View.VISIBLE
                || dragMode != DRAG_NONE
                || draggingHomeItem != null) {
            return false;
        }
        if (item.type == HomeGridItem.TYPE_NEW) {
            Haptics.tick(this);
            showHomeCustomizeSheet();
            return true;
        }
        Haptics.click(this);
        dragPendingItem = item;
        dragPendingAnchorView = anchor;
        dragPendingDownX = lastTouchRawX;
        dragPendingDownY = lastTouchRawY;
        if (anchor != null) {
            SpringAnimator.animateScale(anchor, 1.05f, 440f, 0.72f);
        }
        return true;
    }

    private void openHomeItemShortcutMenu(HomeGridItem item, View anchor) {
        if (item == null) return;
        if (item.type == HomeGridItem.TYPE_FOLDER && item.folderName != null) {
            showFolderOptionsSheet(item.folderName);
        } else if (item.type == HomeGridItem.TYPE_SESSION && item.session != null) {
            showSessionShortcutMenu(item.session, anchor);
        } else if (item.type == HomeGridItem.TYPE_APP && item.app != null) {
            showAppPinSheet(item.app, true);
        } else if (item.type == HomeGridItem.TYPE_WEB_APP && item.webApp != null) {
            showWebAppOptionsSheet(item.webApp, anchor);
        } else if (item.type == HomeGridItem.TYPE_APP_PAIR && item.appPair != null) {
            showAppPairOptionsSheet(item.appPair);
        }
    }

    private void startHomeItemDrag(HomeGridItem item, View anchor, float rawX, float rawY, MotionEvent ev) {
        if (item == null) return;

        // Cancel child press cleanly so icons rebound and clicks never misfire
        MotionEvent cancel = MotionEvent.obtain(ev);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();

        if (anchor != null) {
            SpringAnimator.cancel(anchor);
            anchor.setScaleX(1f);
            anchor.setScaleY(1f);
        }

        dragPendingItem = null;
        dragPendingAnchorView = null;
        draggingHomeItem = item;
        draggingHomeItemKey = item.stableKey();
        dragGhostOffsetX = 0f;
        dragGhostOffsetY = 0f;
        hoveredTopTarget = TOP_DROP_NONE;
        clearFolderHoverState();

        // Populate floating ghost matching lifted icon
        SpringAnimator.cancel(dragGhost);
        dragGhost.animate().cancel();
        dragGhost.removeAllViews();
        dragGhost.addView(buildDragGhostContent(item));
        int unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        dragGhost.measure(unspec, unspec);
        dragGhostMeasuredW = Math.max(dp(72), dragGhost.getMeasuredWidth());
        dragGhostMeasuredH = Math.max(dp(84), dragGhost.getMeasuredHeight());
        dragGhost.setVisibility(View.VISIBLE);
        dragGhost.setAlpha(0.96f);
        dragGhost.setScaleX(1.0f);
        dragGhost.setScaleY(1.0f);
        positionDragGhost(rawX, rawY);
        SpringAnimator.animateScale(dragGhost, 1.14f, 440f, 0.72f);

        // Configure and spring frosted top drop bar into view
        configureTopDropBarForItem(item);
        SpringAnimator.cancel(dragDropBar);
        dragDropBar.animate().cancel();
        dragDropBar.setVisibility(View.VISIBLE);
        dragDropBar.setAlpha(0f);
        dragDropBar.setTranslationY(-dp(76));
        dragDropBar.animate().alpha(1f).setDuration(140L).start();
        SpringAnimator.animateTranslationY(dragDropBar, 0f, 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);

        Haptics.tick(this);
        updateGridHoverVisuals();
    }

    private View buildDragGhostContent(HomeGridItem item) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(6), dp(4), dp(6), dp(4));

        ImageView iv = new ImageView(this);
        if (item.type == HomeGridItem.TYPE_FOLDER) {
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(62), dp(62)));
            iv.setImageBitmap(SessionIconFactory.createFolderIcon(this, buildFolderPreviewBitmaps(item.folderKeys)));
        } else if (item.type == HomeGridItem.TYPE_SESSION && item.session != null) {
            String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
            boolean warmLive = RexSessionPool.getInstance(this).isWarmLive(item.session.uniqueKey());
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(62), dp(62)));
            iv.setImageBitmap(SessionIconFactory.createIcon(
                    this, item.session.cleanTitle(), item.session.hostSlug(baseUrl), item.session.status, warmLive));
        } else if (item.type == HomeGridItem.TYPE_APP && item.app != null) {
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            bindAppIcon(iv, item.app);
        } else if (item.type == HomeGridItem.TYPE_WEB_APP && item.webApp != null) {
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            iv.setImageBitmap(ThemedIconFactory.createWebAppIcon(this, item.webApp.title, item.webApp.url));
        } else if (item.type == HomeGridItem.TYPE_APP_PAIR && item.appPair != null) {
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
            iv.setImageBitmap(resolveAppPairBitmap(item.appPair));
        }
        cell.addView(iv);

        TextView lbl = new TextView(this);
        lbl.setText(item.displayLabel());
        lbl.setTextColor(OPXY_INK);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        lbl.setGravity(Gravity.CENTER);
        lbl.setMaxLines(1);
        lbl.setMaxWidth(dp(86));
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setPadding(dp(2), dp(5), dp(2), 0);
        cell.addView(lbl);
        return cell;
    }

    private void configureTopDropBarForItem(HomeGridItem item) {
        resetTopDropTargetStyles();
        if (item.type == HomeGridItem.TYPE_SESSION && item.session != null) {
            boolean expanded = BridgePrefs.isSessionExpanded(this, item.session.uniqueKey());
            dropExpandTarget.setVisibility(View.VISIBLE);
            dropExpandTarget.setText(expanded ? "Collapse" : "Live card");
            dropRemoveTarget.setVisibility(View.VISIBLE);
            dropRemoveTarget.setText("Cancel");
        } else if (item.type == HomeGridItem.TYPE_APP) {
            dropExpandTarget.setVisibility(View.GONE);
            dropRemoveTarget.setVisibility(View.VISIBLE);
            dropRemoveTarget.setText("Unpin");
        } else if (item.type == HomeGridItem.TYPE_WEB_APP || item.type == HomeGridItem.TYPE_APP_PAIR) {
            dropExpandTarget.setVisibility(View.GONE);
            dropRemoveTarget.setVisibility(View.VISIBLE);
            dropRemoveTarget.setText("Remove");
        } else if (item.type == HomeGridItem.TYPE_FOLDER) {
            dropExpandTarget.setVisibility(View.GONE);
            dropRemoveTarget.setVisibility(View.VISIBLE);
            dropRemoveTarget.setText("Dissolve");
        }
    }

    private void resetTopDropTargetStyles() {
        SpringAnimator.cancel(dropExpandTarget);
        SpringAnimator.cancel(dropRemoveTarget);
        dropExpandTarget.setScaleX(1f);
        dropExpandTarget.setScaleY(1f);
        dropExpandTarget.setBackground(teRect(OPXY_KEYCAP, 0, 14f));
        dropExpandTarget.setTextColor(OPXY_INK);

        dropRemoveTarget.setScaleX(1f);
        dropRemoveTarget.setScaleY(1f);
        dropRemoveTarget.setBackground(teRect(OPXY_KEYCAP, 0, 14f));
        dropRemoveTarget.setTextColor(OPXY_RED);
    }

    private void positionDragGhost(float rawX, float rawY) {
        if (dragGhost == null || rootLayout == null) return;
        rootLayout.getLocationOnScreen(tmpScreenLoc);
        float originX = tmpScreenLoc[0] + rootLayout.getPaddingLeft();
        float originY = tmpScreenLoc[1] + rootLayout.getPaddingTop();
        int gw = dragGhost.getWidth() > 0 ? dragGhost.getWidth() : dragGhostMeasuredW;
        int gh = dragGhost.getHeight() > 0 ? dragGhost.getHeight() : dragGhostMeasuredH;
        dragGhost.setTranslationX(rawX - originX - (gw * 0.5f));
        dragGhost.setTranslationY(rawY - originY - (gh * 0.5f) - dp(12));
    }

    private void updateHomeItemDrag(float rawX, float rawY) {
        if (draggingHomeItem == null) return;
        float fx = rawX + dragGhostOffsetX;
        float fy = rawY + dragGhostOffsetY;
        positionDragGhost(fx, fy);

        int topTarget = hitTestTopDropBar(fx, fy);
        if (topTarget != hoveredTopTarget) {
            hoveredTopTarget = topTarget;
            applyTopDropHighlight(topTarget);
            if (topTarget != TOP_DROP_NONE) {
                Haptics.tick(this);
            }
        }
        if (topTarget != TOP_DROP_NONE) {
            clearFolderHoverState();
            return;
        }

        updateGridFolderHover(fx, fy);
    }

    private int hitTestTopDropBar(float rawX, float rawY) {
        if (dragDropBar == null || dragDropBar.getVisibility() != View.VISIBLE) {
            return TOP_DROP_NONE;
        }
        int pad = dp(12);
        if (dropExpandTarget.getVisibility() == View.VISIBLE
                && isPointInsideViewSlop(dropExpandTarget, rawX, rawY, pad)) {
            return TOP_DROP_EXPAND;
        }
        if (dropRemoveTarget.getVisibility() == View.VISIBLE
                && isPointInsideViewSlop(dropRemoveTarget, rawX, rawY, pad)) {
            return TOP_DROP_REMOVE;
        }
        return TOP_DROP_NONE;
    }

    private boolean isPointInsideViewSlop(View v, float rawX, float rawY, int slopPx) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        v.getLocationOnScreen(tmpScreenLoc);
        return rawX >= tmpScreenLoc[0] - slopPx
                && rawX <= tmpScreenLoc[0] + v.getWidth() + slopPx
                && rawY >= tmpScreenLoc[1] - slopPx
                && rawY <= tmpScreenLoc[1] + v.getHeight() + slopPx;
    }

    private void applyTopDropHighlight(int target) {
        if (target == TOP_DROP_EXPAND) {
            dropExpandTarget.setBackground(teRect(OPXY_ORANGE, 0, 14f));
            dropExpandTarget.setTextColor(OPXY_INVERSE);
            SpringAnimator.animateScale(dropExpandTarget, 1.04f, 420f, 0.72f);
        } else {
            dropExpandTarget.setBackground(teRect(OPXY_KEYCAP, 0, 14f));
            dropExpandTarget.setTextColor(OPXY_INK);
            SpringAnimator.animateScale(dropExpandTarget, 1.0f, 380f, 0.80f);
        }

        if (target == TOP_DROP_REMOVE) {
            dropRemoveTarget.setBackground(teRect(OPXY_RED, 0, 14f));
            dropRemoveTarget.setTextColor(OPXY_INVERSE);
            SpringAnimator.animateScale(dropRemoveTarget, 1.04f, 420f, 0.72f);
        } else {
            dropRemoveTarget.setBackground(teRect(OPXY_KEYCAP, 0, 14f));
            dropRemoveTarget.setTextColor(OPXY_RED);
            SpringAnimator.animateScale(dropRemoveTarget, 1.0f, 380f, 0.80f);
        }
    }

    private void updateGridFolderHover(float rawX, float rawY) {
        if (draggingHomeItem == null || draggingHomeItem.type == HomeGridItem.TYPE_FOLDER) {
            clearFolderHoverState();
            return;
        }
        int first = sessionsGrid.getFirstVisiblePosition();
        int count = sessionsGrid.getChildCount();
        HomeGridItem matchedItem = null;
        String matchedKey = null;

        for (int i = 0; i < count; i++) {
            int pos = first + i;
            if (pos < 0 || pos >= homeItems.size()) continue;
            HomeGridItem candidate = homeItems.get(pos);
            if (candidate.type == HomeGridItem.TYPE_NEW) continue;
            String key = candidate.stableKey();
            if (key.equals(draggingHomeItemKey)) continue;

            View child = sessionsGrid.getChildAt(i);
            if (child == null) continue;
            child.getLocationOnScreen(tmpScreenLoc);
            int left = tmpScreenLoc[0];
            int top = tmpScreenLoc[1];
            int w = child.getWidth();
            int h = child.getHeight();
            if (rawY < top - dp(6) || rawY > top + h + dp(6)) continue;

            // Center zone triggers frosted folder hover; edges allow drag-between-slots reorder
            float edgeMargin = (candidate.type == HomeGridItem.TYPE_FOLDER) ? (w * 0.08f) : (w * 0.22f);
            if (rawX >= left + edgeMargin && rawX <= left + w - edgeMargin) {
                matchedItem = candidate;
                matchedKey = key;
                break;
            }
        }

        if (matchedItem == null || matchedKey == null) {
            clearFolderHoverState();
            return;
        }

        if (!matchedKey.equals(hoverFolderTargetKey)) {
            clearFolderHoverState();
            hoverFolderTargetKey = matchedKey;
            hoverFolderTargetItem = matchedItem;
            hoverRingActive = false;
            mainHandler.postDelayed(hoverFolderRunnable, FOLDER_HOVER_DWELL_MS);
        }
    }

    private void clearFolderHoverState() {
        mainHandler.removeCallbacks(hoverFolderRunnable);
        boolean hadVisual = hoverRingActive || hoverFolderTargetKey != null;
        hoverFolderTargetKey = null;
        hoverFolderTargetItem = null;
        hoverRingActive = false;
        if (hadVisual) {
            updateGridHoverVisuals();
        }
    }

    private void updateGridHoverVisuals() {
        if (sessionsGrid == null) return;
        int count = sessionsGrid.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = sessionsGrid.getChildAt(i);
            if (child == null || !(child.getTag() instanceof SessionGridViewHolder)) continue;
            SessionGridViewHolder holder = (SessionGridViewHolder) child.getTag();
            if (holder.boundItem == null) continue;
            String key = holder.boundItem.stableKey();

            boolean isSource = (draggingHomeItem != null && key.equals(draggingHomeItemKey));
            holder.cell.setAlpha(isSource ? 0.25f : 1.0f);

            boolean showRing = (draggingHomeItem != null && hoverRingActive && key.equals(hoverFolderTargetKey));
            holder.folderRing.setVisibility(showRing ? View.VISIBLE : View.GONE);
            if (showRing) {
                SpringAnimator.animateScale(holder.iconFrame, 1.07f, 440f, 0.70f);
            } else if (Math.abs(holder.iconFrame.getScaleX() - 1f) > 0.005f) {
                SpringAnimator.animateScale(holder.iconFrame, 1.0f, 380f, 0.80f);
            }
        }
    }

    private void finishHomeItemDrag(float rawX, float rawY) {
        HomeGridItem dragged = draggingHomeItem;
        if (dragged == null) return;

        float fx = rawX + dragGhostOffsetX;
        float fy = rawY + dragGhostOffsetY;
        int topTarget = hitTestTopDropBar(fx, fy);
        HomeGridItem folderTarget = hoverRingActive ? hoverFolderTargetItem : null;

        dismissDragOverlaysSmoothly();

        // 1. Top Bar: Live Card toggle
        if (topTarget == TOP_DROP_EXPAND) {
            if (dragged.type == HomeGridItem.TYPE_SESSION && dragged.session != null) {
                boolean nowExpanded = toggleExpandedSessionWithPrune(dragged.session.uniqueKey());
                Haptics.approve(this);
                renderLiveCards(true);
                rebuildHomeItems();
                showToast(nowExpanded
                        ? ("Live card active: " + dragged.session.cleanTitle())
                        : ("Collapsed " + dragged.session.cleanTitle()), false);
            }
            return;
        }

        // 2. Top Bar: Unpin / Remove / Dissolve / Cancel
        if (topTarget == TOP_DROP_REMOVE) {
            if (dragged.type == HomeGridItem.TYPE_APP && dragged.app != null) {
                if (BridgePrefs.isPinnedHomePackage(this, dragged.app.packageName)) {
                    BridgePrefs.togglePinnedHomePackage(this, dragged.app.packageName);
                }
                Haptics.tick(this);
                rebuildPinnedHomeApps();
                showToast("Unpinned " + dragged.app.label, false);
            } else if (dragged.type == HomeGridItem.TYPE_WEB_APP && dragged.webApp != null) {
                BridgePrefs.removeWebApp(this, dragged.webApp.id);
                Haptics.tick(this);
                rebuildHomeItems();
                showToast("Removed " + dragged.webApp.title, false);
            } else if (dragged.type == HomeGridItem.TYPE_APP_PAIR && dragged.appPair != null) {
                BridgePrefs.removeAppPair(this, dragged.appPair.id);
                Haptics.tick(this);
                rebuildHomeItems();
                showToast("Removed " + dragged.appPair.title, false);
            } else if (dragged.type == HomeGridItem.TYPE_FOLDER && dragged.folderName != null) {
                if (BridgePrefs.dissolveFolder(this, dragged.folderName)) {
                    Haptics.tick(this);
                    rebuildHomeItems();
                    showToast("Dissolved " + dragged.folderName, false);
                }
            } else {
                Haptics.tick(this);
            }
            return;
        }

        // 3. Drop onto hovered icon/folder -> Add to folder or auto-create frosted folder
        if (folderTarget != null && dragged.type != HomeGridItem.TYPE_FOLDER) {
            String draggedKey = dragged.itemPayloadKey();
            if (folderTarget.type == HomeGridItem.TYPE_FOLDER && folderTarget.folderName != null) {
                if (draggedKey != null && BridgePrefs.addToFolder(this, folderTarget.folderName, draggedKey)) {
                    Haptics.approve(this);
                    rebuildHomeItems();
                    showToast("Added " + dragged.displayLabel() + " → " + folderTarget.folderName, false);
                }
                return;
            }
            String targetKey = folderTarget.itemPayloadKey();
            if (draggedKey != null && targetKey != null && !draggedKey.equals(targetKey)) {
                String newFolder = suggestFolderName(dragged, folderTarget);
                BridgePrefs.addToFolder(this, newFolder, targetKey);
                BridgePrefs.addToFolder(this, newFolder, draggedKey);
                Haptics.approve(this);
                rebuildHomeItems();
                showToast("Created folder " + newFolder, false);
                return;
            }
        }

        // 4. Drop near/between slots -> Reorder sessions or pinned apps
        tryReorderHomeItemOnDrop(dragged, fx, fy);
    }

    private void tryReorderHomeItemOnDrop(HomeGridItem dragged, float rawX, float rawY) {
        if (dragged == null || sessionsGrid == null) return;
        int first = sessionsGrid.getFirstVisiblePosition();
        int count = sessionsGrid.getChildCount();
        HomeGridItem targetItem = null;
        boolean dropAfter = false;
        int slop = dp(14);

        for (int i = 0; i < count; i++) {
            int pos = first + i;
            if (pos < 0 || pos >= homeItems.size()) continue;
            HomeGridItem candidate = homeItems.get(pos);
            if (candidate.type != dragged.type) continue;
            if (candidate.stableKey().equals(dragged.stableKey())) continue;

            View child = sessionsGrid.getChildAt(i);
            if (child == null) continue;
            child.getLocationOnScreen(tmpScreenLoc);
            int left = tmpScreenLoc[0];
            int top = tmpScreenLoc[1];
            int right = left + child.getWidth();
            int bottom = top + child.getHeight();
            if (rawX >= left - slop && rawX <= right + slop
                    && rawY >= top - slop && rawY <= bottom + slop) {
                targetItem = candidate;
                dropAfter = rawX >= ((left + right) * 0.5f);
                break;
            }
        }

        if (targetItem == null) return;

        if (dragged.type == HomeGridItem.TYPE_SESSION
                && dragged.session != null && targetItem.session != null) {
            List<String> keys = currentTopLevelSessionKeys();
            String draggedKey = dragged.session.uniqueKey();
            String targetKey = targetItem.session.uniqueKey();
            int oldIdx = keys.indexOf(draggedKey);
            if (oldIdx < 0) return;
            List<String> reordered = new ArrayList<>(keys);
            reordered.remove(oldIdx);
            int targetIdx = reordered.indexOf(targetKey);
            if (targetIdx < 0) return;
            int insertIdx = Math.max(0, Math.min(reordered.size(), dropAfter ? (targetIdx + 1) : targetIdx));
            reordered.add(insertIdx, draggedKey);
            if (!reordered.equals(keys)) {
                BridgePrefs.saveSessionOrder(this, reordered);
                Haptics.tick(this);
                rebuildHomeItems();
            }
        } else if (dragged.type == HomeGridItem.TYPE_APP
                && dragged.app != null && targetItem.app != null) {
            List<String> pkgs = BridgePrefs.getPinnedHomePackages(this);
            String draggedPkg = dragged.app.packageName;
            String targetPkg = targetItem.app.packageName;
            int oldIdx = pkgs.indexOf(draggedPkg);
            if (oldIdx < 0) return;
            List<String> reordered = new ArrayList<>(pkgs);
            reordered.remove(oldIdx);
            int targetIdx = reordered.indexOf(targetPkg);
            if (targetIdx < 0) return;
            int insertIdx = Math.max(0, Math.min(reordered.size(), dropAfter ? (targetIdx + 1) : targetIdx));
            reordered.add(insertIdx, draggedPkg);
            if (!reordered.equals(pkgs)) {
                BridgePrefs.savePinnedHomePackages(this, reordered);
                Haptics.tick(this);
                rebuildPinnedHomeApps();
            }
        }
    }

    private void dismissDragOverlaysSmoothly() {
        mainHandler.removeCallbacks(hoverFolderRunnable);
        draggingHomeItem = null;
        draggingHomeItemKey = null;
        dragPendingItem = null;
        dragPendingAnchorView = null;
        hoveredTopTarget = TOP_DROP_NONE;
        hoverFolderTargetKey = null;
        hoverFolderTargetItem = null;
        hoverRingActive = false;

        updateGridHoverVisuals();

        if (dragGhost != null && dragGhost.getVisibility() == View.VISIBLE) {
            SpringAnimator.cancel(dragGhost);
            dragGhost.animate().cancel();
            dragGhost.animate()
                    .alpha(0f)
                    .scaleX(0.86f)
                    .scaleY(0.86f)
                    .setDuration(120L)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            if (draggingHomeItem == null) {
                                dragGhost.setVisibility(View.GONE);
                                dragGhost.removeAllViews();
                                dragGhost.setAlpha(1f);
                                dragGhost.setScaleX(1f);
                                dragGhost.setScaleY(1f);
                            }
                        }
                    })
                    .start();
        }

        if (dragDropBar != null && dragDropBar.getVisibility() == View.VISIBLE) {
            SpringAnimator.cancel(dragDropBar);
            dragDropBar.animate().cancel();
            dragDropBar.animate().alpha(0f).setDuration(130L).start();
            SpringAnimator.animateTranslationY(dragDropBar, -dp(76), 0f, 360f, 0.88f, new Runnable() {
                @Override
                public void run() {
                    if (draggingHomeItem == null) {
                        dragDropBar.setVisibility(View.GONE);
                        dragDropBar.setTranslationY(0f);
                        dragDropBar.setAlpha(1f);
                        resetTopDropTargetStyles();
                    }
                }
            });
        }
    }

    private void cancelHomeItemDrag() {
        mainHandler.removeCallbacks(hoverFolderRunnable);
        if (dragPendingAnchorView != null) {
            SpringAnimator.cancel(dragPendingAnchorView);
            dragPendingAnchorView.setScaleX(1f);
            dragPendingAnchorView.setScaleY(1f);
        }
        dragPendingItem = null;
        dragPendingAnchorView = null;
        draggingHomeItem = null;
        draggingHomeItemKey = null;
        hoveredTopTarget = TOP_DROP_NONE;
        hoverFolderTargetKey = null;
        hoverFolderTargetItem = null;
        hoverRingActive = false;

        if (dragGhost != null) {
            SpringAnimator.cancel(dragGhost);
            dragGhost.animate().cancel();
            dragGhost.setVisibility(View.GONE);
            dragGhost.removeAllViews();
            dragGhost.setAlpha(1f);
            dragGhost.setScaleX(1f);
            dragGhost.setScaleY(1f);
            dragGhost.setTranslationX(0f);
            dragGhost.setTranslationY(0f);
        }
        if (dragDropBar != null) {
            SpringAnimator.cancel(dragDropBar);
            dragDropBar.animate().cancel();
            dragDropBar.setVisibility(View.GONE);
            dragDropBar.setTranslationY(0f);
            dragDropBar.setAlpha(1f);
            resetTopDropTargetStyles();
        }
        updateGridHoverVisuals();
    }

    private String suggestFolderName(HomeGridItem a, HomeGridItem b) {
        String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
        String candidate = null;

        if (a != null && b != null
                && a.type == HomeGridItem.TYPE_SESSION && a.session != null
                && b.type == HomeGridItem.TYPE_SESSION && b.session != null) {
            String shared = extractSharedProjectToken(a.session.cleanTitle(), b.session.cleanTitle());
            if (shared != null) {
                candidate = shared;
            } else {
                String hostA = a.session.resolvedHostName(baseUrl);
                String hostB = b.session.resolvedHostName(baseUrl);
                if (!hostA.isEmpty() && hostA.equalsIgnoreCase(hostB)) {
                    candidate = formatFolderHostTitle(hostA);
                }
            }
        } else if (a != null && a.type == HomeGridItem.TYPE_SESSION && a.session != null) {
            String host = a.session.resolvedHostName(baseUrl);
            if (!host.isEmpty()) candidate = formatFolderHostTitle(host);
        } else if (b != null && b.type == HomeGridItem.TYPE_SESSION && b.session != null) {
            String host = b.session.resolvedHostName(baseUrl);
            if (!host.isEmpty()) candidate = formatFolderHostTitle(host);
        }

        if (candidate == null || candidate.trim().isEmpty()) {
            candidate = "Workspace";
        }

        Set<String> existing = new HashSet<>(BridgePrefs.getFolderNames(this));
        if (!existing.contains(candidate)) {
            return candidate;
        }
        for (int n = 2; n <= 99; n++) {
            String numbered = candidate + " " + n;
            if (!existing.contains(numbered)) {
                return numbered;
            }
        }
        return candidate + " " + (System.currentTimeMillis() % 1000);
    }

    private String extractSharedProjectToken(String titleA, String titleB) {
        if (titleA == null || titleB == null) return null;
        String[] tokensA = titleA.trim().split("[\\s/:|]+");
        String[] tokensB = titleB.trim().split("[\\s/:|]+");
        for (String ta : tokensA) {
            String cleanA = ta.trim();
            if (cleanA.length() < 3) continue;
            String lowerA = cleanA.toLowerCase(Locale.US);
            if ("rex".equals(lowerA) || "shell".equals(lowerA) || "session".equals(lowerA)
                    || "bash".equals(lowerA) || "zsh".equals(lowerA) || "fish".equals(lowerA)) {
                continue;
            }
            for (String tb : tokensB) {
                if (cleanA.equalsIgnoreCase(tb.trim())) {
                    return cleanA;
                }
            }
        }
        return null;
    }

    private String formatFolderHostTitle(String resolvedHost) {
        if (resolvedHost == null || resolvedHost.trim().isEmpty()) return "Workspace";
        String lower = resolvedHost.trim().toLowerCase(Locale.US);
        if ("workstation".equals(lower)) return "Desktop";
        if ("britton-air".equals(lower)) return "Air";
        if ("instantfill-vm".equals(lower)) return "InstantFill";
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private boolean isPointInsideView(View v, float rawX, float rawY) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX <= loc[0] + v.getWidth()
                && rawY >= loc[1] && rawY <= loc[1] + v.getHeight();
    }

    private boolean isPointInsideScrollableHView(View childInsideHScroll, float rawX, float rawY) {
        if (childInsideHScroll == null) return false;
        View parent = (childInsideHScroll.getParent() instanceof View)
                ? (View) childInsideHScroll.getParent() : childInsideHScroll;
        if (!isPointInsideView(parent, rawX, rawY)) return false;
        return parent instanceof HorizontalScrollView && parent.canScrollHorizontally(-1);
    }

    private int screenWidthPx() {
        int w = rootLayout.getWidth();
        return w > 0 ? w : getResources().getDisplayMetrics().widthPixels;
    }

    private int screenHeightPx() {
        int h = rootLayout.getHeight();
        return h > 0 ? h : getResources().getDisplayMetrics().heightPixels;
    }

    private void beginInteractiveDrag(int mode, MotionEvent currentEv) {
        dragMode = mode;
        transitionGen++;

        // Cancel any pressed child view cleanly so icons spring back and never misfire clicks
        MotionEvent cancel = MotionEvent.obtain(currentEv);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();

        int w = screenWidthPx();
        int h = screenHeightPx();

        switch (mode) {
            case DRAG_OPEN_FLEET:
                renderFleetPage(currentSnapshot);
                SpringAnimator.cancel(fleetPage);
                SpringAnimator.cancel(homeCanvas);
                fleetPage.animate().cancel();
                homeCanvas.animate().cancel();
                fleetPage.setScaleX(1f);
                fleetPage.setScaleY(1f);
                fleetPage.setAlpha(1f);
                fleetPage.setTranslationX(w);
                fleetPage.setVisibility(View.VISIBLE);
                break;

            case DRAG_CLOSE_FLEET:
                SpringAnimator.cancel(fleetPage);
                SpringAnimator.cancel(homeCanvas);
                fleetPage.animate().cancel();
                homeCanvas.animate().cancel();
                break;

            case DRAG_OPEN_DRAWER:
                drawerSearch.setText("");
                drawerSearchResultsScroll.setVisibility(View.GONE);
                drawerBrowseChrome.setVisibility(View.VISIBLE);
                drawerAppsFrame.setVisibility(View.VISIBLE);
                drawerScrubBubble.setVisibility(View.GONE);
                rebuildDrawerBrowseUi();
                SpringAnimator.cancel(drawerOverlay);
                SpringAnimator.cancel(homeCanvas);
                drawerOverlay.animate().cancel();
                homeCanvas.animate().cancel();
                resetDrawerTransform();
                drawerOverlay.setTranslationY(h);
                drawerOverlay.setAlpha(0.25f);
                drawerOverlay.setVisibility(View.VISIBLE);
                break;

            case DRAG_OPEN_SPOTLIGHT:
                drawerSearch.setText("");
                drawerSearchResultsScroll.setVisibility(View.GONE);
                drawerBrowseChrome.setVisibility(View.VISIBLE);
                drawerAppsFrame.setVisibility(View.VISIBLE);
                drawerScrubBubble.setVisibility(View.GONE);
                rebuildDrawerBrowseUi();
                SpringAnimator.cancel(drawerOverlay);
                SpringAnimator.cancel(homeCanvas);
                drawerOverlay.animate().cancel();
                homeCanvas.animate().cancel();
                resetDrawerTransform();
                drawerOverlay.setTranslationY(-dp(48));
                drawerOverlay.setAlpha(0f);
                drawerOverlay.setVisibility(View.VISIBLE);
                break;

            case DRAG_CLOSE_DRAWER:
                hideKeyboard(drawerSearch);
                SpringAnimator.cancel(drawerOverlay);
                SpringAnimator.cancel(homeCanvas);
                drawerOverlay.animate().cancel();
                homeCanvas.animate().cancel();
                break;

            default:
                break;
        }
    }

    private void updateInteractiveDrag(float dx, float dy) {
        int w = screenWidthPx();
        int h = screenHeightPx();

        switch (dragMode) {
            case DRAG_OPEN_FLEET: {
                float tx = Math.max(0f, Math.min(w, w + dx));
                float progress = 1f - (tx / Math.max(1f, w));
                fleetPage.setTranslationX(tx);
                homeCanvas.setTranslationX(-dp(48) * progress);
                homeCanvas.setAlpha(1f - (0.65f * progress));
                break;
            }
            case DRAG_CLOSE_FLEET: {
                float tx = Math.max(0f, Math.min(w, dx));
                float progress = tx / Math.max(1f, w);
                fleetPage.setTranslationX(tx);
                homeCanvas.setTranslationX(-dp(48) * (1f - progress));
                homeCanvas.setAlpha(0.35f + (0.65f * progress));
                break;
            }
            case DRAG_OPEN_DRAWER: {
                float ty = Math.max(0f, Math.min(h, h + dy));
                float progress = 1f - (ty / Math.max(1f, h));
                drawerOverlay.setTranslationY(ty);
                drawerOverlay.setAlpha(Math.min(1f, 0.25f + (0.85f * progress)));
                float bgScale = 1f - (0.04f * progress);
                homeCanvas.setScaleX(bgScale);
                homeCanvas.setScaleY(bgScale);
                break;
            }
            case DRAG_OPEN_SPOTLIGHT: {
                float span = Math.max(dp(160), h * 0.30f);
                float progress = Math.max(0f, Math.min(1f, dy / span));
                drawerOverlay.setTranslationY(-dp(48) * (1f - progress));
                drawerOverlay.setAlpha(progress);
                break;
            }
            case DRAG_CLOSE_DRAWER: {
                float ty = Math.max(0f, Math.min(h, dy));
                float progress = ty / Math.max(1f, h);
                drawerOverlay.setTranslationY(ty);
                drawerOverlay.setAlpha(Math.max(0.20f, 1f - (0.65f * progress)));
                float bgScale = 0.96f + (0.04f * progress);
                homeCanvas.setScaleX(bgScale);
                homeCanvas.setScaleY(bgScale);
                break;
            }
            default:
                break;
        }
    }

    private void finishInteractiveDrag(float dx, float dy, float vx, float vy, boolean cancelled) {
        int w = screenWidthPx();
        int h = screenHeightPx();
        final int gen = ++transitionGen;

        switch (dragMode) {
            case DRAG_OPEN_FLEET: {
                float tx = fleetPage.getTranslationX();
                boolean commit = !cancelled && (tx < w * 0.72f || vx < -dp(360));
                if (commit) {
                    Haptics.tick(this);
                    SpringAnimator.animateTranslationX(fleetPage, 0f, vx, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    SpringAnimator.animateTranslationX(homeCanvas, -dp(48), vx * 0.15f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    homeCanvas.animate().alpha(0.35f).setDuration(180L).start();
                } else {
                    SpringAnimator.animateTranslationX(fleetPage, w, vx, 360f, 0.88f, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                hideFleetPageReset();
                            }
                        }
                    });
                    SpringAnimator.animateTranslationX(homeCanvas, 0f, 0f, 360f, 0.88f, null);
                    homeCanvas.animate().alpha(1f).setDuration(150L).start();
                }
                break;
            }
            case DRAG_CLOSE_FLEET: {
                float tx = fleetPage.getTranslationX();
                boolean commit = !cancelled && (tx > w * 0.24f || vx > dp(360));
                if (commit) {
                    Haptics.tick(this);
                    SpringAnimator.animateTranslationX(fleetPage, w, vx, 360f, 0.88f, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                hideFleetPageReset();
                            }
                        }
                    });
                    SpringAnimator.animateTranslationX(homeCanvas, 0f, vx * 0.15f, 360f, 0.88f, null);
                    homeCanvas.animate().alpha(1f).setDuration(160L).start();
                } else {
                    SpringAnimator.animateTranslationX(fleetPage, 0f, vx, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    SpringAnimator.animateTranslationX(homeCanvas, -dp(48), 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    homeCanvas.animate().alpha(0.35f).setDuration(150L).start();
                }
                break;
            }
            case DRAG_OPEN_DRAWER: {
                float ty = drawerOverlay.getTranslationY();
                boolean commit = !cancelled && (ty < h * 0.76f || vy < -dp(400));
                if (commit) {
                    Haptics.tick(this);
                    drawerOverlay.animate().alpha(1f).setDuration(120L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, 0f, vy, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    SpringAnimator.animateScale(homeCanvas, 0.96f, SPRING_STIFFNESS, 0.88f);
                } else {
                    drawerOverlay.animate().alpha(0f).setDuration(140L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, h, vy, 360f, 0.88f, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                hideDrawerReset();
                            }
                        }
                    });
                    SpringAnimator.animateScale(homeCanvas, 1f, 360f, 0.88f);
                }
                break;
            }
            case DRAG_OPEN_SPOTLIGHT: {
                boolean commit = !cancelled && (dy > dp(52) || vy > dp(360));
                if (commit) {
                    Haptics.tick(this);
                    drawerOverlay.animate().alpha(1f).setDuration(140L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, 0f, vy, SPRING_STIFFNESS, SPRING_DAMPING, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                focusSearchInput();
                            }
                        }
                    });
                } else {
                    drawerOverlay.animate().alpha(0f).setDuration(120L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, -dp(48), vy, 360f, 0.88f, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                hideDrawerReset();
                            }
                        }
                    });
                }
                break;
            }
            case DRAG_CLOSE_DRAWER: {
                float ty = drawerOverlay.getTranslationY();
                boolean commit = !cancelled && (ty > h * 0.22f || vy > dp(400));
                if (commit) {
                    Haptics.tick(this);
                    drawerOverlay.animate().alpha(0f).setDuration(150L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, h, vy, 360f, 0.88f, new Runnable() {
                        @Override
                        public void run() {
                            if (gen == transitionGen) {
                                hideDrawerReset();
                            }
                        }
                    });
                    SpringAnimator.animateScale(homeCanvas, 1f, 360f, 0.88f);
                } else {
                    drawerOverlay.animate().alpha(1f).setDuration(120L).start();
                    SpringAnimator.animateTranslationY(drawerOverlay, 0f, vy, SPRING_STIFFNESS, SPRING_DAMPING, null);
                    SpringAnimator.animateScale(homeCanvas, 0.96f, SPRING_STIFFNESS, 0.88f);
                }
                break;
            }
            default:
                break;
        }
    }

    private void buildDrawerTools() {
        drawerToolsRow.removeAllViews();
        drawerToolsRow.addView(makeToolPill("+ New session", OPXY_ORANGE, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                showSpawnSheet();
            }
        }));
        drawerToolsRow.addView(makeToolPill("Fleet", OPXY_INK, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                openFleetPage();
            }
        }));
        drawerToolsRow.addView(makeToolPill("Clipboard", OPXY_INK, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                showClipboardMenu();
            }
        }));
        drawerToolsRow.addView(makeToolPill("Port mesh", OPXY_INK, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                showPortsSheet();
            }
        }));
        drawerToolsRow.addView(makeToolPill("Disown", OPXY_SECONDARY, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.beam(LauncherActivity.this);
                FleetClient.disownAllAsync(LauncherActivity.this);
                closeDrawer();
                showToast("Disowned desktop tiles", false);
            }
        }));
        drawerToolsRow.addView(makeToolPill("Settings", OPXY_SECONDARY, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                startActivity(new Intent(LauncherActivity.this, MainActivity.class));
            }
        }));
    }

    private void buildFleetActions() {
        fleetActionsRow.removeAllViews();
        fleetActionsRow.addView(makeToolPill("+ New session", OPXY_ORANGE, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                showSpawnSheet();
            }
        }));
        fleetActionsRow.addView(makeToolPill("Clipboard", OPXY_INK, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                showClipboardMenu();
            }
        }));
        fleetActionsRow.addView(makeToolPill("Disown", OPXY_SECONDARY, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.beam(LauncherActivity.this);
                FleetClient.disownAllAsync(LauncherActivity.this);
                showToast("Disowned desktop tiles", false);
            }
        }));
        fleetActionsRow.addView(makeToolPill("Sync", OPXY_INK, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                fetchOnceAsync();
                showToast("Syncing fleet…", false);
            }
        }));
        fleetActionsRow.addView(makeToolPill("Settings", OPXY_SECONDARY, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                startActivity(new Intent(LauncherActivity.this, MainActivity.class));
            }
        }));
    }

    private TextView makeToolPill(String label, int tintColor, boolean primaryFill, View.OnClickListener click) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(primaryFill ? OPXY_INVERSE : tintColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setBackground(primaryFill
                ? teRippleRect(tintColor, 0, 18f)
                : teRippleRect(OPXY_SURFACE, 0, 18f));
        tv.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        tv.setLayoutParams(lp);
        SpringAnimator.attachPressSpring(tv, 0.94f);
        tv.setOnClickListener(click);
        return tv;
    }

    // -------------------------------------------------------------------------
    // Calm 2-Page Transitions (Page 0 Home <-> Page 1 Fleet Space) & Drawer
    // -------------------------------------------------------------------------

    private void openFleetPage() {
        if (fleetPage.getVisibility() == View.VISIBLE) return;
        transitionGen++;
        Haptics.tick(this);
        renderFleetPage(currentSnapshot);
        int w = screenWidthPx();

        fleetPage.animate().cancel();
        homeCanvas.animate().cancel();
        fleetPage.setScaleX(1f);
        fleetPage.setScaleY(1f);
        fleetPage.setAlpha(1f);
        fleetPage.setTranslationX(w);
        fleetPage.setVisibility(View.VISIBLE);

        SpringAnimator.animateTranslationX(fleetPage, 0f, -dp(240), SPRING_STIFFNESS, SPRING_DAMPING, null);
        SpringAnimator.animateTranslationX(homeCanvas, -dp(48), 0f, SPRING_STIFFNESS, SPRING_DAMPING, null);
        homeCanvas.animate().alpha(0.35f).setDuration(200L).start();
    }

    private void closeFleetPage() {
        if (fleetPage.getVisibility() != View.VISIBLE) return;
        final int gen = ++transitionGen;
        int w = screenWidthPx();

        fleetPage.animate().cancel();
        homeCanvas.animate().cancel();
        homeCanvas.animate().alpha(1f).setDuration(180L).start();
        SpringAnimator.animateTranslationX(homeCanvas, 0f, 0f, 360f, 0.88f, null);
        SpringAnimator.animateTranslationX(fleetPage, w, dp(220), 360f, 0.88f, new Runnable() {
            @Override
            public void run() {
                if (gen == transitionGen) {
                    hideFleetPageReset();
                }
            }
        });
    }

    private void hideFleetPageReset() {
        fleetPage.setVisibility(View.GONE);
        fleetPage.setTranslationX(0f);
        fleetPage.setAlpha(1f);
        fleetPage.setScaleX(1f);
        fleetPage.setScaleY(1f);
        homeCanvas.setTranslationX(0f);
        homeCanvas.setAlpha(1f);
    }

    private void openDrawer(final boolean focusSearch) {
        if (drawerOverlay.getVisibility() == View.VISIBLE) {
            if (focusSearch) focusSearchInput();
            return;
        }
        final int gen = ++transitionGen;
        Haptics.tick(this);
        drawerSearch.setText("");
        drawerSearchResultsScroll.setVisibility(View.GONE);
        drawerBrowseChrome.setVisibility(View.VISIBLE);
        drawerAppsFrame.setVisibility(View.VISIBLE);
        drawerScrubBubble.setVisibility(View.GONE);
        rebuildDrawerBrowseUi();
        resetDrawerTransform();
        drawerOverlay.setVisibility(View.VISIBLE);
        drawerOverlay.setAlpha(0f);
        drawerOverlay.setTranslationY(focusSearch ? -dp(40) : dp(120));
        drawerOverlay.animate().alpha(1f).setDuration(160L).start();
        SpringAnimator.animateScale(homeCanvas, 0.96f, SPRING_STIFFNESS, 0.88f);
        SpringAnimator.animateTranslationY(drawerOverlay, 0f, focusSearch ? dp(160) : -dp(260),
                SPRING_STIFFNESS, SPRING_DAMPING, new Runnable() {
                    @Override
                    public void run() {
                        if (gen == transitionGen && focusSearch) {
                            focusSearchInput();
                        }
                    }
                });
    }

    private void focusSearchInput() {
        drawerSearch.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(drawerSearch, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void closeDrawer() {
        if (drawerOverlay.getVisibility() != View.VISIBLE) return;
        final int gen = ++transitionGen;
        hideKeyboard(drawerSearch);
        drawerOverlay.animate().alpha(0f).setDuration(160L).start();
        SpringAnimator.animateScale(homeCanvas, 1f, 360f, 0.88f);
        SpringAnimator.animateTranslationY(drawerOverlay, dp(110), dp(200), 360f, 0.88f, new Runnable() {
            @Override
            public void run() {
                if (gen == transitionGen) {
                    hideDrawerReset();
                }
            }
        });
    }

    private void hideDrawerReset() {
        drawerOverlay.setVisibility(View.GONE);
        resetDrawerTransform();
        homeCanvas.setScaleX(1f);
        homeCanvas.setScaleY(1f);
    }

    private void resetDrawerTransform() {
        drawerOverlay.setAlpha(1f);
        drawerOverlay.setTranslationY(0f);
        drawerOverlay.setScaleX(1f);
        drawerOverlay.setScaleY(1f);
    }

    private void updateDateHeader() {
        dateView.setText(new SimpleDateFormat("EEE, MMM d", Locale.US).format(new Date()));
    }

    private void startPulseAnimation(View dot) {
        if (dot == null) return;
        AlphaAnimation pulse = new AlphaAnimation(1.0f, 0.30f);
        pulse.setDuration(1500L);
        pulse.setRepeatMode(Animation.REVERSE);
        pulse.setRepeatCount(Animation.INFINITE);
        dot.startAnimation(pulse);
    }

    private void startLiveSync() {
        stopLiveSync();
        fetchOnceAsync();
        sseRunning.set(true);
        sseThread = new Thread(new Runnable() {
            @Override
            public void run() {
                while (sseRunning.get()) {
                    boolean ok = FleetClient.streamEventsOnce(LauncherActivity.this,
                            new FleetClient.SseListener() {
                                @Override
                                public void onSnapshot(final FleetModels.FleetSnapshot snapshot) {
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            sseConnected = true;
                                            currentSnapshot = snapshot;
                                            renderSnapshot(snapshot, false);
                                        }
                                    });
                                }

                                @Override
                                public void onContinuity(final JSONObject continuityJson, final String sourceBaseUrl) {
                                    if (continuityJson == null) return;
                                    String base = (sourceBaseUrl != null && !sourceBaseUrl.isEmpty())
                                            ? sourceBaseUrl
                                            : BridgePrefs.getActiveUrl(LauncherActivity.this);
                                    ContinuityClient.ContinuityState parsed =
                                            ContinuityClient.parseStateJson(continuityJson, base);
                                    if (parsed != null) {
                                        ContinuityClient.updateCachedState(parsed);
                                        mainHandler.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                onContinuityStateUpdated();
                                            }
                                        });
                                    }
                                }

                                @Override
                                public void onTheme(final FleetModels.ThemeState theme) {
                                    if (theme == null) return;
                                    mainHandler.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (isFinishing() || isDestroyed()) return;
                                            ThemePackRegistry.Pack latest = ThemePackRegistry.resolve(
                                                    BridgePrefs.getThemePack(LauncherActivity.this));
                                            if (activeThemePack == null || !activeThemePack.id.equals(latest.id)) {
                                                applyThemePack(latest);
                                            }
                                        }
                                    });
                                }
                            }, sseRunning);
                    if (!sseRunning.get()) break;
                    if (!ok) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                sseConnected = false;
                                updateWhisper(currentSnapshot);
                            }
                        });
                    }
                    try {
                        Thread.sleep(ok ? 1200L : 4000L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
            }
        }, "RexHomeSSE");
        sseThread.setDaemon(true);
        sseThread.start();
    }

    private void stopLiveSync() {
        sseRunning.set(false);
        Thread t = sseThread;
        sseThread = null;
        if (t != null) t.interrupt();
    }

    private void fetchOnceAsync() {
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.FleetSnapshot snap = FleetClient.fetchStatus(LauncherActivity.this);
                if (snap != null) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            sseConnected = true;
                            currentSnapshot = snap;
                            renderSnapshot(snap, false);
                        }
                    });
                }
                final ContinuityClient.ContinuityState cState =
                        ContinuityClient.fetchState(LauncherActivity.this);
                if (cState != null) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            onContinuityStateUpdated();
                        }
                    });
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Apple-Style Handoff Continuity Pill (At-a-Glance Assist Chip)
    // -------------------------------------------------------------------------

    private static final class ContinuityHandoffMatch {
        final ContinuityClient.RemoteDevice device;
        final FleetModels.SessionInfo session;

        ContinuityHandoffMatch(ContinuityClient.RemoteDevice device, FleetModels.SessionInfo session) {
            this.device = device;
            this.session = session;
        }
    }

    private boolean isRemoteDesktopHost(FleetModels.SessionInfo s, String baseUrl) {
        if (s == null) return false;
        String slug = s.hostSlug(baseUrl);
        if ("bd".equalsIgnoreCase(slug) || "air".equalsIgnoreCase(slug)) {
            return true;
        }
        String resolved = s.resolvedHostName(baseUrl);
        return "workstation".equalsIgnoreCase(resolved)
                || "britton-air".equalsIgnoreCase(resolved);
    }

    private boolean isUrgentMediaPlaying() {
        if (currentGlance != null && currentGlance.media != null && currentGlance.media.playing) {
            return true;
        }
        try {
            BadgeNotificationListener.MediaState active = BadgeNotificationListener.getActiveMediaState();
            if (active != null && active.playing) {
                return true;
            }
        } catch (Throwable ignored) {
            // Safe fallback when notification access is disabled
        }
        return false;
    }

    private boolean remoteMatchesSessionHost(
            ContinuityClient.RemoteDevice d,
            FleetModels.SessionInfo s,
            String baseUrl) {
        if (d == null || s == null) return false;
        String resolved = s.resolvedHostName(baseUrl);
        String slug = s.hostSlug(baseUrl);
        String[] remoteHosts = new String[] { d.host, d.deviceId, d.deviceName };
        for (String rh : remoteHosts) {
            if (rh == null || rh.trim().isEmpty()) continue;
            String norm = rh.trim();
            if (norm.equalsIgnoreCase(s.host)
                    || (!s.hostId.isEmpty() && norm.equalsIgnoreCase(s.hostId))
                    || norm.equalsIgnoreCase(resolved)
                    || norm.equalsIgnoreCase(slug)) {
                return true;
            }
            String remoteSlug = FleetModels.canonicalHostSlug(norm, false, baseUrl);
            if (remoteSlug != null && remoteSlug.equalsIgnoreCase(slug)) {
                return true;
            }
        }
        return false;
    }

    private FleetModels.SessionInfo matchRemoteDeviceToSession(
            ContinuityClient.RemoteDevice d,
            FleetModels.FleetSnapshot snap) {
        if (d == null || snap == null || snap.sessions == null || snap.sessions.isEmpty()) {
            return null;
        }
        String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : "";

        if (!d.sessionId.isEmpty()) {
            FleetModels.SessionInfo idOnlyFallback = null;
            for (FleetModels.SessionInfo s : snap.sessions) {
                if (s == null || !d.sessionId.equals(s.id)) continue;
                if (remoteMatchesSessionHost(d, s, baseUrl)) {
                    return s;
                }
                if (idOnlyFallback == null) {
                    idOnlyFallback = s;
                }
            }
            if (idOnlyFallback != null) {
                return idOnlyFallback;
            }
        }

        // Secondary match when a desktop reports host + session title without explicit sessionId
        if (d.url.isEmpty() && !d.title.isEmpty()) {
            String targetTitle = d.title.trim();
            for (FleetModels.SessionInfo s : snap.sessions) {
                if (s == null) continue;
                if (!remoteMatchesSessionHost(d, s, baseUrl)) continue;
                if (targetTitle.equalsIgnoreCase(s.cleanTitle())
                        || targetTitle.equalsIgnoreCase(s.displayTitle())) {
                    return s;
                }
            }
        }
        return null;
    }

    private ContinuityHandoffMatch findLiveContinuityHandoff(FleetModels.FleetSnapshot snap) {
        if (snap == null || snap.sessions == null || snap.sessions.isEmpty()) {
            return null;
        }
        ContinuityClient.ContinuityState cState = ContinuityClient.getCachedState();
        if (cState == null || cState.devices == null || cState.devices.isEmpty()) {
            return null;
        }

        ContinuityHandoffMatch best = null;
        for (ContinuityClient.RemoteDevice d : cState.devices) {
            if (d == null || !d.isRemoteDesktop()) continue;
            if (!d.isFresh(CONTINUITY_HANDOFF_MAX_AGE_MS)) continue;
            if (d.sessionId.isEmpty() && (!d.url.isEmpty() || d.title.isEmpty())) continue;

            FleetModels.SessionInfo matched = matchRemoteDeviceToSession(d, snap);
            if (matched == null) continue;

            if (best == null
                    || d.updatedMs > best.device.updatedMs
                    || (d.updatedMs == best.device.updatedMs && d.active && !best.device.active)) {
                best = new ContinuityHandoffMatch(d, matched);
            }
        }
        return best;
    }

    private String shortHostForHandoff(FleetModels.SessionInfo s, String baseUrl) {
        if (s == null) return "desktop";
        String resolved = s.resolvedHostName(baseUrl);
        if (resolved != null && !resolved.trim().isEmpty()) {
            String lower = resolved.trim().toLowerCase(Locale.US);
            if ("workstation".equals(lower)) return "desktop";
            if ("britton-air".equals(lower) || "macbook-air".equals(lower)) return "air";
            if ("instantfill-vm".equals(lower)) return "instantfill";
            int dot = lower.indexOf('.');
            if (dot > 0) lower = lower.substring(0, dot);
            if (!lower.isEmpty()) return lower;
        }
        return s.hostSlug(baseUrl);
    }

    private void updateWhisper(FleetModels.FleetSnapshot snap) {
        activeContinuityHandoffKey = null;
        if (snap == null) {
            handoffSession = null;
            liveDotView.setBackground(teCircleLedDrawable(OPXY_MUTED));
            whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
            whisperView.setText("Connecting to fleet…");
            whisperView.setTextColor(OPXY_SECONDARY);
            return;
        }

        // Prioritize urgent blocked/attention desktop sessions first
        FleetModels.SessionInfo desktopBlocked = null;
        FleetModels.SessionInfo anyBlocked = null;
        FleetModels.SessionInfo desktopWorking = null;
        FleetModels.SessionInfo firstWorking = null;
        int blockedCount = 0;
        int workingCount = 0;

        for (FleetModels.SessionInfo s : snap.sessions) {
            boolean isDesktop = isRemoteDesktopHost(s, snap.activeBaseUrl);
            boolean isAttention = s.needsAttention() || SessionIconFactory.isBlockedStatus(s.status);
            if (isAttention) {
                blockedCount++;
                if (anyBlocked == null) anyBlocked = s;
                if (isDesktop && desktopBlocked == null) {
                    desktopBlocked = s;
                }
            }
            if (SessionIconFactory.isWorkingStatus(s.status)) {
                if (firstWorking == null) firstWorking = s;
                if (isDesktop && desktopWorking == null) desktopWorking = s;
                workingCount++;
            }
        }

        if (desktopBlocked != null) {
            handoffSession = desktopBlocked;
            String slug = desktopBlocked.hostSlug(snap.activeBaseUrl);
            liveDotView.setBackground(teCircleLedDrawable(OPXY_ORANGE));
            whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_ORANGE, 18f));
            whisperView.setTextColor(OPXY_INK);
            whisperView.setText("Needs attention · " + desktopBlocked.cleanTitle() + " · " + slug);
            return;
        }

        if (blockedCount > 0) {
            FleetModels.SessionInfo top = anyBlocked != null ? anyBlocked : snap.topBlockedOnly();
            handoffSession = top;
            liveDotView.setBackground(teCircleLedDrawable(OPXY_ORANGE));
            whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_ORANGE, 18f));
            whisperView.setTextColor(OPXY_INK);
            if (top != null) {
                String slug = top.hostSlug(snap.activeBaseUrl);
                whisperView.setText(blockedCount == 1
                        ? ("Needs attention · " + top.cleanTitle() + " · " + slug)
                        : (blockedCount + " need attention · " + top.cleanTitle()));
            } else {
                whisperView.setText(blockedCount + " need attention");
            }
            return;
        }

        // Live Continuity Handoff Pill (when no urgent blocked/media override is active)
        if (!isUrgentMediaPlaying()) {
            ContinuityHandoffMatch continuityMatch = findLiveContinuityHandoff(snap);
            if (continuityMatch != null && continuityMatch.session != null) {
                handoffSession = continuityMatch.session;
                activeContinuityHandoffKey = continuityMatch.session.uniqueKey();
                String handoffTitle = continuityMatch.session.cleanTitle();
                if (handoffTitle == null || handoffTitle.trim().isEmpty()) {
                    handoffTitle = continuityMatch.device.displayTitle();
                }
                String shortHost = shortHostForHandoff(continuityMatch.session, snap.activeBaseUrl);
                liveDotView.setBackground(teCircleLedDrawable(OPXY_ORANGE));
                whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
                whisperView.setTextColor(OPXY_INK);
                whisperView.setText("Continue · " + handoffTitle + " on " + shortHost);
                return;
            }
        }

        if (desktopWorking != null) {
            handoffSession = desktopWorking;
            String slug = desktopWorking.hostSlug(snap.activeBaseUrl);
            liveDotView.setBackground(teCircleLedDrawable(OPXY_GREEN));
            whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
            whisperView.setTextColor(OPXY_INK);
            whisperView.setText(workingCount > 1
                    ? (workingCount + " active · " + desktopWorking.cleanTitle())
                    : (desktopWorking.cleanTitle() + " · " + slug));
            return;
        }

        if (workingCount > 0 && firstWorking != null) {
            handoffSession = firstWorking;
            String slug = firstWorking.hostSlug(snap.activeBaseUrl);
            liveDotView.setBackground(teCircleLedDrawable(OPXY_GREEN));
            whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
            whisperView.setTextColor(OPXY_INK);
            whisperView.setText(workingCount == 1
                    ? (firstWorking.cleanTitle() + " · " + slug)
                    : (workingCount + " active · " + firstWorking.cleanTitle()));
            return;
        }

        handoffSession = snap.topAttentionSession();
        int reachableHosts = 0;
        for (FleetModels.HostInfo h : snap.hosts) {
            if (h.reachable) reachableHosts++;
        }
        liveDotView.setBackground(teCircleLedDrawable(sseConnected ? OPXY_GREEN : OPXY_OCHRE));
        whisperRow.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 18f));
        whisperView.setTextColor(OPXY_SECONDARY);
        whisperView.setText(sseConnected
                ? ("Fleet connected · " + reachableHosts + " hosts · " + snap.sessions.size() + " sessions")
                : (reachableHosts + " hosts · " + snap.sessions.size() + " sessions"));
    }

    // -------------------------------------------------------------------------
    // Smart At-a-Glance: Media Controls + Calendar + Desktop Clipboard + Alarm
    // -------------------------------------------------------------------------

    private void refreshAtAGlance() {
        AtAGlanceEngine.fetchAsync(this, new AtAGlanceEngine.Callback() {
            @Override
            public void onGlanceUpdated(AtAGlanceEngine.GlanceSnapshot snapshot) {
                if (isFinishing() || isDestroyed()) return;
                currentGlance = snapshot;
                renderAtAGlance(snapshot);
            }
        });
    }

    private void renderAtAGlance(final AtAGlanceEngine.GlanceSnapshot snap) {
        if (mediaControls == null || glanceSecondaryChip == null) return;

        // 1. Inline Compact Media Controls (GONE unless media != null)
        if (snap != null && snap.media != null) {
            mediaControls.setVisibility(View.VISIBLE);
            mediaPlayPauseBtn.setText(snap.media.playing ? "⏸" : "▶");
        } else {
            mediaControls.setVisibility(View.GONE);
        }

        // Keep whisperRow Handoff promotion synced with active media playback state
        if (currentSnapshot != null) {
            updateWhisper(currentSnapshot);
        }

        // 2. Secondary Quiet Pill (Universal Handoff / Desktop Clipboard URL / Calendar / Alarm)
        ContinuityClient.ContinuityState cState = ContinuityClient.getCachedState();
        final ContinuityClient.RemoteDevice remoteHandoff = cState != null
                ? cState.freshestRemoteHandoff(CONTINUITY_HANDOFF_MAX_AGE_MS)
                : null;
        boolean alreadyPromotedInWhisper = false;
        if (remoteHandoff != null && activeContinuityHandoffKey != null && currentSnapshot != null) {
            FleetModels.SessionInfo matched = matchRemoteDeviceToSession(remoteHandoff, currentSnapshot);
            if (matched != null && activeContinuityHandoffKey.equals(matched.uniqueKey())) {
                alreadyPromotedInWhisper = true;
            }
        }
        if (remoteHandoff != null && !alreadyPromotedInWhisper) {
            final String hTitle = remoteHandoff.displayTitle();
            final String hHost = remoteHandoff.displayHost();
            glanceSecondaryChip.setText("↗ " + hTitle + " · " + hHost);
            glanceSecondaryChip.setTextColor(OPXY_ORANGE);
            glanceSecondaryChip.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
            glanceSecondaryChip.setVisibility(View.VISIBLE);
            glanceSecondaryChip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    openRemoteHandoff(remoteHandoff, glanceSecondaryChip);
                }
            });
            return;
        }

        if (snap != null && snap.clipboardUrl != null && !snap.clipboardUrl.isEmpty()) {
            final String clipUrl = snap.clipboardUrl;
            glanceSecondaryChip.setText("↗ " + extractDomainTitle(clipUrl));
            glanceSecondaryChip.setTextColor(OPXY_INK);
            glanceSecondaryChip.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
            glanceSecondaryChip.setVisibility(View.VISIBLE);
            glanceSecondaryChip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    AtAGlanceEngine.dismissClipboardUrl(clipUrl);
                    WebAppWindowActivity.launch(
                            LauncherActivity.this, extractDomainTitle(clipUrl), clipUrl, glanceSecondaryChip);
                    refreshAtAGlance();
                }
            });
            return;
        }

        if (snap != null && snap.calendarTitle != null && !snap.calendarTitle.isEmpty()) {
            long diffMs = snap.calendarStartMs - System.currentTimeMillis();
            long mins = Math.round(diffMs / 60000.0);
            String rel;
            if (mins <= 1) {
                rel = " · now";
            } else if (mins < 60) {
                rel = " · in " + mins + "m";
            } else {
                long h = mins / 60;
                long rem = mins % 60;
                rel = rem > 0 ? (" · in " + h + "h " + rem + "m") : (" · in " + h + "h");
            }
            glanceSecondaryChip.setText(snap.calendarTitle + rel);
            glanceSecondaryChip.setTextColor(OPXY_INK);
            glanceSecondaryChip.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
            glanceSecondaryChip.setVisibility(View.VISIBLE);
            glanceSecondaryChip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    if (snap.calendarMeetingUrl != null && !snap.calendarMeetingUrl.isEmpty()) {
                        WebAppWindowActivity.launch(
                                LauncherActivity.this,
                                snap.calendarTitle,
                                snap.calendarMeetingUrl,
                                glanceSecondaryChip);
                        return;
                    }
                    try {
                        Uri eventUri = ContentUris.withAppendedId(
                                CalendarContract.Events.CONTENT_URI, snap.calendarEventId);
                        Intent calIntent = new Intent(Intent.ACTION_VIEW, eventUri);
                        calIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(calIntent);
                    } catch (Exception ignored) {
                        showToast("No calendar app", true);
                    }
                }
            });
            return;
        }

        if (snap != null && snap.nextAlarmMs > 0L) {
            String alarmTime = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(snap.nextAlarmMs));
            glanceSecondaryChip.setText("Alarm · " + alarmTime);
            glanceSecondaryChip.setTextColor(OPXY_SECONDARY);
            glanceSecondaryChip.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 16f));
            glanceSecondaryChip.setVisibility(View.VISIBLE);
            glanceSecondaryChip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    try {
                        Intent intent = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(intent);
                    } catch (Exception ignored) {
                        showToast("Alarm set for " + alarmTime, false);
                    }
                }
            });
            return;
        }

        glanceSecondaryChip.setVisibility(View.GONE);
        glanceSecondaryChip.setOnClickListener(null);
    }

    private void openRemoteHandoff(ContinuityClient.RemoteDevice remote, View anchorView) {
        if (remote == null) return;
        if (!remote.sessionId.isEmpty()) {
            String baseUrl = currentSnapshot != null && currentSnapshot.activeBaseUrl != null
                    ? currentSnapshot.activeBaseUrl
                    : BridgePrefs.getActiveUrl(this);
            FleetModels.SessionInfo matched = null;
            if (currentSnapshot != null) {
                for (FleetModels.SessionInfo s : currentSnapshot.sessions) {
                    if (s == null || !remote.sessionId.equals(s.id)) continue;
                    String resolved = s.resolvedHostName(baseUrl);
                    if (remote.host.isEmpty()
                            || remote.host.equalsIgnoreCase(s.host)
                            || remote.host.equalsIgnoreCase(resolved)) {
                        matched = s;
                        break;
                    }
                    if (matched == null) {
                        matched = s;
                    }
                }
            }
            if (matched != null) {
                SessionWindowActivity.launchFromView(this, matched, baseUrl, anchorView);
                return;
            }
            String targetHost = !remote.host.isEmpty() ? remote.host : remote.displayHost();
            FleetClient.disownAllAsync(this);
            Intent intent = new Intent(this, SessionWindowActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("rex://session/"
                    + Uri.encode(targetHost) + "/" + Uri.encode(remote.sessionId)));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_NEW_TASK);
            intent.putExtra(SessionWindowActivity.EXTRA_HOST, targetHost);
            intent.putExtra(SessionWindowActivity.EXTRA_SESSION_ID, remote.sessionId);
            intent.putExtra(SessionWindowActivity.EXTRA_TITLE, remote.displayTitle());
            intent.putExtra(SessionWindowActivity.EXTRA_RESOLVED_HOST, targetHost);
            intent.putExtra(SessionWindowActivity.EXTRA_BASE_URL, baseUrl);
            startActivity(intent);
            return;
        }
        if (remote.url.startsWith("http://") || remote.url.startsWith("https://")) {
            WebAppWindowActivity.launch(this, remote.displayTitle(), remote.url, anchorView);
        }
    }

    private String extractDomainTitle(String url) {
        if (url == null || url.trim().isEmpty()) return "Web App";
        try {
            Uri uri = Uri.parse(url.trim());
            String host = uri.getHost();
            if (host != null && !host.isEmpty()) {
                if (host.startsWith("www.")) host = host.substring(4);
                return host;
            }
        } catch (Exception ignored) {}
        return url.trim();
    }

    private String computeFingerprint(FleetModels.FleetSnapshot snap) {
        StringBuilder sb = new StringBuilder();
        sb.append(sseConnected).append('|').append(snap.kilnClaimsCount).append('|');
        for (FleetModels.HostInfo h : snap.hosts) {
            sb.append(h.name).append(':').append(h.reachable).append(':').append(h.sessionCount).append(',');
        }
        sb.append('|');
        for (FleetModels.KilnDecision d : snap.kilnDecisions) {
            sb.append(d.id).append(':').append(d.question).append(',');
        }
        sb.append('|');
        for (FleetModels.PortEntry p : snap.ports) {
            sb.append(p.host).append(':').append(p.port).append(':').append(p.process).append(',');
        }
        sb.append('#');
        RexSessionPool pool = RexSessionPool.getInstance(this);
        for (FleetModels.SessionInfo s : snap.sessions) {
            sb.append(s.uniqueKey()).append(':').append(s.status).append(':')
                    .append(s.displayTitle()).append(':').append(pool.isWarmLive(s.uniqueKey())).append(',');
        }
        return sb.toString();
    }

    private void extractSessionCommandHints(FleetModels.FleetSnapshot snap) {
        sessionCommandHints.clear();
        sessionRawCommands.clear();
        if (snap == null || snap.rawJson == null || snap.rawJson.trim().isEmpty()) {
            return;
        }
        try {
            JSONObject root = new JSONObject(snap.rawJson);
            JSONArray sessArr = root.optJSONArray("sessions");
            if (sessArr == null) return;
            for (int i = 0; i < sessArr.length(); i++) {
                JSONObject s = sessArr.optJSONObject(i);
                if (s == null) continue;
                String host = firstNonEmptyJsonStr(s, "host");
                String id = firstNonEmptyJsonStr(s, "id", "session_id");
                if (id.isEmpty()) continue;
                String key = host + "/" + id;

                StringBuilder rawBuf = new StringBuilder();
                String primaryHint = firstNonEmptyJsonStr(
                        s,
                        "foreground_process",
                        "current_command",
                        "program",
                        "command",
                        "cmd",
                        "process",
                        "agent",
                        "shell");
                appendRawToken(rawBuf, primaryHint);
                appendRawToken(rawBuf, firstNonEmptyJsonStr(s, "agent", "command", "cmd", "program", "title"));
                appendRawArray(rawBuf, s.optJSONArray("argv"));
                appendRawArray(rawBuf, s.optJSONArray("args"));

                JSONArray blocks = s.optJSONArray("blocks");
                if (blocks != null && blocks.length() > 0) {
                    JSONObject b0 = blocks.optJSONObject(0);
                    if (b0 != null) {
                        String blockCmd = firstNonEmptyJsonStr(
                                b0,
                                "foreground_process",
                                "current_command",
                                "program",
                                "command",
                                "cmd",
                                "process",
                                "agent",
                                "shell");
                        if (primaryHint.isEmpty()) {
                            primaryHint = blockCmd;
                        }
                        appendRawToken(rawBuf, blockCmd);
                        appendRawToken(rawBuf, firstNonEmptyJsonStr(b0, "title"));
                        appendRawArray(rawBuf, b0.optJSONArray("argv"));
                    }
                }

                String shortHint = normalizeProgramHint(primaryHint);
                if (!shortHint.isEmpty()) {
                    sessionCommandHints.put(key, shortHint);
                    if (!sessionCommandHints.containsKey(id)) {
                        sessionCommandHints.put(id, shortHint);
                    }
                }
                if (rawBuf.length() > 0) {
                    String rawLower = rawBuf.toString().toLowerCase(Locale.US);
                    sessionRawCommands.put(key, rawLower);
                    if (!sessionRawCommands.containsKey(id)) {
                        sessionRawCommands.put(id, rawLower);
                    }
                }
            }
        } catch (Throwable ignored) {
            // Best-effort metadata extraction from raw snapshot JSON
        }
    }

    private static String firstNonEmptyJsonStr(JSONObject obj, String... keys) {
        if (obj == null) return "";
        for (String k : keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                String v = obj.optString(k, "").trim();
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    private static void appendRawToken(StringBuilder sb, String token) {
        if (token == null) return;
        String trimmed = token.trim();
        if (trimmed.isEmpty()) return;
        if (sb.length() > 0) sb.append(' ');
        sb.append(trimmed);
    }

    private static void appendRawArray(StringBuilder sb, JSONArray arr) {
        if (arr == null) return;
        int limit = Math.min(arr.length(), 8);
        for (int i = 0; i < limit; i++) {
            appendRawToken(sb, arr.optString(i, ""));
        }
    }

    private static String normalizeProgramHint(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return "";
        String[] parts = trimmed.split("\\s+");
        String first = "";
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            // Skip env assignments like FOO=bar or leading wrapper "env"
            if (p.contains("=") && !p.startsWith("/")) continue;
            if ("env".equals(p) || "/usr/bin/env".equals(p)) continue;
            first = p;
            break;
        }
        if (first.isEmpty()) return "";
        int slash = first.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < first.length()) {
            first = first.substring(slash + 1);
        }
        while (first.startsWith("-")) {
            first = first.substring(1);
        }
        first = first.trim().toLowerCase(Locale.US);
        if (first.length() > 14) {
            first = first.substring(0, 14);
        }
        return first;
    }

    private boolean isAirPlaySessionActive() {
        if (AirPlayBridge.anyActive(this)) {
            return true;
        }
        FleetModels.FleetSnapshot snap = currentSnapshot != null
                ? currentSnapshot
                : FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.sessions == null) {
            return false;
        }
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (s == null) continue;
            if (containsAirPlayKeyword(s.id)
                    || containsAirPlayKeyword(s.label)
                    || containsAirPlayKeyword(s.cleanTitle())
                    || containsAirPlayKeyword(s.attentionMessage)) {
                return true;
            }
            String rawCmd = sessionRawCommands.get(s.uniqueKey());
            if (rawCmd == null) rawCmd = sessionRawCommands.get(s.id);
            if (containsAirPlayKeyword(rawCmd)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAirPlayKeyword(String text) {
        if (text == null || text.isEmpty()) return false;
        String lower = text.toLowerCase(Locale.US);
        return lower.contains("airplay-rx") || lower.contains("doubletake");
    }

    private void updateAirPlayButtonTint() {
        if (airplayBtn == null) return;
        boolean active = isAirPlaySessionActive();
        airplayBtn.setImageTintList(ColorStateList.valueOf(active ? OPXY_ORANGE : OPXY_INK));
    }

    private void renderSnapshot(FleetModels.FleetSnapshot snap, boolean force) {
        if (snap == null) {
            sessionCommandHints.clear();
            sessionRawCommands.clear();
            updateWhisper(null);
            updateAirPlayButtonTint();
            renderFleetPage(null);
            return;
        }
        extractSessionCommandHints(snap);
        ThemePackRegistry.Pack latestPack = ThemePackRegistry.resolve(BridgePrefs.getThemePack(this));
        if (activeThemePack == null || !activeThemePack.id.equals(latestPack.id)) {
            applyThemePack(latestPack);
        }
        updateWhisper(snap);
        updateAirPlayButtonTint();

        String fp = computeFingerprint(snap);
        if (!force && fp.equals(lastFingerprint)) {
            return;
        }
        lastFingerprint = fp;

        renderKilnBanner(snap);

        homeSessions.clear();
        sessionsByKey.clear();
        for (FleetModels.SessionInfo s : snap.sessions) {
            homeSessions.add(s);
            sessionsByKey.put(s.uniqueKey(), s);
        }

        rebuildHomeItems();
        renderLiveCards(false);
        renderFleetPage(snap);
        prewarmSessionIconsAsync(snap);
    }

    // -------------------------------------------------------------------------
    // Expandable Live 2x2 libghostty-vt Mini-Terminal Cards Right on Home
    // -------------------------------------------------------------------------

    private void pruneDeadExpandedSessionKeys() {
        if (currentSnapshot == null || currentSnapshot.sessions.isEmpty()) {
            return;
        }
        Set<String> expandedKeys = BridgePrefs.getExpandedSessionKeys(this);
        if (expandedKeys.isEmpty()) return;
        for (String key : expandedKeys) {
            boolean alive = sessionsByKey.containsKey(key);
            if (!alive && sessionsByKey.isEmpty()) {
                for (FleetModels.SessionInfo s : currentSnapshot.sessions) {
                    if (key.equals(s.uniqueKey())) {
                        alive = true;
                        break;
                    }
                }
            }
            if (!alive) {
                BridgePrefs.removeExpandedSession(this, key);
            }
        }
    }

    private boolean toggleExpandedSessionWithPrune(String key) {
        pruneDeadExpandedSessionKeys();
        return BridgePrefs.toggleExpandedSession(this, key);
    }

    private void renderLiveCards(boolean forceRebuild) {
        pruneDeadExpandedSessionKeys();
        Set<String> expandedKeys = BridgePrefs.getExpandedSessionKeys(this);
        if (expandedKeys.isEmpty() || currentSnapshot == null || sessionsByKey.isEmpty()) {
            detachAllLiveCards();
            liveCardsRow.removeAllViews();
            liveCardsRow.setVisibility(View.GONE);
            lastLiveCardKeys = "";
            return;
        }

        List<FleetModels.SessionInfo> matched = new ArrayList<>(BridgePrefs.MAX_EXPANDED_SESSIONS);
        StringBuilder keySig = new StringBuilder();
        for (String key : expandedKeys) {
            FleetModels.SessionInfo s = sessionsByKey.get(key);
            if (s != null) {
                matched.add(s);
                keySig.append(key).append('|');
                if (matched.size() >= BridgePrefs.MAX_EXPANDED_SESSIONS) break;
            }
        }

        if (matched.isEmpty()) {
            detachAllLiveCards();
            liveCardsRow.removeAllViews();
            liveCardsRow.setVisibility(View.GONE);
            lastLiveCardKeys = "";
            return;
        }

        String sig = keySig.toString();
        if (!forceRebuild && sig.equals(lastLiveCardKeys) && activeLiveCards.size() == matched.size()) {
            // Smooth in-place metadata refresh with zero GhosttyTerminalView flicker
            for (int i = 0; i < matched.size(); i++) {
                FleetModels.SessionInfo s = matched.get(i);
                LiveCardBinding b = activeLiveCards.get(i);
                b.session = s;
                b.titleView.setText(s.cleanTitle());
                applyLiveCardStateVisuals(b, s.status);
                b.approveBtn.setVisibility(s.needsAttention() ? View.VISIBLE : View.GONE);
                if (activityResumed && !b.attached) {
                    attachLiveCardBinding(b);
                }
            }
            return;
        }

        detachAllLiveCards();
        liveCardsRow.removeAllViews();
        liveCardsRow.setVisibility(View.VISIBLE);
        lastLiveCardKeys = sig;

        final String baseUrl = currentSnapshot.activeBaseUrl != null ? currentSnapshot.activeBaseUrl : "";
        for (int i = 0; i < matched.size(); i++) {
            FleetModels.SessionInfo s = matched.get(i);
            View card = buildLiveTerminalCard(s, baseUrl, i < matched.size() - 1);
            liveCardsRow.addView(card);
        }
    }

    private View buildLiveTerminalCard(final FleetModels.SessionInfo session,
                                       final String baseUrl,
                                       boolean hasRightSibling) {
        final int cardRadiusPx = dp(4);
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0, dp(178), 1.0f);
        if (hasRightSibling) {
            cardLp.setMarginEnd(dp(8));
        }
        card.setLayoutParams(cardLp);

        int borderCol = liveCardBorderColor(session.status);
        card.setBackground(teRect(OPXY_CARD, borderCol, 14f));
        card.setElevation(dp(4));
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        card.setClipToOutline(true);

        // Quiet matte card header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setBackgroundColor(OPXY_SURFACE);
        header.setPadding(dp(10), dp(4), dp(6), dp(4));
        header.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));

        final View statusDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotLp.setMarginEnd(dp(6));
        statusDot.setLayoutParams(dotLp);
        applyStatusDotStyle(statusDot, session.status);
        header.addView(statusDot);

        String slug = session.hostSlug(baseUrl);
        int hostAccent = activeThemePack.hostColor(slug);
        TextView hostBadge = new TextView(this);
        hostBadge.setText(slug.toLowerCase(Locale.US));
        hostBadge.setTextColor(hostAccent);
        hostBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hostBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        hostBadge.setPadding(0, 0, dp(6), 0);
        header.addView(hostBadge);

        final TextView titleView = new TextView(this);
        titleView.setText(session.cleanTitle());
        titleView.setTextColor(OPXY_INK);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        header.addView(titleView);

        final TextView statusTagView = new TextView(this);
        statusTagView.setText(statusMicroTag(session.status, true));
        statusTagView.setTextColor(teStatusColor(session.status, false));
        statusTagView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        statusTagView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tagLp.setMarginStart(dp(4));
        tagLp.setMarginEnd(dp(6));
        statusTagView.setLayoutParams(tagLp);
        header.addView(statusTagView);

        // 1-tap Approve circular button (visible when session is blocked/error)
        ImageButton approveBtn = new ImageButton(this);
        LinearLayout.LayoutParams appLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        appLp.setMarginEnd(dp(4));
        approveBtn.setLayoutParams(appLp);
        approveBtn.setBackground(teCircleRipple(OPXY_GREEN, 0));
        approveBtn.setImageResource(R.drawable.ic_check);
        approveBtn.setImageTintList(ColorStateList.valueOf(OPXY_INVERSE));
        approveBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        approveBtn.setPadding(dp(4), dp(4), dp(4), dp(4));
        approveBtn.setContentDescription("Approve session");
        approveBtn.setVisibility(session.needsAttention() ? View.VISIBLE : View.GONE);
        SpringAnimator.attachPressSpring(approveBtn, 0.88f);
        header.addView(approveBtn);

        // Collapse (x) circular button
        ImageButton closeBtn = new ImageButton(this);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        closeBtn.setLayoutParams(closeLp);
        closeBtn.setBackground(teCircleRipple(OPXY_ACTIVE_PILL, 0));
        closeBtn.setImageResource(R.drawable.ic_close);
        closeBtn.setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(dp(5), dp(5), dp(5), dp(5));
        closeBtn.setContentDescription("Collapse to icon");
        SpringAnimator.attachPressSpring(closeBtn, 0.88f);
        header.addView(closeBtn);

        card.addView(header);

        // Subtle 1dp hairline divider
        View divider = new View(this);
        divider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        divider.setBackgroundColor(OPXY_HAIRLINE);
        card.addView(divider);

        // Real embedded libghostty-vt GhosttyTerminalView preview well
        FrameLayout termWell = new FrameLayout(this);
        LinearLayout.LayoutParams wellLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        termWell.setLayoutParams(wellLp);
        termWell.setBackgroundColor(OPXY_BLACK);
        termWell.setPadding(dp(6), dp(4), dp(6), dp(4));

        final GhosttyTerminalView termView = new GhosttyTerminalView(this);
        termView.setPreviewMode(true);
        termView.setClickable(false);
        termView.setFocusable(false);
        termView.setFocusableInTouchMode(false);
        termWell.addView(termView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Transparent overlay ensures clicks & long-presses hit the card reliably
        View tapCatcher = new View(this);
        tapCatcher.setClickable(false);
        tapCatcher.setFocusable(false);
        termWell.addView(tapCatcher, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.addView(termWell);

        // Compact live tail preview readout strip (attentionMessage / pwd / tabular latency)
        View tailDivider = new View(this);
        tailDivider.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        tailDivider.setBackgroundColor(OPXY_HAIRLINE);
        card.addView(tailDivider);

        final TextView tailView = new TextView(this);
        tailView.setBackgroundColor(OPXY_SURFACE);
        tailView.setTypeface(Typeface.MONOSPACE);
        tailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        tailView.setMaxLines(1);
        tailView.setEllipsize(TextUtils.TruncateAt.END);
        tailView.setPadding(dp(8), dp(3), dp(8), dp(4));
        card.addView(tailView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final RexSessionPool.PooledSession pooled = RexSessionPool.getInstance(this).getOrCreate(
                session.host,
                session.hostId,
                session.id,
                session.blockId,
                session.cleanTitle(),
                session.hostSlug(baseUrl),
                session.resolvedHostName(baseUrl),
                session.status,
                baseUrl
        );

        final LiveCardBinding[] bindingRef = new LiveCardBinding[1];
        final RexSessionPool.SessionUiListener listener = new RexSessionPool.SessionUiListener() {
            @Override
            public void onStateChanged(RexSessionPool.PooledSession ps) {
                LiveCardBinding b = bindingRef[0];
                if (b != null) {
                    String st = (ps != null && ps.status != null && !ps.status.isEmpty())
                            ? ps.status : b.session.status;
                    applyLiveCardStateVisuals(b, st);
                } else if (ps != null && ps.status != null) {
                    applyStatusDotStyle(statusDot, ps.status);
                }
                termView.requestRedraw();
            }

            @Override
            public void onFrameAvailable(RexSessionPool.PooledSession ps) {
                termView.requestRedraw();
            }

            @Override
            public void onToast(String message, boolean error) {
                // Silent in compact home preview cards
            }
        };

        final LiveCardBinding binding = new LiveCardBinding(
                session.uniqueKey(), session, pooled, listener, termView,
                card, statusDot, titleView, statusTagView, tailView, approveBtn);
        bindingRef[0] = binding;
        applyLiveCardStateVisuals(binding, session.status);
        activeLiveCards.add(binding);

        if (activityResumed) {
            attachLiveCardBinding(binding);
        }

        approveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                approveSession(binding.session);
            }
        });

        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                BridgePrefs.removeExpandedSession(LauncherActivity.this, binding.sessionKey);
                renderLiveCards(true);
                rebuildHomeItems();
                showToast("Collapsed " + binding.session.cleanTitle(), false);
            }
        });

        SpringAnimator.attachPressSpring(card, 0.96f);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                String activeUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : baseUrl;
                SessionWindowActivity.launchFromView(LauncherActivity.this, binding.session, activeUrl, card);
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.tick(LauncherActivity.this);
                showSessionShortcutMenu(binding.session, card);
                return true;
            }
        });

        return card;
    }

    private void attachLiveCardBinding(LiveCardBinding binding) {
        if (binding == null || binding.attached) return;
        long handle = binding.pooledSession.getNativeHandle();
        if (handle != 0L) {
            binding.terminalView.attachNativeHandle(handle);
        }
        // Passive read-only observer: never calls startConnect(), never sends own_block,
        // never resizes the remote desktop PTY, and never displaces an open SessionWindowActivity.
        binding.pooledSession.attachPreview(binding.uiListener);
        binding.terminalView.requestRedraw();
        binding.attached = true;
    }

    private void detachAllLiveCards() {
        for (LiveCardBinding b : activeLiveCards) {
            if (b == null) continue;
            if (b.attached) {
                b.pooledSession.detachPreview(b.uiListener);
                b.attached = false;
            }
            b.terminalView.release();
        }
        activeLiveCards.clear();
        lastLiveCardKeys = "";
    }

    private int liveCardBorderColor(String status) {
        if ("blocked".equalsIgnoreCase(status)) return OPXY_ORANGE;
        if ("error".equalsIgnoreCase(status)) return OPXY_RED;
        return OPXY_HAIRLINE;
    }

    private String resolveSessionTailPreview(FleetModels.SessionInfo session, RexSessionPool.PooledSession pooled) {
        if (session != null && session.attentionMessage != null && !session.attentionMessage.trim().isEmpty()) {
            return session.attentionMessage.trim();
        }
        if (pooled != null && pooled.pwd != null && !pooled.pwd.trim().isEmpty()) {
            return pooled.pwd.trim();
        }
        return "";
    }

    private void applyLiveCardStateVisuals(LiveCardBinding binding, String status) {
        if (binding == null) return;
        applyStatusDotStyle(binding.statusDot, status);
        boolean warmLive = binding.pooledSession != null && binding.pooledSession.liveDirect;
        binding.cardRoot.setBackground(teRect(OPXY_CARD, liveCardBorderColor(status), 14f));
        binding.statusTagView.setText(statusMicroTag(status, warmLive));
        binding.statusTagView.setTextColor(teStatusColor(status, warmLive));

        String tail = resolveSessionTailPreview(binding.session, binding.pooledSession);
        if (!tail.isEmpty()) {
            boolean isAttn = binding.session != null
                    && binding.session.attentionMessage != null
                    && !binding.session.attentionMessage.trim().isEmpty();
            binding.tailView.setText(tail);
            binding.tailView.setTextColor(isAttn ? OPXY_ORANGE : OPXY_SECONDARY);
        } else {
            String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
            long rtt = binding.pooledSession != null ? binding.pooledSession.getLastRttMs() : -1L;
            String hostName = binding.session != null ? binding.session.resolvedHostName(baseUrl) : "host";
            binding.tailView.setText(rtt > 0L
                    ? (hostName + " · " + rtt + "ms")
                    : hostName);
            binding.tailView.setTextColor(OPXY_SECONDARY);
        }
    }

    private void applyStatusDotStyle(View dot, String status) {
        if (dot == null) return;
        int color;
        boolean shouldPulse = false;
        if ("blocked".equalsIgnoreCase(status)) {
            color = OPXY_ORANGE;
            shouldPulse = true;
        } else if ("error".equalsIgnoreCase(status)) {
            color = OPXY_RED;
            shouldPulse = true;
        } else if ("working".equalsIgnoreCase(status)) {
            color = OPXY_GREEN;
            shouldPulse = true;
        } else if ("done".equalsIgnoreCase(status)) {
            color = OPXY_SECONDARY;
        } else {
            color = OPXY_MUTED;
        }
        dot.setBackgroundTintList(null);
        dot.setBackground(teCircleLedDrawable(color));
        if (shouldPulse) {
            if (dot.getAnimation() == null) {
                startPulseAnimation(dot);
            }
        } else {
            dot.clearAnimation();
        }
    }

    // -------------------------------------------------------------------------
    // Home Host Filter Strip & Grid Composition
    // -------------------------------------------------------------------------

    private void renderHomeHostFilters() {
        if (hostFilterScroll == null || hostFilterRow == null) return;
        hostFilterRow.removeAllViews();

        List<String> activeSlugs = new ArrayList<>();
        Map<String, Integer> countsBySlug = new LinkedHashMap<>();
        Map<String, Boolean> attnBySlug = new HashMap<>();

        if (homeSessions.isEmpty()) {
            selectedHostFilter = "";
        } else {
            String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
            String[] canonicalOrder = new String[] { "bd", "a3", "a1", "a2", "air", "if" };
            for (String slug : canonicalOrder) {
                countsBySlug.put(slug, 0);
            }
            for (FleetModels.SessionInfo s : homeSessions) {
                if (s == null) continue;
                String slug = s.hostSlug(baseUrl).toLowerCase(Locale.US);
                Integer prev = countsBySlug.get(slug);
                countsBySlug.put(slug, (prev != null ? prev : 0) + 1);
                if (s.needsAttention()) {
                    attnBySlug.put(slug, Boolean.TRUE);
                }
            }
            for (Map.Entry<String, Integer> e : countsBySlug.entrySet()) {
                if (e.getValue() != null && e.getValue() > 0) {
                    activeSlugs.add(e.getKey());
                }
            }
            if (!selectedHostFilter.isEmpty() && !activeSlugs.contains(selectedHostFilter)) {
                selectedHostFilter = "";
            }
        }

        if (activeSlugs.size() >= 2) {
            hostFilterScroll.setVisibility(View.VISIBLE);
            hostFilterRow.addView(makeHostFilterSwitch("", "All", homeSessions.size(), false, OPXY_ORANGE));
            for (String slug : activeSlugs) {
                int cnt = countsBySlug.get(slug) != null ? countsBySlug.get(slug) : 0;
                boolean attn = Boolean.TRUE.equals(attnBySlug.get(slug));
                hostFilterRow.addView(makeHostFilterSwitch(
                        slug,
                        slug,
                        cnt,
                        attn,
                        activeThemePack.hostColor(slug)));
            }
        } else {
            hostFilterScroll.setVisibility(View.GONE);
        }
        updateAirPlayButtonTint();
    }

    private View makeHostFilterSwitch(
            final String filterKey,
            String label,
            int count,
            boolean hasAttention,
            int spaceColor) {
        boolean active = filterKey.equals(selectedHostFilter);

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(11), dp(6), dp(12), dp(6));

        // Sleek low-profile pills: subtle #1E1E1E active background, zero heavy borders on inactive items
        chip.setBackground(active
                ? teRippleRect(OPXY_ACTIVE_PILL, 0, 16f)
                : teRippleRect(0, 0, 16f));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(4));
        chip.setLayoutParams(lp);

        if (!filterKey.isEmpty()) {
            View led = new View(this);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(6), dp(6));
            llp.setMarginEnd(dp(6));
            led.setLayoutParams(llp);
            led.setBackground(teCircleLedDrawable(hasAttention ? OPXY_ORANGE : spaceColor));
            chip.addView(led);
        }

        TextView tv = new TextView(this);
        tv.setText(count > 0 ? (label + " " + count) : label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(interMedium());
        tv.setTextColor(active ? OPXY_INK : OPXY_SECONDARY);
        chip.addView(tv);

        SpringAnimator.attachPressSpring(chip, 0.94f);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                selectedHostFilter = filterKey.equals(selectedHostFilter) ? "" : filterKey;
                rebuildHomeItems();
            }
        });
        return chip;
    }

    private int sessionPriorityTier(FleetModels.SessionInfo s) {
        if (s == null) return 2;
        if (SessionIconFactory.isBlockedStatus(s.status) || s.needsAttention()) {
            return 0;
        }
        if (SessionIconFactory.isWorkingStatus(s.status)) {
            return 1;
        }
        return 2;
    }

    private void computeDisambiguatedSessionLabels(List<FleetModels.SessionInfo> orderedSessions) {
        homeSessionDisplayLabels.clear();
        if (orderedSessions == null || orderedSessions.isEmpty()) return;

        Map<String, List<FleetModels.SessionInfo>> groupsByTitle = new LinkedHashMap<>();
        for (FleetModels.SessionInfo s : orderedSessions) {
            if (s == null) continue;
            String clean = s.cleanTitle();
            String normKey = clean.toLowerCase(Locale.US);
            List<FleetModels.SessionInfo> group = groupsByTitle.get(normKey);
            if (group == null) {
                group = new ArrayList<>();
                groupsByTitle.put(normKey, group);
            }
            group.add(s);
        }

        for (List<FleetModels.SessionInfo> group : groupsByTitle.values()) {
            if (group.size() == 1) {
                FleetModels.SessionInfo only = group.get(0);
                homeSessionDisplayLabels.put(only.uniqueKey(), only.cleanTitle());
                continue;
            }

            // Count non-empty command/program hints inside this duplicate-title group
            Map<String, Integer> hintCounts = new HashMap<>();
            int distinctHints = 0;
            for (FleetModels.SessionInfo s : group) {
                String hint = sessionCommandHints.get(s.uniqueKey());
                if (hint == null) hint = sessionCommandHints.get(s.id);
                if (hint != null && !hint.isEmpty()) {
                    Integer prev = hintCounts.get(hint);
                    if (prev == null) {
                        distinctHints++;
                        hintCounts.put(hint, 1);
                    } else {
                        hintCounts.put(hint, prev + 1);
                    }
                }
            }

            boolean useHints = distinctHints >= 2 || (distinctHints == 1 && hintCounts.values().iterator().next() < group.size());
            Map<String, Integer> subCounters = new HashMap<>();
            int fallbackIdx = 1;
            for (FleetModels.SessionInfo s : group) {
                String clean = s.cleanTitle();
                String hint = sessionCommandHints.get(s.uniqueKey());
                if (hint == null) hint = sessionCommandHints.get(s.id);

                if (useHints && hint != null && !hint.isEmpty()) {
                    int totalForHint = hintCounts.get(hint) != null ? hintCounts.get(hint) : 0;
                    if (totalForHint == 1) {
                        homeSessionDisplayLabels.put(s.uniqueKey(), clean + " · " + hint);
                    } else {
                        int n = (subCounters.get(hint) != null ? subCounters.get(hint) : 0) + 1;
                        subCounters.put(hint, n);
                        homeSessionDisplayLabels.put(s.uniqueKey(), clean + " · " + hint + " #" + n);
                    }
                } else {
                    homeSessionDisplayLabels.put(s.uniqueKey(), clean + " #" + fallbackIdx);
                    fallbackIdx++;
                }
            }
        }
    }

    private void rebuildHomeItems() {
        renderHomeHostFilters();
        homeItems.clear();

        String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
        boolean filteringHost = selectedHostFilter != null && !selectedHostFilter.isEmpty();

        Map<String, List<String>> folders = BridgePrefs.getFoldersMap(this);
        Set<String> tuckedKeys = new HashSet<>();
        for (Map.Entry<String, List<String>> entry : folders.entrySet()) {
            List<String> keys = entry.getValue();
            if (keys == null || keys.isEmpty()) continue;
            if (!filteringHost) {
                homeItems.add(HomeGridItem.folder(entry.getKey(), keys));
            }
            tuckedKeys.addAll(keys);
        }

        // Order top-level Rex sessions: priority tier (blocked -> working -> idle),
        // preserving user-pinned order from BridgePrefs.getSessionOrder inside each tier.
        List<String> savedOrder = BridgePrefs.getSessionOrder(this);
        List<FleetModels.SessionInfo> orderedSessions = new ArrayList<>();
        Set<String> addedSessionKeys = new HashSet<>();

        for (String key : savedOrder) {
            if (!filteringHost && tuckedKeys.contains(key)) continue;
            FleetModels.SessionInfo s = sessionsByKey.get(key);
            if (s != null && (!filteringHost || selectedHostFilter.equalsIgnoreCase(s.hostSlug(baseUrl)))
                    && addedSessionKeys.add(key)) {
                orderedSessions.add(s);
            }
        }
        for (FleetModels.SessionInfo s : homeSessions) {
            String key = s.uniqueKey();
            if ((!filteringHost && tuckedKeys.contains(key))) continue;
            if ((!filteringHost || selectedHostFilter.equalsIgnoreCase(s.hostSlug(baseUrl)))
                    && addedSessionKeys.add(key)) {
                orderedSessions.add(s);
            }
        }

        final Map<String, Integer> baseOrderIndex = new HashMap<>(orderedSessions.size());
        for (int i = 0; i < orderedSessions.size(); i++) {
            baseOrderIndex.put(orderedSessions.get(i).uniqueKey(), i);
        }
        Collections.sort(orderedSessions, new Comparator<FleetModels.SessionInfo>() {
            @Override
            public int compare(FleetModels.SessionInfo a, FleetModels.SessionInfo b) {
                int tierCmp = Integer.compare(sessionPriorityTier(a), sessionPriorityTier(b));
                if (tierCmp != 0) return tierCmp;
                Integer idxA = baseOrderIndex.get(a.uniqueKey());
                Integer idxB = baseOrderIndex.get(b.uniqueKey());
                return Integer.compare(idxA != null ? idxA : 0, idxB != null ? idxB : 0);
            }
        });

        computeDisambiguatedSessionLabels(orderedSessions);

        for (FleetModels.SessionInfo s : orderedSessions) {
            String label = homeSessionDisplayLabels.get(s.uniqueKey());
            homeItems.add(HomeGridItem.session(s, label));
        }

        if (!filteringHost) {
            // Pinned favorite Android apps not tucked inside a folder
            for (AppCatalog.AppEntry app : pinnedHomeApps) {
                if (!tuckedKeys.contains(app.packageName)) {
                    homeItems.add(HomeGridItem.app(app));
                }
            }

            // Standalone Web Apps not tucked inside a folder
            List<BridgePrefs.WebAppItem> webApps = BridgePrefs.getWebApps(this);
            for (BridgePrefs.WebAppItem webApp : webApps) {
                if (webApp != null && !tuckedKeys.contains("webapp:" + webApp.id)) {
                    homeItems.add(HomeGridItem.webApp(webApp));
                }
            }

            // 1-Tap Fold App Pairs not tucked inside a folder
            List<BridgePrefs.AppPairItem> appPairs = BridgePrefs.getAppPairs(this);
            for (BridgePrefs.AppPairItem pair : appPairs) {
                if (pair != null && !tuckedKeys.contains("pair:" + pair.id)) {
                    homeItems.add(HomeGridItem.appPair(pair));
                }
            }
        }

        // Final "+ New" action icon
        homeItems.add(HomeGridItem.newButton());

        if (sessionGridAdapter != null) {
            sessionGridAdapter.notifyDataSetChanged();
        }
    }

    private List<String> currentTopLevelSessionKeys() {
        List<String> keys = new ArrayList<>();
        for (HomeGridItem item : homeItems) {
            if (item.type == HomeGridItem.TYPE_SESSION && item.session != null) {
                keys.add(item.session.uniqueKey());
            }
        }
        return keys;
    }

    private void moveSessionOrder(String sessionKey, int delta) {
        List<String> keys = currentTopLevelSessionKeys();
        int idx = keys.indexOf(sessionKey);
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= keys.size()) return;

        String moved = keys.remove(idx);
        keys.add(target, moved);
        BridgePrefs.saveSessionOrder(this, keys);
        Haptics.tick(this);
        rebuildHomeItems();
        showToast(delta < 0 ? "Moved earlier" : "Moved later", false);
    }

    private void movePinnedAppOrder(String packageName, int delta) {
        List<String> pkgs = BridgePrefs.getPinnedHomePackages(this);
        int idx = pkgs.indexOf(packageName);
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= pkgs.size()) return;

        String moved = pkgs.remove(idx);
        pkgs.add(target, moved);
        BridgePrefs.savePinnedHomePackages(this, pkgs);
        Haptics.tick(this);
        rebuildPinnedHomeApps();
        showToast(delta < 0 ? "Moved earlier" : "Moved later", false);
    }

    private List<Bitmap> buildFolderPreviewBitmaps(List<String> itemKeys) {
        List<Bitmap> previews = new ArrayList<>(4);
        if (itemKeys == null || itemKeys.isEmpty()) return previews;

        String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
        RexSessionPool pool = RexSessionPool.getInstance(this);
        Map<String, BridgePrefs.WebAppItem> webAppsById = indexWebAppsById();
        Map<String, BridgePrefs.AppPairItem> pairsById = indexAppPairsById();

        for (String key : itemKeys) {
            if (previews.size() >= 4) break;
            if (key == null) continue;
            if (key.startsWith("webapp:")) {
                BridgePrefs.WebAppItem w = webAppsById.get(key.substring("webapp:".length()));
                if (w != null) {
                    Bitmap bmp = ThemedIconFactory.createWebAppIcon(this, w.title, w.url);
                    if (bmp != null) previews.add(bmp);
                }
                continue;
            }
            if (key.startsWith("pair:")) {
                BridgePrefs.AppPairItem p = pairsById.get(key.substring("pair:".length()));
                if (p != null) {
                    Bitmap bmp = resolveAppPairBitmap(p);
                    if (bmp != null) previews.add(bmp);
                }
                continue;
            }
            FleetModels.SessionInfo s = sessionsByKey.get(key);
            if (s != null) {
                boolean warmLive = pool.isWarmLive(s.uniqueKey());
                Bitmap bmp = SessionIconFactory.createIcon(
                        this, s.cleanTitle(), s.hostSlug(baseUrl), s.status, warmLive);
                if (bmp != null) previews.add(bmp);
                continue;
            }
            AppCatalog.AppEntry app = appsByPackage.get(key);
            if (app != null) {
                Bitmap bmp = resolveAppIconBitmap(app);
                if (bmp != null) previews.add(bmp);
            }
        }
        return previews;
    }

    private Map<String, BridgePrefs.WebAppItem> indexWebAppsById() {
        Map<String, BridgePrefs.WebAppItem> map = new HashMap<>();
        for (BridgePrefs.WebAppItem w : BridgePrefs.getWebApps(this)) {
            if (w != null && w.id != null) {
                map.put(w.id, w);
            }
        }
        return map;
    }

    private Map<String, BridgePrefs.AppPairItem> indexAppPairsById() {
        Map<String, BridgePrefs.AppPairItem> map = new HashMap<>();
        for (BridgePrefs.AppPairItem p : BridgePrefs.getAppPairs(this)) {
            if (p != null && p.id != null) {
                map.put(p.id, p);
            }
        }
        return map;
    }

    private Bitmap resolveAppIconBitmap(AppCatalog.AppEntry app) {
        if (app == null) return null;
        return ThemedIconFactory.createAppIcon(
                this, app.packageName, app.icon, BridgePrefs.isThemedIconsEnabled(this));
    }

    private void bindAppIcon(ImageView iv, AppCatalog.AppEntry app) {
        if (iv == null || app == null) return;
        Bitmap bmp = resolveAppIconBitmap(app);
        if (bmp != null) {
            iv.setImageBitmap(bmp);
        } else if (app.icon != null) {
            iv.setImageDrawable(app.icon);
        }
    }

    private Bitmap resolveAppPairBitmap(BridgePrefs.AppPairItem pair) {
        if (pair == null) return null;
        boolean themed = BridgePrefs.isThemedIconsEnabled(this);
        AppCatalog.AppEntry left = appsByPackage.get(pair.leftPkg);
        AppCatalog.AppEntry right = appsByPackage.get(pair.rightPkg);
        Bitmap leftBmp = ThemedIconFactory.createAppIcon(
                this, pair.leftPkg, left != null ? left.icon : null, themed);
        Bitmap rightBmp = ThemedIconFactory.createAppIcon(
                this, pair.rightPkg, right != null ? right.icon : null, themed);
        return ThemedIconFactory.createAppPairIcon(this, pair.leftPkg, leftBmp, pair.rightPkg, rightBmp);
    }

    // -------------------------------------------------------------------------
    // Frosted Material You Folder Popover Dialog & Folder Creation
    // -------------------------------------------------------------------------

    private void dismissActivePopover() {
        if (activePopoverDialog != null) {
            try {
                if (activePopoverDialog.isShowing()) {
                    activePopoverDialog.dismiss();
                }
            } catch (Exception ignored) {}
            activePopoverDialog = null;
        }
    }

    private void showFolderDialog(final String folderName) {
        dismissActivePopover();
        final List<String> itemKeys = BridgePrefs.getFolderItems(this, folderName);
        if (itemKeys.isEmpty()) {
            rebuildHomeItems();
            return;
        }

        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(0x00000000));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.42f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
        }

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(LauncherActivity.this);
                dialog.dismiss();
            }
        });

        int cardW = Math.min(screenWidthPx() - dp(44), dp(360));
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(20));
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 20f));
        card.setElevation(dp(8));
        card.setClickable(true);
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        card.setLayoutParams(cardLp);

        // Header row
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(2), 0, 0, dp(10));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView titleTv = new TextView(this);
        titleTv.setText(folderName);
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleCol.addView(titleTv);

        final TextView subtitleTv = new TextView(this);
        subtitleTv.setText(itemKeys.size() + (itemKeys.size() == 1 ? " item" : " items") + " · Hold to remove");
        subtitleTv.setTextColor(OPXY_SECONDARY);
        subtitleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subtitleTv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        subtitleTv.setPadding(0, dp(2), 0, 0);
        titleCol.addView(subtitleTv);
        header.addView(titleCol);

        ImageButton closeBtn = new ImageButton(this);
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        closeBtn.setBackground(teCircleRipple(OPXY_KEYCAP, 0));
        closeBtn.setImageResource(R.drawable.ic_close);
        closeBtn.setImageTintList(ColorStateList.valueOf(OPXY_INK));
        closeBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        closeBtn.setPadding(dp(7), dp(7), dp(7), dp(7));
        closeBtn.setContentDescription("Close folder");
        SpringAnimator.attachPressSpring(closeBtn, 0.90f);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                dialog.dismiss();
            }
        });
        header.addView(closeBtn);
        card.addView(header);

        View hdrDiv = new View(this);
        hdrDiv.setBackgroundColor(OPXY_HAIRLINE);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        divLp.bottomMargin = dp(12);
        card.addView(hdrDiv, divLp);

        // 3-column Frosted Icon Grid
        final GridView grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(16));
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(android.R.color.transparent);
        grid.setClipToPadding(false);

        final List<String> liveKeys = new ArrayList<>(itemKeys);
        final Map<String, BridgePrefs.WebAppItem> folderWebAppsById = indexWebAppsById();
        final Map<String, BridgePrefs.AppPairItem> folderPairsById = indexAppPairsById();
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return liveKeys.size();
            }

            @Override
            public Object getItem(int position) {
                return liveKeys.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                final String key = liveKeys.get(position);
                final LinearLayout cell = new LinearLayout(LauncherActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setBackground(teRippleRect(0, 0, 4f));
                cell.setPadding(dp(4), dp(6), dp(4), dp(6));

                final FleetModels.SessionInfo s = sessionsByKey.get(key);
                final AppCatalog.AppEntry app = appsByPackage.get(key);
                final BridgePrefs.WebAppItem webApp = key.startsWith("webapp:")
                        ? folderWebAppsById.get(key.substring("webapp:".length())) : null;
                final BridgePrefs.AppPairItem appPair = key.startsWith("pair:")
                        ? folderPairsById.get(key.substring("pair:".length())) : null;
                final String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";

                if (s != null) {
                    boolean warmLive = RexSessionPool.getInstance(LauncherActivity.this).isWarmLive(s.uniqueKey());
                    ImageView iv = new ImageView(LauncherActivity.this);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(58), dp(58)));
                    iv.setImageBitmap(SessionIconFactory.createIcon(
                            LauncherActivity.this, s.cleanTitle(), s.hostSlug(baseUrl), s.status, warmLive));
                    cell.addView(iv);
                    cell.addView(makeFolderCellLabel(s.cleanTitle()));

                    SpringAnimator.attachPressSpring(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Haptics.click(LauncherActivity.this);
                            dialog.dismiss();
                            SessionWindowActivity.launchFromView(LauncherActivity.this, s, baseUrl, cell);
                        }
                    });
                } else if (app != null) {
                    ImageView iv = new ImageView(LauncherActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(54), dp(54));
                    ilp.topMargin = dp(2);
                    ilp.bottomMargin = dp(2);
                    iv.setLayoutParams(ilp);
                    bindAppIcon(iv, app);
                    cell.addView(iv);
                    cell.addView(makeFolderCellLabel(app.label));

                    SpringAnimator.attachPressSpring(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            dialog.dismiss();
                            launchAndroidApp(app);
                        }
                    });
                } else if (webApp != null) {
                    ImageView iv = new ImageView(LauncherActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(54), dp(54));
                    ilp.topMargin = dp(2);
                    ilp.bottomMargin = dp(2);
                    iv.setLayoutParams(ilp);
                    iv.setImageBitmap(ThemedIconFactory.createWebAppIcon(
                            LauncherActivity.this, webApp.title, webApp.url));
                    cell.addView(iv);
                    cell.addView(makeFolderCellLabel(webApp.title));

                    SpringAnimator.attachPressSpring(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Haptics.click(LauncherActivity.this);
                            dialog.dismiss();
                            WebAppWindowActivity.launch(LauncherActivity.this, webApp.title, webApp.url, cell);
                        }
                    });
                } else if (appPair != null) {
                    ImageView iv = new ImageView(LauncherActivity.this);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(54), dp(54));
                    ilp.topMargin = dp(2);
                    ilp.bottomMargin = dp(2);
                    iv.setLayoutParams(ilp);
                    iv.setImageBitmap(resolveAppPairBitmap(appPair));
                    cell.addView(iv);
                    cell.addView(makeFolderCellLabel(appPair.title));

                    SpringAnimator.attachPressSpring(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Haptics.click(LauncherActivity.this);
                            dialog.dismiss();
                            AppShortcutsHelper.launchAppPair(
                                    LauncherActivity.this, appPair.leftPkg, appPair.rightPkg);
                        }
                    });
                } else {
                    // Offline/disconnected session placeholder still removable via long-press
                    FrameLayout placeholder = new FrameLayout(LauncherActivity.this);
                    placeholder.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
                    placeholder.setBackground(teCircle(OPXY_KEYCAP, OPXY_HAIRLINE));
                    ImageView iv = new ImageView(LauncherActivity.this);
                    FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER);
                    iv.setLayoutParams(ilp);
                    iv.setImageResource(R.drawable.ic_terminal);
                    iv.setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
                    placeholder.addView(iv);
                    cell.addView(placeholder);
                    String fallbackLabel = key.contains("/") ? key.substring(key.indexOf('/') + 1) : key;
                    cell.addView(makeFolderCellLabel(fallbackLabel));
                    SpringAnimator.attachPressSpring(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Haptics.error(LauncherActivity.this);
                            showToast("Session offline · long-press to remove", false);
                        }
                    });
                }

                cell.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        BridgePrefs.removeFromFolder(LauncherActivity.this, folderName, key);
                        liveKeys.remove(key);
                        rebuildHomeItems();
                        showToast("Removed from " + folderName, false);
                        if (liveKeys.isEmpty()) {
                            dialog.dismiss();
                        } else {
                            subtitleTv.setText(liveKeys.size()
                                    + (liveKeys.size() == 1 ? " item" : " items")
                                    + " · long-press to remove");
                            notifyDataSetChanged();
                        }
                        return true;
                    }
                });

                return cell;
            }
        };
        grid.setAdapter(adapter);
        int rows = Math.min(3, Math.max(1, (liveKeys.size() + 2) / 3));
        card.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(rows * 102)));

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        dialog.show();

        // Crisp Apple Spring Popover Entrance
        card.setScaleX(0.84f);
        card.setScaleY(0.84f);
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(150L).start();
        SpringAnimator.animateScale(card, 1.0f, SPRING_POP_STIFFNESS, SPRING_POP_DAMPING);
    }

    private TextView makeFolderCellLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(OPXY_INK);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(2), dp(6), dp(2), 0);
        return tv;
    }

    private void showFolderOptionsSheet(final String folderName) {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Open Folder",
                "View items inside " + folderName,
                R.drawable.ic_apps,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        showFolderDialog(folderName);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Rename Folder",
                "Change folder label",
                R.drawable.ic_tune,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        showFolderNameDialog("Rename Folder", folderName, new FolderNameCallback() {
                            @Override
                            public void onConfirm(String newName) {
                                if (BridgePrefs.renameFolder(LauncherActivity.this, folderName, newName)) {
                                    Haptics.tick(LauncherActivity.this);
                                    rebuildHomeItems();
                                    showToast("Renamed to " + newName, false);
                                }
                            }
                        });
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Dissolve Folder",
                "Return all items to your Home grid",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        if (BridgePrefs.dissolveFolder(LauncherActivity.this, folderName)) {
                            Haptics.tick(LauncherActivity.this);
                            rebuildHomeItems();
                            showToast("Dissolved " + folderName, false);
                        }
                    }
                }));

        M3BottomSheet.showActions(this, folderName, "Folder", items);
    }

    private void showAddToFolderSheet(final String itemKey, final String itemLabel) {
        List<String> existingFolders = BridgePrefs.getFolderNames(this);
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();

        items.add(new M3BottomSheet.ActionItem(
                "+ Create New Folder",
                "Group " + itemLabel + " into a new frosted folder",
                R.drawable.ic_plus,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        showFolderNameDialog("New Folder", "", new FolderNameCallback() {
                            @Override
                            public void onConfirm(String name) {
                                if (BridgePrefs.addToFolder(LauncherActivity.this, name, itemKey)) {
                                    Haptics.approve(LauncherActivity.this);
                                    rebuildHomeItems();
                                    showToast("Added " + itemLabel + " → " + name, false);
                                }
                            }
                        });
                    }
                }));

        for (final String folderName : existingFolders) {
            int count = BridgePrefs.getFolderItems(this, folderName).size();
            items.add(new M3BottomSheet.ActionItem(
                    folderName,
                    count + (count == 1 ? " item" : " items"),
                    R.drawable.ic_apps,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            if (BridgePrefs.addToFolder(LauncherActivity.this, folderName, itemKey)) {
                                Haptics.tick(LauncherActivity.this);
                                rebuildHomeItems();
                                showToast("Added " + itemLabel + " → " + folderName, false);
                            }
                        }
                    }));
        }

        M3BottomSheet.showActions(this, "Add to Folder", itemLabel, items);
    }

    private interface FolderNameCallback {
        void onConfirm(String name);
    }

    private void showFolderNameDialog(String title, String initialText, final FolderNameCallback callback) {
        dismissActivePopover();
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(0x00000000));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.45f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
        }

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(0, 0, 0, ime.bottom);
                return insets;
            }
        });
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        int cardW = Math.min(screenWidthPx() - dp(48), dp(340));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 20f));
        card.setElevation(dp(8));
        card.setClickable(true);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(titleTv);

        final EditText input = new EditText(this);
        input.setHint("Folder name");
        input.setText(initialText != null ? initialText : "");
        input.setSelection(input.getText().length());
        input.setTextColor(OPXY_INK);
        input.setHintTextColor(OPXY_MUTED);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setBackground(teRect(OPXY_KEYCAP, OPXY_HAIRLINE, 12f));
        input.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.topMargin = dp(12);
        inLp.bottomMargin = dp(16);
        input.setLayoutParams(inLp);
        card.addView(input);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        TextView cancelBtn = makeActionPill("Cancel", R.drawable.bg_pill_ghost,
                OPXY_SECONDARY, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        dialog.dismiss();
                    }
                });
        btnRow.addView(cancelBtn);

        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                String name = input.getText().toString().trim();
                if (name.isEmpty()) {
                    Haptics.error(LauncherActivity.this);
                    showToast("Enter a folder name", true);
                    return;
                }
                hideKeyboard(input);
                dialog.dismiss();
                if (callback != null) {
                    callback.onConfirm(name);
                }
            }
        };

        TextView saveBtn = makeActionPill("Save", R.drawable.bg_pill_filter_active,
                OPXY_ORANGE, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        submitAction.run();
                    }
                });
        btnRow.addView(saveBtn);
        card.addView(btnRow);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    submitAction.run();
                    return true;
                }
                return false;
            }
        });

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        dialog.show();

        card.setScaleX(0.88f);
        card.setScaleY(0.88f);
        card.setAlpha(0f);
        card.animate().alpha(1f).setDuration(140L).start();
        SpringAnimator.animateScale(card, 1.0f, SPRING_POP_STIFFNESS, SPRING_POP_DAMPING);
        input.requestFocus();
    }

    // -------------------------------------------------------------------------
    // Kiln & Blocked-Agent Inline Approval Stack + Page 1 Fleet Space Rendering
    // -------------------------------------------------------------------------

    private LinearLayout createAttentionCardContainer(boolean addBottomGap) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(teRippleRect(OPXY_ATTENTION_CARD, OPXY_ATTENTION_RIM, 14f));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (addBottomGap) {
            lp.bottomMargin = dp(8);
        }
        card.setLayoutParams(lp);
        return card;
    }

    private void renderKilnBanner(FleetModels.FleetSnapshot snap) {
        kilnBanner.removeAllViews();
        if (snap == null) {
            kilnBanner.setVisibility(View.GONE);
            return;
        }

        List<FleetModels.SessionInfo> blockedSessions = new ArrayList<>();
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (s != null && s.needsAttention()) {
                blockedSessions.add(s);
            }
        }

        boolean hasKiln = !snap.kilnDecisions.isEmpty();
        if (!hasKiln && blockedSessions.isEmpty()) {
            kilnBanner.setVisibility(View.GONE);
            return;
        }

        kilnBanner.setVisibility(View.VISIBLE);
        int maxBlockedOnHome = hasKiln ? 1 : Math.min(2, blockedSessions.size());

        if (hasKiln) {
            FleetModels.KilnDecision d = snap.kilnDecisions.get(0);
            LinearLayout card = createAttentionCardContainer(maxBlockedOnHome > 0);
            populateKilnCard(card, d, snap.kilnDecisions.size());
            kilnBanner.addView(card);
        }

        for (int i = 0; i < maxBlockedOnHome; i++) {
            FleetModels.SessionInfo s = blockedSessions.get(i);
            boolean addGap = (i < maxBlockedOnHome - 1);
            LinearLayout card = createAttentionCardContainer(addGap);
            populateBlockedSessionCard(card, s, snap.activeBaseUrl);
            kilnBanner.addView(card);
        }
    }

    private void populateKilnCard(LinearLayout container, final FleetModels.KilnDecision d) {
        populateKilnCard(container, d, 1);
    }

    private void populateKilnCard(LinearLayout container, final FleetModels.KilnDecision d, int totalPending) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(4));

        View dot = new View(this);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dlp.setMarginEnd(dp(7));
        dot.setLayoutParams(dlp);
        dot.setBackground(teCircleLedDrawable(OPXY_ORANGE));
        header.addView(dot);

        TextView tag = new TextView(this);
        tag.setText(totalPending > 1 ? ("Kiln decision · 1 of " + totalPending) : "Kiln decision");
        tag.setTextColor(OPXY_ORANGE);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tag.setTypeface(interMedium());
        header.addView(tag);
        container.addView(header);

        TextView q = new TextView(this);
        q.setText(d.question);
        q.setTextColor(OPXY_INK);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        q.setTypeface(interSemiBold());
        q.setMaxLines(2);
        q.setEllipsize(TextUtils.TruncateAt.END);
        container.addView(q);

        if (d.context != null && !d.context.isEmpty()) {
            TextView ctxView = new TextView(this);
            ctxView.setText(d.context);
            ctxView.setTextColor(OPXY_SECONDARY);
            ctxView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            ctxView.setTypeface(interRegular());
            ctxView.setMaxLines(2);
            ctxView.setEllipsize(TextUtils.TruncateAt.END);
            ctxView.setPadding(0, dp(3), 0, 0);
            container.addView(ctxView);
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);

        if (!d.options.isEmpty()) {
            int max = Math.min(3, d.options.size());
            for (int i = 0; i < max; i++) {
                final FleetModels.KilnOption opt = d.options.get(i);
                row.addView(makeActionPill(
                        opt.label,
                        i == 0 ? R.drawable.bg_pill_approve : R.drawable.bg_pill_ghost,
                        i == 0 ? OPXY_GREEN : OPXY_INK,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                answerKiln(d, opt.value);
                            }
                        }));
            }
        } else {
            row.addView(makeActionPill("Approve", R.drawable.bg_pill_approve,
                    OPXY_GREEN, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            answerKiln(d, "approve");
                        }
                    }));
            row.addView(makeActionPill("Deny", R.drawable.bg_pill_ghost,
                    OPXY_RED, new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            answerKiln(d, "reject");
                        }
                    }));
        }
        container.addView(row);
    }

    private void populateBlockedSessionCard(
            final LinearLayout container,
            final FleetModels.SessionInfo s,
            final String activeBaseUrl) {
        final boolean isError = "error".equalsIgnoreCase(s.status);
        final int accentColor = isError ? OPXY_RED : OPXY_ORANGE;
        final String slug = s.hostSlug(activeBaseUrl);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(4));

        View dot = new View(this);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
        dlp.setMarginEnd(dp(7));
        dot.setLayoutParams(dlp);
        dot.setBackground(teCircleLedDrawable(accentColor));
        header.addView(dot);

        TextView tag = new TextView(this);
        tag.setText((isError ? "Session error · " : "Needs approval · ") + slug);
        tag.setTextColor(accentColor);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tag.setTypeface(interMedium());
        header.addView(tag);
        container.addView(header);

        TextView title = new TextView(this);
        title.setText(s.cleanTitle());
        title.setTextColor(OPXY_INK);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        title.setTypeface(interSemiBold());
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        container.addView(title);

        if (s.attentionMessage != null && !s.attentionMessage.trim().isEmpty()) {
            TextView msg = new TextView(this);
            msg.setText(s.attentionMessage.trim());
            msg.setTextColor(OPXY_SECONDARY);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            msg.setTypeface(interRegular());
            msg.setMaxLines(2);
            msg.setEllipsize(TextUtils.TruncateAt.END);
            msg.setPadding(0, dp(3), 0, 0);
            container.addView(msg);
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, 0);

        row.addView(makeActionPill("Approve", R.drawable.bg_pill_approve,
                OPXY_GREEN, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        approveSession(s);
                    }
                }));
        row.addView(makeActionPill("Deny", R.drawable.bg_pill_ghost,
                OPXY_RED, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        denySession(s);
                    }
                }));
        row.addView(makeActionPill("Open", R.drawable.bg_pill_ghost,
                OPXY_INK, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.click(LauncherActivity.this);
                        SessionWindowActivity.launchFromView(
                                LauncherActivity.this, s, activeBaseUrl, container);
                    }
                }));
        container.addView(row);

        container.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                SessionWindowActivity.launchFromView(
                        LauncherActivity.this, s, activeBaseUrl, container);
            }
        });
    }

    private void renderFleetPage(FleetModels.FleetSnapshot snap) {
        fleetHostsRow.removeAllViews();
        fleetKilnContainer.removeAllViews();
        fleetPortsContainer.removeAllViews();

        if (snap == null) {
            fleetPageSubtitle.setText("Connecting to fleet…");
            fleetKilnContainer.addView(makeQuietCard("Connecting to Kiln", "Waiting for fleet snapshot"));
            fleetPortsContainer.addView(makeQuietCard("No listening ports", "Dev servers appear automatically"));
            return;
        }

        int upCount = 0;
        for (FleetModels.HostInfo h : snap.hosts) {
            if (h.reachable) upCount++;
        }
        fleetPageSubtitle.setText(upCount + " hosts · "
                + snap.sessions.size() + " sessions · "
                + snap.ports.size() + " ports");

        // 1. Canonical Host Pills (bd · a3 · a1 · a2 · air · if)
        String[] canonicalOrder = new String[] { "bd", "a3", "a1", "a2", "air", "if" };
        Map<String, FleetModels.HostInfo> bySlug = new HashMap<>();
        for (FleetModels.HostInfo h : snap.hosts) {
            String slug = FleetModels.canonicalHostSlug(h.name, h.local, snap.activeBaseUrl);
            if (slug != null) {
                FleetModels.HostInfo prev = bySlug.get(slug);
                if (prev == null || (!prev.reachable && h.reachable)) {
                    bySlug.put(slug, h);
                }
            }
        }

        for (final String slug : canonicalOrder) {
            final FleetModels.HostInfo info = bySlug.get(slug);
            boolean reachable = info != null && info.reachable;
            int sessions = info != null ? info.sessionCount : 0;
            int attention = info != null ? info.attentionCount : 0;
            int spaceColor = activeThemePack.hostColor(slug);

            LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            int fillCol = reachable ? OPXY_SURFACE : OPXY_CARD;
            int strokeCol = attention > 0 ? OPXY_ORANGE : 0;
            pill.setBackground(teRippleRect(fillCol, strokeCol, 18f));
            pill.setPadding(dp(12), dp(8), dp(13), dp(8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            pill.setLayoutParams(lp);

            View dot = new View(this);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(6), dp(6));
            dlp.setMarginEnd(dp(7));
            dot.setLayoutParams(dlp);
            int dotCol = attention > 0 ? OPXY_ORANGE : (reachable ? spaceColor : OPXY_MUTED);
            dot.setBackground(teCircleLedDrawable(dotCol));
            pill.addView(dot);

            TextView lbl = new TextView(this);
            lbl.setText(sessions > 0 ? (slug + " · " + sessions) : slug);
            lbl.setTextColor(reachable ? OPXY_INK : OPXY_MUTED);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            lbl.setTypeface(interMedium());
            pill.addView(lbl);

            SpringAnimator.attachPressSpring(pill, 0.94f);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    showToast(slug + (reachable ? (" online · " + sessions + " sessions") : " offline"), !reachable);
                }
            });
            fleetHostsRow.addView(pill);
        }

        // 2. Kiln Decisions
        if (snap.kilnDecisions.isEmpty()) {
            String title = snap.kilnReachable ? "All clear" : "Kiln offline";
            String sub = snap.kilnReachable
                    ? (snap.kilnClaimsCount + " active claims · No votes pending")
                    : "Will reconnect automatically";
            fleetKilnContainer.addView(makeQuietCard(title, sub));
        } else {
            for (FleetModels.KilnDecision d : snap.kilnDecisions) {
                LinearLayout card = createAttentionCardContainer(true);
                populateKilnCard(card, d);
                fleetKilnContainer.addView(card);
            }
        }

        // 3. Live Port Mesh Cards
        int portCards = 0;
        for (final FleetModels.PortEntry p : snap.ports) {
            final String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
            if (url == null || url.isEmpty()) continue;
            String slug = FleetModels.canonicalHostSlug(p.host, false, snap.activeBaseUrl);
            String hostTag = slug != null ? slug : p.host;
            int hostAccent = activeThemePack.hostColor(hostTag);
            String title = ":" + p.port + (p.process.isEmpty() ? "" : " · " + p.process);
            String sub = hostTag + " · " + url;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 14f));
            card.setPadding(dp(14), dp(12), dp(12), dp(12));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(8);
            card.setLayoutParams(clp);

            FrameLayout iconWell = new FrameLayout(this);
            LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(36), dp(36));
            icLp.setMarginEnd(dp(12));
            iconWell.setLayoutParams(icLp);
            iconWell.setBackground(teCircle(OPXY_KEYCAP, 0));

            ImageView globe = new ImageView(this);
            FrameLayout.LayoutParams glp = new FrameLayout.LayoutParams(dp(17), dp(17));
            glp.gravity = Gravity.CENTER;
            globe.setLayoutParams(glp);
            globe.setImageResource(R.drawable.ic_globe);
            globe.setImageTintList(ColorStateList.valueOf(hostAccent));
            iconWell.addView(globe);
            card.addView(iconWell);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView t = new TextView(this);
            t.setText(title);
            t.setTextColor(OPXY_INK);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(t);

            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextColor(OPXY_SECONDARY);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            s.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            s.setMaxLines(1);
            s.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            col.addView(s);
            card.addView(col);

            final String pinTitle = !p.process.isEmpty() ? p.process : (":" + p.port);
            TextView pinBtn = new TextView(this);
            pinBtn.setText("Pin");
            pinBtn.setTextColor(OPXY_INK);
            pinBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            pinBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pinBtn.setBackground(teRippleRect(OPXY_KEYCAP, 0, 14f));
            pinBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pinLp.setMarginStart(dp(8));
            pinBtn.setLayoutParams(pinLp);
            SpringAnimator.attachPressSpring(pinBtn, 0.92f);
            pinBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    BridgePrefs.addWebApp(LauncherActivity.this, pinTitle, url);
                    Haptics.approve(LauncherActivity.this);
                    rebuildHomeItems();
                    showToast("Pinned " + pinTitle, false);
                }
            });
            card.addView(pinBtn);

            SpringAnimator.attachPressSpring(card, 0.97f);
            final String cardTitle = title;
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(LauncherActivity.this);
                    WebAppWindowActivity.launch(LauncherActivity.this, cardTitle, url, v);
                }
            });
            fleetPortsContainer.addView(card);
            portCards++;
        }
        if (portCards == 0) {
            fleetPortsContainer.addView(makeQuietCard(
                    "No listening ports", "Dev servers across the tailnet appear here"));
        }
    }

    private View makeQuietCard(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 14f));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(OPXY_INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        t.setTypeface(interMedium());
        card.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(OPXY_SECONDARY);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        s.setTypeface(interRegular());
        s.setPadding(0, dp(3), 0, 0);
        card.addView(s);
        return card;
    }

    private TextView makeActionPill(String label, int bgRes, int textColor, View.OnClickListener click) {
        boolean isPrimary = (bgRes == R.drawable.bg_pill_approve
                || bgRes == R.drawable.bg_m3_chip_active
                || bgRes == R.drawable.bg_pill_filter_active);
        int fill = isPrimary ? (bgRes == R.drawable.bg_pill_approve ? OPXY_GREEN : OPXY_ORANGE) : OPXY_KEYCAP;
        int stroke = isPrimary ? 0 : OPXY_HAIRLINE;
        int fg = isPrimary ? OPXY_INVERSE : textColor;

        TextView pill = new TextView(this);
        pill.setText(label);
        pill.setTextColor(fg);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        pill.setTypeface(interMedium());
        pill.setBackground(teRippleRect(fill, stroke, 18f));
        pill.setPadding(dp(15), dp(7), dp(15), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(8));
        pill.setLayoutParams(lp);
        SpringAnimator.attachPressSpring(pill, 0.93f);
        pill.setOnClickListener(click);
        return pill;
    }

    // -------------------------------------------------------------------------
    // Material 3 Expressive Bottom Sheets (Zero AlertDialogs!)
    // -------------------------------------------------------------------------

    private void showSessionShortcutMenu(final FleetModels.SessionInfo s, final View anchorView) {
        final String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
        final String key = s.uniqueKey();
        final boolean expanded = BridgePrefs.isSessionExpanded(this, key);
        List<String> topKeys = currentTopLevelSessionKeys();
        int idx = topKeys.indexOf(key);

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                expanded ? "Collapse to Icon" : "Expand to Live Card",
                expanded
                        ? "Remove live terminal card from Home strip"
                        : "Stream live libghostty-vt output right on Home",
                expanded ? R.drawable.ic_close : R.drawable.ic_terminal,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean nowExpanded = toggleExpandedSessionWithPrune(key);
                        Haptics.tick(LauncherActivity.this);
                        renderLiveCards(true);
                        rebuildHomeItems();
                        showToast(nowExpanded
                                ? ("Live card active: " + s.cleanTitle())
                                : ("Collapsed " + s.cleanTitle()), false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Open Window",
                "Instant 0ms pooled libghostty session",
                R.drawable.ic_terminal,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        SessionWindowActivity.launchFromView(LauncherActivity.this, s, baseUrl, anchorView);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Open Split-Screen",
                "Launch side-by-side in Android Split-Screen",
                R.drawable.ic_split,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        SessionWindowActivity.launchSplitAdjacent(LauncherActivity.this, s, baseUrl);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Approve (send y)",
                "Confirm pending tool or prompt",
                R.drawable.ic_check,
                R.color.status_ok,
                new Runnable() {
                    @Override
                    public void run() {
                        approveSession(s);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Beam to Desktop",
                "Focus session tile on Niri desktop",
                R.drawable.ic_beam,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        beamSession(s);
                    }
                }));

        if (idx > 0) {
            items.add(new M3BottomSheet.ActionItem(
                    "Move Earlier",
                    "Shift earlier in your Home grid",
                    R.drawable.ic_arrow_back,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            moveSessionOrder(key, -1);
                        }
                    }));
        }
        if (idx >= 0 && idx < topKeys.size() - 1) {
            items.add(new M3BottomSheet.ActionItem(
                    "Move Later",
                    "Shift later in your Home grid",
                    R.drawable.ic_chevron_right,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            moveSessionOrder(key, +1);
                        }
                    }));
        }

        items.add(new M3BottomSheet.ActionItem(
                "Add to Folder…",
                "Organize into a frosted Material You folder",
                R.drawable.ic_apps,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddToFolderSheet(key, s.cleanTitle());
                    }
                }));

        items.add(new M3BottomSheet.ActionItem(
                "Open full PTY in Chompy",
                "Hand off pane to Chompy client",
                R.drawable.ic_globe,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        ChompyLauncher.openSession(LauncherActivity.this, s);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Send Interrupt (^C)",
                "Send SIGINT to active command",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        interruptSession(s);
                    }
                }));

        M3BottomSheet.showActions(
                this,
                s.cleanTitle(),
                s.resolvedHostName(baseUrl) + " · " + s.status,
                items);
    }

    private void showAppPinSheet(final AppCatalog.AppEntry app, boolean fromHomeGrid) {
        final boolean currentlyPinned = BridgePrefs.isPinnedHomePackage(this, app.packageName);
        final boolean currentlyHidden = BridgePrefs.getHiddenPackages(this).contains(app.packageName);
        List<String> pinnedPkgs = BridgePrefs.getPinnedHomePackages(this);
        int idx = pinnedPkgs.indexOf(app.packageName);

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();

        // 1. Unread Notifications Peek (up to 2 recent + inline Quick Reply)
        List<BadgeNotificationListener.NotifSummary> notifs =
                BadgeNotificationListener.getNotificationsForPackage(app.packageName);
        if (notifs != null && !notifs.isEmpty()) {
            int maxNotifs = Math.min(2, notifs.size());
            for (int i = 0; i < maxNotifs; i++) {
                final BadgeNotificationListener.NotifSummary ns = notifs.get(i);
                if (ns == null) continue;
                String nTitle = (ns.title != null && !ns.title.trim().isEmpty())
                        ? ns.title.trim() : app.label;
                String nBody = (ns.text != null && !ns.text.trim().isEmpty())
                        ? ns.text.trim() : "Unread notification";
                items.add(new M3BottomSheet.ActionItem(
                        "• " + nTitle,
                        nBody,
                        R.drawable.ic_send,
                        R.color.m3_primary,
                        new Runnable() {
                            @Override
                            public void run() {
                                if (ns.contentIntent != null) {
                                    try {
                                        ns.contentIntent.send(
                                                LauncherActivity.this,
                                                0,
                                                null,
                                                null,
                                                null,
                                                null,
                                                BadgeNotificationListener.buildBalAllowedOptions());
                                        return;
                                    } catch (PendingIntent.CanceledException ignored) {
                                    } catch (Exception ignored) {}
                                }
                                launchAndroidApp(app);
                            }
                        }));
                if (ns.replyAction != null && ns.replyRemoteInput != null) {
                    items.add(new M3BottomSheet.ActionItem(
                            "Quick Reply…",
                            "Reply to " + nTitle,
                            R.drawable.ic_send,
                            R.color.status_ok,
                            new Runnable() {
                                @Override
                                public void run() {
                                    showQuickReplyDialog(ns);
                                }
                            }));
                }
            }
        }

        // 2. Real Android App Shortcuts (up to 4)
        List<ShortcutInfo> shortcuts = AppShortcutsHelper.getShortcutsForPackage(this, app.packageName, 4);
        if (shortcuts != null && !shortcuts.isEmpty()) {
            for (final ShortcutInfo sc : shortcuts) {
                if (sc == null) continue;
                CharSequence rawLabel = sc.getShortLabel();
                if (rawLabel == null || rawLabel.length() == 0) rawLabel = sc.getLongLabel();
                String scLabel = rawLabel != null ? rawLabel.toString().trim() : "Shortcut";
                if (scLabel.isEmpty()) scLabel = "Shortcut";
                items.add(new M3BottomSheet.ActionItem(
                        scLabel,
                        "App shortcut",
                        R.drawable.ic_chevron_right,
                        R.color.m3_primary,
                        new Runnable() {
                            @Override
                            public void run() {
                                closeDrawer();
                                BridgePrefs.recordAppLaunch(LauncherActivity.this, app.packageName);
                                if (!AppShortcutsHelper.launchShortcut(LauncherActivity.this, sc, null)) {
                                    launchAndroidApp(app);
                                }
                            }
                        }));
            }
        }

        // 3. Pair Side-by-Side (1-Tap Fold App Pair)
        items.add(new M3BottomSheet.ActionItem(
                "Pair Side-by-Side…",
                "Create a 1-tap Fold App Pair with " + app.label,
                R.drawable.ic_split,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showCreateAppPairFlow(app);
                    }
                }));

        // 4. Pin / Unpin to Home
        items.add(new M3BottomSheet.ActionItem(
                currentlyPinned ? "Unpin from Home" : "Pin to Home",
                currentlyPinned
                        ? "Remove from your Home grid"
                        : "Show alongside your Rex sessions on Home",
                currentlyPinned ? R.drawable.ic_close : R.drawable.ic_plus,
                currentlyPinned ? R.color.m3_error : R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean pinned = BridgePrefs.togglePinnedHomePackage(LauncherActivity.this, app.packageName);
                        Haptics.tick(LauncherActivity.this);
                        rebuildPinnedHomeApps();
                        showToast(pinned ? ("Pinned " + app.label + " to Home")
                                : ("Unpinned " + app.label), false);
                    }
                }));

        if (fromHomeGrid && currentlyPinned && idx > 0) {
            items.add(new M3BottomSheet.ActionItem(
                    "Move Earlier",
                    "Shift earlier among pinned apps",
                    R.drawable.ic_arrow_back,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            movePinnedAppOrder(app.packageName, -1);
                        }
                    }));
        }
        if (fromHomeGrid && currentlyPinned && idx >= 0 && idx < pinnedPkgs.size() - 1) {
            items.add(new M3BottomSheet.ActionItem(
                    "Move Later",
                    "Shift later among pinned apps",
                    R.drawable.ic_chevron_right,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            movePinnedAppOrder(app.packageName, +1);
                        }
                    }));
        }

        // 5. Add to Folder
        items.add(new M3BottomSheet.ActionItem(
                "Add to Folder…",
                "Organize into a Material You folder",
                R.drawable.ic_apps,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddToFolderSheet(app.packageName, app.label);
                    }
                }));

        // 6. Hide / Unhide from Drawer
        items.add(new M3BottomSheet.ActionItem(
                currentlyHidden ? "Show in Drawer" : "Hide from Drawer",
                currentlyHidden
                        ? "Restore to the All Apps grid"
                        : "Hide from App Drawer (still searchable)",
                R.drawable.ic_tune,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.setPackageHidden(LauncherActivity.this, app.packageName, !currentlyHidden);
                        Haptics.tick(LauncherActivity.this);
                        rebuildDrawerBrowseUi();
                        showToast(currentlyHidden
                                ? ("Restored " + app.label)
                                : ("Hidden " + app.label + " from Drawer"), false);
                    }
                }));

        // 7. App Info
        items.add(new M3BottomSheet.ActionItem(
                "App Info",
                app.packageName,
                R.drawable.ic_more,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Intent info = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            info.setData(Uri.parse("package:" + app.packageName));
                            info.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(info);
                        } catch (Exception ignored) {
                            showToast("Unable to open App Info", true);
                        }
                    }
                }));

        int badgeCount = BadgeNotificationListener.getBadgeCount(app.packageName);
        String subtitle = badgeCount > 0
                ? (badgeCount + (badgeCount == 1 ? " unread notification · " : " unread notifications · ") + app.packageName)
                : app.packageName;
        M3BottomSheet.showActions(this, app.label, subtitle, items);
    }

    private void showQuickReplyDialog(final BadgeNotificationListener.NotifSummary summary) {
        if (summary == null) return;
        dismissActivePopover();
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(0x00000000));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.45f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
        }

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(0, 0, 0, ime.bottom);
                return insets;
            }
        });
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        int cardW = Math.min(screenWidthPx() - dp(48), dp(350));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 20f));
        card.setElevation(dp(8));
        card.setClickable(true);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView titleTv = new TextView(this);
        titleTv.setText("Reply to " + (summary.title != null && !summary.title.isEmpty()
                ? summary.title : "message"));
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(titleTv);

        if (summary.text != null && !summary.text.isEmpty()) {
            TextView ctxTv = new TextView(this);
            ctxTv.setText(summary.text);
            ctxTv.setTextColor(OPXY_SECONDARY);
            ctxTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            ctxTv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            ctxTv.setMaxLines(2);
            ctxTv.setEllipsize(TextUtils.TruncateAt.END);
            ctxTv.setPadding(0, dp(4), 0, 0);
            card.addView(ctxTv);
        }

        final EditText input = new EditText(this);
        input.setHint("Write a reply…");
        input.setTextColor(OPXY_INK);
        input.setHintTextColor(OPXY_MUTED);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setBackground(teRect(OPXY_KEYCAP, OPXY_HAIRLINE, 12f));
        input.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        inLp.topMargin = dp(12);
        inLp.bottomMargin = dp(16);
        input.setLayoutParams(inLp);
        card.addView(input);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.addView(makeActionPill("Cancel", R.drawable.bg_pill_ghost,
                OPXY_SECONDARY, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        dialog.dismiss();
                    }
                }));

        final Runnable sendAction = new Runnable() {
            @Override
            public void run() {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) {
                    Haptics.error(LauncherActivity.this);
                    return;
                }
                hideKeyboard(input);
                dialog.dismiss();
                boolean sent = BadgeNotificationListener.sendQuickReply(LauncherActivity.this, summary, text);
                if (sent) {
                    Haptics.approve(LauncherActivity.this);
                    showToast("Reply sent", false);
                } else {
                    Haptics.error(LauncherActivity.this);
                    showToast("Quick reply unavailable", true);
                }
            }
        };

        btnRow.addView(makeActionPill("Send", R.drawable.bg_m3_chip_active,
                OPXY_ORANGE, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        sendAction.run();
                    }
                }));
        card.addView(btnRow);

        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEND
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    sendAction.run();
                    return true;
                }
                return false;
            }
        });

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        dialog.show();
        input.requestFocus();
    }

    private void showAddMenuSheet() {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "New Rex Session",
                "Spawn an agent session on any fleet host",
                R.drawable.ic_terminal,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        showSpawnSheet();
                    }
                }));
        int pinnedWidgetCount = widgetHost != null ? widgetHost.getPinnedWidgetCount() : 0;
        items.add(new M3BottomSheet.ActionItem(
                "Add Widget",
                "Pin a live Android widget to your Home screen",
                R.drawable.ic_apps,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        if (widgetHost != null) {
                            widgetHost.showWidgetPickerSheet();
                        }
                    }
                }));
        if (pinnedWidgetCount > 0) {
            items.add(new M3BottomSheet.ActionItem(
                    "Manage / Remove Widgets",
                    pinnedWidgetCount + " pinned · 1-tap remove or clear all",
                    R.drawable.ic_close,
                    R.color.m3_error,
                    new Runnable() {
                        @Override
                        public void run() {
                            if (widgetHost != null) {
                                widgetHost.showManageWidgetsSheet();
                            }
                        }
                    }));
        }
        boolean airPlayLive = AirPlayBridge.anyActive(this);
        String airPlaySub = airPlayLive
                ? ("LIVE · " + AirPlayBridge.activeSummary(this))
                : (AirPlayBridge.installedCount(this) + "/3 ready · CastBridge · Kite · AirPlay Server");
        items.add(new M3BottomSheet.ActionItem(
                "AirPlay (TX / RX)",
                airPlaySub,
                R.drawable.ic_beam,
                airPlayLive ? R.color.m3_primary : R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        AirPlayBridge.showSheet(LauncherActivity.this);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Pin Web App (URL)",
                "Open any URL as a standalone Recents window",
                R.drawable.ic_globe,
                R.color.status_ok,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddWebAppDialog();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Create Fold App Pair",
                "Launch 2 Android apps side-by-side in 1 tap",
                R.drawable.ic_split,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        showCreateAppPairFlow(null);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Customize Home…",
                "Themed icons, notification badges, hidden apps",
                R.drawable.ic_tune,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        showHomeCustomizeSheet();
                    }
                }));
        M3BottomSheet.showActions(this, "Add to Home", "Sessions, widgets, web apps & Fold pairs", items);
    }

    private void showHomeCustomizeSheet() {
        final String currentSurface = BridgePrefs.getWallpaperStyle(this);
        final ThemePackRegistry.Pack currentPack = ThemePackRegistry.resolve(BridgePrefs.getThemePack(this));
        final boolean themeSyncOn = BridgePrefs.isThemeSyncEnabled(this);
        final boolean themedOn = BridgePrefs.isThemedIconsEnabled(this);
        final boolean notifGranted = BadgeNotificationListener.isNotificationAccessGranted(this);
        final boolean notifConnected = BadgeNotificationListener.isConnected();
        final boolean mirrorOn = BridgePrefs.isNotificationMirroringEnabled(this);
        final boolean autoOtpOn = BridgePrefs.isAutoOtpForwardEnabled(this);
        final String lanFastUrl = BridgePrefs.getLanFastUrl(this);
        ContinuityClient.ContinuityState cachedContinuity = ContinuityClient.getCachedState();
        final int ringCount = cachedContinuity != null ? cachedContinuity.clipboardHistory.size() : 0;

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Theme pack",
                currentPack.label + " · " + currentPack.mode
                        + (themeSyncOn ? " · Syncs with desktop" : " · Pixel only"),
                R.drawable.ic_tune,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        showThemePackPickerDialog();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Hardware surface",
                OpWallpaperView.displayName(currentSurface) + " · " + currentPack.label + " backdrop",
                R.drawable.ic_tune,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showHardwareSurfaceSheet();
                    }
                }));

        int pinnedWidgetCount = widgetHost != null ? widgetHost.getPinnedWidgetCount() : 0;
        items.add(new M3BottomSheet.ActionItem(
                "Add widget",
                pinnedWidgetCount + " widgets pinned",
                R.drawable.ic_plus,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        if (widgetHost != null) {
                            widgetHost.showWidgetPickerSheet();
                        }
                    }
                }));
        if (pinnedWidgetCount > 0) {
            items.add(new M3BottomSheet.ActionItem(
                    "Manage widgets",
                    pinnedWidgetCount + " pinned · remove or clear all",
                    R.drawable.ic_close,
                    R.color.m3_error,
                    new Runnable() {
                        @Override
                        public void run() {
                            if (widgetHost != null) {
                                widgetHost.showManageWidgetsSheet();
                            }
                        }
                    }));
        }
        boolean airPlayLive = AirPlayBridge.anyActive(this);
        String airPlaySub = airPlayLive
                ? ("Active · " + AirPlayBridge.activeSummary(this))
                : (AirPlayBridge.installedCount(this) + " of 3 available · Fleet remote");
        items.add(new M3BottomSheet.ActionItem(
                "AirPlay",
                airPlaySub,
                R.drawable.ic_beam,
                airPlayLive ? R.color.m3_primary : R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        AirPlayBridge.showSheet(LauncherActivity.this);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Add web app",
                "Pin a standalone URL window to Home",
                R.drawable.ic_globe,
                R.color.status_ok,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddWebAppDialog();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Create app pair",
                "One-tap side-by-side launch on Pixel Fold",
                R.drawable.ic_split,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showCreateAppPairFlow(null);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Monochrome keycaps",
                themedOn ? "On · etched Bone Ink hardware tiles" : "Off · full-color framed keycaps",
                R.drawable.ic_tune,
                themedOn ? R.color.m3_primary : R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean next = !themedOn;
                        BridgePrefs.setThemedIconsEnabled(LauncherActivity.this, next);
                        ThemedIconFactory.clearCache();
                        Haptics.tick(LauncherActivity.this);
                        prewarmHomeAndDockIconsAsync();
                        rebuildHomeItems();
                        if (!currentDockApps.isEmpty()) {
                            renderDock(currentDockApps);
                        }
                        rebuildDrawerBrowseUi();
                        showToast(next ? "Monochrome keycaps on" : "Full-color keycaps on", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Notification Badges Setup",
                notifConnected
                        ? "Connected · badges, quick reply & media controls active"
                        : (notifGranted ? "Granted · reconnecting listener" : "Tap to enable Notification Access"),
                R.drawable.ic_check,
                notifConnected ? R.color.status_ok : R.color.status_blocked,
                new Runnable() {
                    @Override
                    public void run() {
                        try {
                            Intent intent = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(intent);
                        } catch (Exception ignored) {
                            showToast("Open Android Settings → Notification access", false);
                        }
                    }
                }));

        items.add(new M3BottomSheet.ActionItem(
                "Mirror Notifications to Desktop",
                mirrorOn ? "Enabled · phone alerts & quick reply synced" : "Off · tap to enable desktop mirroring",
                R.drawable.ic_beam,
                mirrorOn ? R.color.status_ok : R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean next = !mirrorOn;
                        BridgePrefs.setNotificationMirroringEnabled(LauncherActivity.this, next);
                        if (!next) {
                            ContinuityClient.clearMirroredNotificationsAsync(LauncherActivity.this);
                        }
                        Haptics.tick(LauncherActivity.this);
                        showToast(next ? "Notification mirroring enabled" : "Notification mirroring off", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Auto-Forward 2FA OTP to Desktop",
                autoOtpOn ? "Enabled · 2FA codes copied to desktop automatically" : "Off · tap to auto-forward 2FA codes",
                R.drawable.ic_check,
                autoOtpOn ? R.color.m3_primary : R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean next = !autoOtpOn;
                        BridgePrefs.setAutoOtpForwardEnabled(LauncherActivity.this, next);
                        Haptics.tick(LauncherActivity.this);
                        showToast(next ? "Auto-forward 2FA OTP enabled" : "Auto-forward 2FA OTP off", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "LAN Fast-Path URL…",
                !lanFastUrl.isEmpty()
                        ? lanFastUrl
                        : "Optional local Wi-Fi URL for <2ms handoff",
                R.drawable.ic_tune,
                !lanFastUrl.isEmpty() ? R.color.m3_tertiary : R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        showLanFastUrlDialog();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Pull Clipboard Ring",
                ringCount > 0
                        ? (ringCount + " items synced · tap to refresh & browse")
                        : "Sync 15-item universal clipboard ring",
                R.drawable.ic_clipboard,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        pullClipboardRingAsync();
                    }
                }));

        List<String> missingPerms = collectMissingOptionalPermissions();
        if (!missingPerms.isEmpty()) {
            final String[] permArr = missingPerms.toArray(new String[0]);
            items.add(new M3BottomSheet.ActionItem(
                    "Enable Calendar, Contacts & Photos",
                    "Powers At-a-Glance meetings and Spotlight search",
                    R.drawable.ic_search,
                    R.color.m3_primary,
                    new Runnable() {
                        @Override
                        public void run() {
                            requestPermissions(permArr, REQ_OPTIONAL_PERMS);
                        }
                    }));
        }

        Set<String> hidden = BridgePrefs.getHiddenPackages(this);
        if (!hidden.isEmpty()) {
            items.add(new M3BottomSheet.ActionItem(
                    "Hidden Apps (" + hidden.size() + ")",
                    "Manage apps hidden from the App Drawer",
                    R.drawable.ic_apps,
                    R.color.m3_on_surface_variant,
                    new Runnable() {
                        @Override
                        public void run() {
                            showHiddenAppsSheet();
                        }
                    }));
        }

        M3BottomSheet.showActions(this, "Customize Home", "Rex Launcher", items);
    }

    private void showThemePackPickerDialog() {
        dismissActivePopover();
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setBackgroundColor(0xB3000000);
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        final LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(14), dp(20), dp(20));
        sheet.setClickable(true);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.BOTTOM;
        slp.setMargins(dp(12), dp(12), dp(12), dp(18));
        backdrop.addView(sheet, slp);

        final Runnable[] renderSheet = new Runnable[1];
        renderSheet[0] = new Runnable() {
            @Override
            public void run() {
                sheet.removeAllViews();
                ThemePackRegistry.Pack active = ThemePackRegistry.resolve(
                        BridgePrefs.getThemePack(LauncherActivity.this));
                boolean syncEnabled = BridgePrefs.isThemeSyncEnabled(LauncherActivity.this);

                sheet.setBackground(teRect(active.surfacePanel, active.hairline, 22f));

                // Top hardware handle
                View handle = new View(LauncherActivity.this);
                LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(36), dp(4));
                hlp.gravity = Gravity.CENTER_HORIZONTAL;
                hlp.bottomMargin = dp(14);
                handle.setLayoutParams(hlp);
                handle.setBackground(teRect(active.hairline, 0, 2f));
                sheet.addView(handle);

                // Header row: Title + Sync toggle pill
                LinearLayout headerRow = new LinearLayout(LauncherActivity.this);
                headerRow.setOrientation(LinearLayout.HORIZONTAL);
                headerRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                headLp.bottomMargin = dp(14);
                headerRow.setLayoutParams(headLp);

                LinearLayout titleCol = new LinearLayout(LauncherActivity.this);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                titleCol.setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView titleTv = new TextView(LauncherActivity.this);
                titleTv.setText("Theme pack");
                titleTv.setTextColor(active.inkPrimary);
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
                titleTv.setTypeface(interSemiBold());
                titleCol.addView(titleTv);

                TextView subTv = new TextView(LauncherActivity.this);
                subTv.setText(active.label + " · " + active.mode
                        + (syncEnabled ? " · Desktop sync on" : " · Local only"));
                subTv.setTextColor(active.inkMuted);
                subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                subTv.setTypeface(interRegular());
                titleCol.addView(subTv);
                headerRow.addView(titleCol);

                TextView syncPill = new TextView(LauncherActivity.this);
                syncPill.setText(syncEnabled ? "Sync · On" : "Sync · Off");
                syncPill.setTextColor(syncEnabled ? active.inkInverse : active.inkMuted);
                syncPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                syncPill.setTypeface(interMedium());
                syncPill.setPadding(dp(12), dp(6), dp(12), dp(6));
                syncPill.setBackground(teRippleRect(
                        syncEnabled ? active.accentPrimary : active.surfaceElevated,
                        syncEnabled ? 0 : active.hairline,
                        16f));
                SpringAnimator.attachPressSpring(syncPill, 0.94f);
                syncPill.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        boolean nextSync = !BridgePrefs.isThemeSyncEnabled(LauncherActivity.this);
                        BridgePrefs.setThemeSyncEnabled(LauncherActivity.this, nextSync);
                        Haptics.tick(LauncherActivity.this);
                        renderSheet[0].run();
                        showToast(nextSync ? "Desktop theme sync on" : "Desktop theme sync off", false);
                    }
                });
                headerRow.addView(syncPill);
                sheet.addView(headerRow);

                // 2-column grid of all 6 canonical hardware theme packs
                List<ThemePackRegistry.Pack> packs = ThemePackRegistry.allPacks();
                for (int i = 0; i < packs.size(); i += 2) {
                    LinearLayout row = new LinearLayout(LauncherActivity.this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = dp(8);
                    row.setLayoutParams(rlp);

                    for (int col = 0; col < 2; col++) {
                        int idx = i + col;
                        if (idx >= packs.size()) {
                            View spacer = new View(LauncherActivity.this);
                            row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
                            continue;
                        }
                        final ThemePackRegistry.Pack candidate = packs.get(idx);
                        boolean selected = candidate.id.equals(active.id);

                        LinearLayout card = new LinearLayout(LauncherActivity.this);
                        card.setOrientation(LinearLayout.VERTICAL);
                        card.setPadding(dp(12), dp(11), dp(12), dp(11));
                        card.setBackground(teRippleRect(
                                candidate.surfaceCanvas,
                                selected ? candidate.accentPrimary : candidate.hairline,
                                14f));
                        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                        if (col == 0) {
                            clp.setMarginEnd(dp(8));
                        }
                        card.setLayoutParams(clp);

                        // Top row: Hardware swatch dots + active indicator
                        LinearLayout swatchRow = new LinearLayout(LauncherActivity.this);
                        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
                        swatchRow.setGravity(Gravity.CENTER_VERTICAL);
                        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        swLp.bottomMargin = dp(8);
                        swatchRow.setLayoutParams(swLp);

                        int[] swatches = new int[] {
                                candidate.accentPrimary,
                                candidate.accentSecondary,
                                candidate.accentTertiary,
                                candidate.surfaceElevated
                        };
                        for (int swColor : swatches) {
                            View dot = new View(LauncherActivity.this);
                            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
                            dlp.setMarginEnd(dp(5));
                            dot.setLayoutParams(dlp);
                            dot.setBackground(teCircle(swColor, candidate.hairline));
                            swatchRow.addView(dot);
                        }

                        View flex = new View(LauncherActivity.this);
                        swatchRow.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));

                        if (selected) {
                            TextView activeBadge = new TextView(LauncherActivity.this);
                            activeBadge.setText("●");
                            activeBadge.setTextColor(candidate.accentPrimary);
                            activeBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                            swatchRow.addView(activeBadge);
                        }
                        card.addView(swatchRow);

                        TextView nameTv = new TextView(LauncherActivity.this);
                        nameTv.setText(candidate.shortLabel);
                        nameTv.setTextColor(candidate.inkPrimary);
                        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                        nameTv.setTypeface(interSemiBold());
                        nameTv.setMaxLines(1);
                        nameTv.setEllipsize(TextUtils.TruncateAt.END);
                        card.addView(nameTv);

                        TextView modeTv = new TextView(LauncherActivity.this);
                        modeTv.setText(candidate.mode + " · " + candidate.wallpaperPattern.replace('-', ' '));
                        modeTv.setTextColor(candidate.inkMuted);
                        modeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                        modeTv.setTypeface(interRegular());
                        modeTv.setMaxLines(1);
                        modeTv.setEllipsize(TextUtils.TruncateAt.END);
                        card.addView(modeTv);

                        SpringAnimator.attachPressSpring(card, 0.95f);
                        card.setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                selectThemePackFromPicker(candidate);
                                renderSheet[0].run();
                            }
                        });
                        row.addView(card);
                    }
                    sheet.addView(row);
                }

                // Bottom row: Done keycap
                TextView doneBtn = new TextView(LauncherActivity.this);
                doneBtn.setText("Done");
                doneBtn.setTextColor(active.inkPrimary);
                doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                doneBtn.setTypeface(interMedium());
                doneBtn.setGravity(Gravity.CENTER);
                doneBtn.setPadding(dp(16), dp(10), dp(16), dp(10));
                doneBtn.setBackground(teRippleRect(active.surfaceElevated, active.hairline, 14f));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.topMargin = dp(4);
                doneBtn.setLayoutParams(dlp);
                SpringAnimator.attachPressSpring(doneBtn, 0.96f);
                doneBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        dialog.dismiss();
                    }
                });
                sheet.addView(doneBtn);
            }
        };

        renderSheet[0].run();
        dialog.setContentView(backdrop);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
        }
        dialog.show();
    }

    private void selectThemePackFromPicker(final ThemePackRegistry.Pack selected) {
        if (selected == null) return;
        Haptics.click(this);
        final long nowSec = System.currentTimeMillis() / 1000L;
        final String density = BridgePrefs.getThemeDensity(this);
        final String shader = BridgePrefs.getThemeShader(this);
        BridgePrefs.saveThemeState(this, selected.id, density, shader, nowSec);
        applyThemePack(selected);
        FleetWidgetProvider.updateAllWidgets(this, currentSnapshot);

        final boolean syncEnabled = BridgePrefs.isThemeSyncEnabled(this);
        showToast("Theme · " + selected.label + (syncEnabled ? " · Syncing" : ""), false);

        if (syncEnabled) {
            FleetClient.runAsync(new Runnable() {
                @Override
                public void run() {
                    final FleetModels.ActionResult res = FleetClient.pushTheme(
                            LauncherActivity.this, selected.id, selected.mode, density);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            if (res != null && res.ok) {
                                Haptics.approve(LauncherActivity.this);
                                showToast("Theme · " + selected.label + " · Synced", false);
                            }
                        }
                    });
                }
            });
        }
    }

    private void showHardwareSurfaceSheet() {
        final String current = BridgePrefs.getWallpaperStyle(this);
        final String[][] modes = new String[][] {
                { OpWallpaperView.STYLE_BRAUN, "Braun grille", "Micro-perforated speaker dot matrix on pack canvas" },
                { OpWallpaperView.STYLE_CARBON, "Matte carbon", "Anodized carbon finish with subtle top-down light and grain" },
                { OpWallpaperView.STYLE_GRID, "OP-XY grid", "Precision coordinate crosshairs with accent registration mark" },
                { OpWallpaperView.STYLE_SYSTEM, "System wallpaper", "Show Android wallpaper cleanly behind dark scrim" }
        };

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final String[] mode : modes) {
            final String styleKey = mode[0];
            final String label = mode[1];
            final String desc = mode[2];
            final boolean selected = styleKey.equals(current);
            items.add(new M3BottomSheet.ActionItem(
                    label,
                    selected ? ("Active · " + desc) : desc,
                    selected ? R.drawable.ic_check : R.drawable.ic_tune,
                    selected ? R.color.m3_primary : 0,
                    new Runnable() {
                        @Override
                        public void run() {
                            BridgePrefs.setWallpaperStyle(LauncherActivity.this, styleKey);
                            if (rootLayout != null) {
                                if (OpWallpaperView.STYLE_SYSTEM.equals(styleKey)) {
                                    rootLayout.setBackgroundResource(R.drawable.bg_launcher_scrim);
                                } else {
                                    rootLayout.setBackgroundColor(OPXY_BLACK);
                                }
                            }
                            if (opWallpaperView != null) {
                                opWallpaperView.setStyle(styleKey);
                            }
                            Haptics.tick(LauncherActivity.this);
                            showToast("Surface · " + label, false);
                        }
                    }));
        }

        M3BottomSheet.showActions(
                this,
                "Hardware surface",
                "Current · " + OpWallpaperView.displayName(current),
                items);
    }

    private void pullClipboardRingAsync() {
        showToast("Syncing clipboard ring…", false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final ContinuityClient.ContinuityState state =
                        ContinuityClient.fetchState(LauncherActivity.this);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (state == null) {
                            Haptics.error(LauncherActivity.this);
                            showToast("Could not reach continuity daemon", true);
                            return;
                        }
                        onContinuityStateUpdated();
                        int count = state.clipboardHistory.size();
                        Haptics.approve(LauncherActivity.this);
                        if (count == 0) {
                            showToast("Clipboard ring is empty", false);
                            return;
                        }
                        showToast("Synced " + count + " clipboard item" + (count == 1 ? "" : "s"), false);
                        openDrawer(true);
                        if (drawerSearch != null) {
                            drawerSearch.setText("clip");
                            drawerSearch.setSelection(drawerSearch.getText().length());
                        }
                    }
                });
            }
        });
    }

    private void showLanFastUrlDialog() {
        dismissActivePopover();
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(0x00000000));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.45f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
        }

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(0, 0, 0, ime.bottom);
                return insets;
            }
        });
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        int cardW = Math.min(screenWidthPx() - dp(48), dp(350));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 20f));
        card.setElevation(dp(8));
        card.setClickable(true);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView titleTv = new TextView(this);
        titleTv.setText("LAN fast-path");
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(titleTv);

        TextView hintTv = new TextView(this);
        hintTv.setText("Tried first on Wi-Fi (800ms timeout) before Tailscale. Blank disables.");
        hintTv.setTextColor(OPXY_SECONDARY);
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        hintTv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(4);
        card.addView(hintTv, hintLp);

        final EditText urlInput = new EditText(this);
        urlInput.setText(BridgePrefs.getLanFastUrl(this));
        urlInput.setHint("https://workstation.example.ts.net:7444");
        urlInput.setTextColor(OPXY_INK);
        urlInput.setHintTextColor(OPXY_MUTED);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        urlInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        urlInput.setSingleLine(true);
        urlInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        urlInput.setBackground(teRect(OPXY_KEYCAP, OPXY_HAIRLINE, 12f));
        urlInput.setPadding(dp(14), dp(11), dp(14), dp(11));
        if (urlInput.getText() != null) {
            urlInput.setSelection(urlInput.getText().length());
        }
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlLp.topMargin = dp(12);
        urlLp.bottomMargin = dp(16);
        urlInput.setLayoutParams(urlLp);
        card.addView(urlInput);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        btnRow.addView(makeActionPill("Clear", R.drawable.bg_pill_ghost,
                OPXY_RED, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideKeyboard(urlInput);
                        dialog.dismiss();
                        BridgePrefs.setLanFastUrl(LauncherActivity.this, "");
                        Haptics.tick(LauncherActivity.this);
                        startLiveSync();
                        showToast("Cleared LAN fast-path", false);
                    }
                }));

        btnRow.addView(makeActionPill("Cancel", R.drawable.bg_pill_ghost,
                OPXY_SECONDARY, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        dialog.dismiss();
                    }
                }));

        final Runnable saveAction = new Runnable() {
            @Override
            public void run() {
                String raw = urlInput.getText() != null ? urlInput.getText().toString().trim() : "";
                if (raw.isEmpty()) {
                    hideKeyboard(urlInput);
                    dialog.dismiss();
                    BridgePrefs.setLanFastUrl(LauncherActivity.this, "");
                    Haptics.tick(LauncherActivity.this);
                    startLiveSync();
                    showToast("Cleared LAN fast-path URL", false);
                    return;
                }
                if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
                    raw = "https://" + raw;
                }
                String normalized = BridgePrefs.normalizeLanFastUrl(raw);
                if (normalized.isEmpty()) {
                    Haptics.error(LauncherActivity.this);
                    showToast("Use https://... or local/Tailscale URL without path", true);
                    return;
                }
                hideKeyboard(urlInput);
                dialog.dismiss();
                BridgePrefs.setLanFastUrl(LauncherActivity.this, normalized);
                Haptics.approve(LauncherActivity.this);
                startLiveSync();
                showToast("LAN fast-path set: " + normalized, false);
            }
        };

        btnRow.addView(makeActionPill("Save", R.drawable.bg_m3_chip_active,
                OPXY_ORANGE, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        saveAction.run();
                    }
                }));
        card.addView(btnRow);

        urlInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    saveAction.run();
                    return true;
                }
                return false;
            }
        });

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        dialog.show();
        urlInput.requestFocus();
    }

    private List<String> collectMissingOptionalPermissions() {
        List<String> missing = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_CALENDAR);
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_CONTACTS);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_IMAGES);
            }
        }
        return missing;
    }

    private void showHiddenAppsSheet() {
        Set<String> hidden = BridgePrefs.getHiddenPackages(this);
        if (hidden.isEmpty()) {
            showToast("No hidden apps", false);
            return;
        }
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final String pkg : hidden) {
            AppCatalog.AppEntry entry = appsByPackage.get(pkg);
            final String label = entry != null ? entry.label : pkg;
            items.add(new M3BottomSheet.ActionItem(
                    "Unhide " + label,
                    pkg,
                    R.drawable.ic_check,
                    R.color.m3_primary,
                    new Runnable() {
                        @Override
                        public void run() {
                            BridgePrefs.setPackageHidden(LauncherActivity.this, pkg, false);
                            Haptics.tick(LauncherActivity.this);
                            rebuildDrawerBrowseUi();
                            showToast("Restored " + label, false);
                        }
                    }));
        }
        M3BottomSheet.showActions(this, "Hidden Apps", "Tap any app to restore it to the Drawer", items);
    }

    private void showAddWebAppDialog() {
        dismissActivePopover();
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        activePopoverDialog = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(0x00000000));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            WindowManager.LayoutParams lp = win.getAttributes();
            lp.dimAmount = 0.45f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.MATCH_PARENT;
            lp.gravity = Gravity.CENTER;
            win.setAttributes(lp);
        }

        FrameLayout backdrop = new FrameLayout(this);
        backdrop.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        backdrop.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(0, 0, 0, ime.bottom);
                return insets;
            }
        });
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        int cardW = Math.min(screenWidthPx() - dp(48), dp(350));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        card.setBackground(teRect(OPXY_CARD, OPXY_HAIRLINE, 20f));
        card.setElevation(dp(8));
        card.setClickable(true);
        card.setLayoutParams(new FrameLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        TextView titleTv = new TextView(this);
        titleTv.setText("Pin web app");
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(titleTv);

        final EditText nameInput = new EditText(this);
        nameInput.setHint("Label (e.g. Kiln, Grafana)");
        nameInput.setTextColor(OPXY_INK);
        nameInput.setHintTextColor(OPXY_MUTED);
        nameInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        nameInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameInput.setSingleLine(true);
        nameInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        nameInput.setBackground(teRect(OPXY_KEYCAP, OPXY_HAIRLINE, 12f));
        nameInput.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = dp(12);
        nameInput.setLayoutParams(nameLp);
        card.addView(nameInput);

        final EditText urlInput = new EditText(this);
        urlInput.setHint("https://…");
        urlInput.setTextColor(OPXY_INK);
        urlInput.setHintTextColor(OPXY_MUTED);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        urlInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(true);
        urlInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        urlInput.setBackground(teRect(OPXY_KEYCAP, OPXY_HAIRLINE, 12f));
        urlInput.setPadding(dp(14), dp(11), dp(14), dp(11));
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlLp.topMargin = dp(8);
        urlLp.bottomMargin = dp(16);
        urlInput.setLayoutParams(urlLp);
        card.addView(urlInput);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        btnRow.addView(makeActionPill("Cancel", R.drawable.bg_pill_ghost,
                OPXY_SECONDARY, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        dialog.dismiss();
                    }
                }));

        final Runnable saveAction = new Runnable() {
            @Override
            public void run() {
                String rawUrl = urlInput.getText().toString().trim();
                if (rawUrl.isEmpty()) {
                    Haptics.error(LauncherActivity.this);
                    showToast("Enter a URL", true);
                    return;
                }
                if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                    rawUrl = "https://" + rawUrl;
                }
                String label = nameInput.getText().toString().trim();
                if (label.isEmpty()) {
                    label = extractDomainTitle(rawUrl);
                }
                hideKeyboard(urlInput);
                dialog.dismiss();
                BridgePrefs.addWebApp(LauncherActivity.this, label, rawUrl);
                Haptics.approve(LauncherActivity.this);
                rebuildHomeItems();
                showToast("Pinned " + label, false);
            }
        };

        btnRow.addView(makeActionPill("Pin", R.drawable.bg_m3_chip_active,
                OPXY_ORANGE, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        saveAction.run();
                    }
                }));
        card.addView(btnRow);

        urlInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    saveAction.run();
                    return true;
                }
                return false;
            }
        });

        backdrop.addView(card);
        dialog.setContentView(backdrop);
        dialog.show();
        nameInput.requestFocus();
    }

    private void showCreateAppPairFlow(final AppCatalog.AppEntry firstApp) {
        if (allApps == null || allApps.isEmpty()) {
            showToast("Loading installed apps…", false);
            return;
        }
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final AppCatalog.AppEntry candidate : allApps) {
            if (candidate == null) continue;
            if (firstApp != null && candidate.packageName.equals(firstApp.packageName)) continue;
            items.add(new M3BottomSheet.ActionItem(
                    candidate.label,
                    candidate.packageName,
                    R.drawable.ic_apps,
                    R.color.m3_on_surface,
                    new Runnable() {
                        @Override
                        public void run() {
                            if (firstApp == null) {
                                showCreateAppPairFlow(candidate);
                            } else {
                                String pairTitle = firstApp.label + " + " + candidate.label;
                                BridgePrefs.addAppPair(
                                        LauncherActivity.this,
                                        pairTitle,
                                        firstApp.packageName,
                                        candidate.packageName);
                                Haptics.approve(LauncherActivity.this);
                                rebuildHomeItems();
                                showToast("Saved App Pair: " + pairTitle, false);
                            }
                        }
                    }));
        }
        if (firstApp == null) {
            M3BottomSheet.showActions(this, "Create Fold App Pair", "Step 1: Pick the left app", items);
        } else {
            M3BottomSheet.showActions(
                    this,
                    "Pair with " + firstApp.label,
                    "Step 2: Pick the right side-by-side app",
                    items);
        }
    }

    private void showWebAppOptionsSheet(final BridgePrefs.WebAppItem webApp, final View anchor) {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Open Window",
                webApp.url,
                R.drawable.ic_globe,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        WebAppWindowActivity.launch(LauncherActivity.this, webApp.title, webApp.url, anchor);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Open in Browser",
                "Launch in external browser",
                R.drawable.ic_chevron_right,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        ChompyLauncher.openUrlInBrowser(LauncherActivity.this, webApp.url);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Copy URL",
                "Copy web app link to clipboard",
                R.drawable.ic_copy,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText(webApp.title, webApp.url));
                            Haptics.approve(LauncherActivity.this);
                            showToast("Copied URL", false);
                        }
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Add to Folder…",
                "Organize into a Material You folder",
                R.drawable.ic_apps,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddToFolderSheet("webapp:" + webApp.id, webApp.title);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Remove Web App",
                "Unpin from Home screen",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.removeWebApp(LauncherActivity.this, webApp.id);
                        Haptics.tick(LauncherActivity.this);
                        rebuildHomeItems();
                        showToast("Removed " + webApp.title, false);
                    }
                }));
        M3BottomSheet.showActions(this, webApp.title, "Standalone Web App", items);
    }

    private void showAppPairOptionsSheet(final BridgePrefs.AppPairItem pair) {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Launch Side-by-Side",
                "Open both apps in split screen",
                R.drawable.ic_split,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        AppShortcutsHelper.launchAppPair(LauncherActivity.this, pair.leftPkg, pair.rightPkg);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Swap Left / Right",
                "Reverse split-screen order",
                R.drawable.ic_tune,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        AppCatalog.AppEntry left = appsByPackage.get(pair.rightPkg);
                        AppCatalog.AppEntry right = appsByPackage.get(pair.leftPkg);
                        String newTitle = (left != null ? left.label : pair.rightPkg)
                                + " + " + (right != null ? right.label : pair.leftPkg);
                        BridgePrefs.removeAppPair(LauncherActivity.this, pair.id);
                        BridgePrefs.addAppPair(LauncherActivity.this, newTitle, pair.rightPkg, pair.leftPkg);
                        Haptics.tick(LauncherActivity.this);
                        rebuildHomeItems();
                        showToast("Swapped App Pair", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Add to Folder…",
                "Organize into a Material You folder",
                R.drawable.ic_apps,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showAddToFolderSheet("pair:" + pair.id, pair.title);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Remove App Pair",
                "Unpin from Home screen",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.removeAppPair(LauncherActivity.this, pair.id);
                        Haptics.tick(LauncherActivity.this);
                        rebuildHomeItems();
                        showToast("Removed " + pair.title, false);
                    }
                }));
        M3BottomSheet.showActions(this, pair.title, "Fold App Pair", items);
    }

    private void showPortsSheet() {
        if (currentSnapshot == null || currentSnapshot.ports.isEmpty()) {
            showToast("No live dev ports", false);
            return;
        }
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final FleetModels.PortEntry p : currentSnapshot.ports) {
            final String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
            if (url == null || url.isEmpty()) continue;
            String slug = FleetModels.canonicalHostSlug(p.host, false, currentSnapshot.activeBaseUrl);
            String proc = (p.process != null && !p.process.isEmpty()) ? (" · " + p.process) : "";
            items.add(new M3BottomSheet.ActionItem(
                    ":" + p.port + proc,
                    (slug != null ? slug : p.host) + " · " + url,
                    R.drawable.ic_globe,
                    R.color.status_ok,
                    new Runnable() {
                        @Override
                        public void run() {
                            ChompyLauncher.openUrlInBrowser(LauncherActivity.this, url);
                        }
                    }));
        }
        if (items.isEmpty()) {
            showToast("No live dev ports", false);
            return;
        }
        M3BottomSheet.showActions(this, "Live Port Mesh", "Open Tailnet dev server in browser", items);
    }

    private void showSpawnSheet() {
        M3BottomSheet.showSpawnSheet(this, new M3BottomSheet.SpawnCallback() {
            @Override
            public void onSpawn(final String host, final String agent, final String cwd) {
                final String targetCwd = (cwd == null || cwd.trim().isEmpty()) ? "~" : cwd.trim();
                showToast("Spawning " + agent + " on " + host + "…", false);
                FleetClient.runAsync(new Runnable() {
                    @Override
                    public void run() {
                        final FleetModels.ActionResult res = FleetClient.spawnSession(
                                LauncherActivity.this, host, agent, targetCwd, "", "");
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (res.ok) Haptics.approve(LauncherActivity.this);
                                else Haptics.error(LauncherActivity.this);
                                showToast(res.ok ? ("Spawned " + agent) : ("Spawn failed: " + res.message), !res.ok);
                                fetchOnceAsync();
                            }
                        });
                    }
                });
            }
        });
    }

    private void showClipboardMenu() {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Pull Fleet Clipboard → Pixel",
                "Copy shared fleet clipboard to Android",
                R.drawable.ic_clipboard,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        FleetClient.runAsync(new Runnable() {
                            @Override
                            public void run() {
                                final FleetModels.ActionResult res = FleetClient.pullClipboard(LauncherActivity.this);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (res.ok && res.json != null) {
                                            String text = res.json.optString("text", "");
                                            if (!text.isEmpty()) {
                                                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                                                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("rex-fleet", text));
                                                Haptics.approve(LauncherActivity.this);
                                                showToast("Pulled " + text.length() + " chars", false);
                                            } else {
                                                showToast("Fleet clipboard is empty", false);
                                            }
                                        } else {
                                            Haptics.error(LauncherActivity.this);
                                            showToast("Pull failed: " + res.message, true);
                                        }
                                    }
                                });
                            }
                        });
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Push Pixel Clipboard → Fleet",
                "Share Android clipboard across hosts",
                R.drawable.ic_send,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        String clip = "";
                        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                                && cm.getPrimaryClip().getItemCount() > 0) {
                            CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(LauncherActivity.this);
                            if (cs != null) clip = cs.toString();
                        }
                        if (clip.isEmpty()) {
                            Haptics.error(LauncherActivity.this);
                            showToast("Pixel clipboard is empty", true);
                            return;
                        }
                        final String payload = clip;
                        FleetClient.runAsync(new Runnable() {
                            @Override
                            public void run() {
                                final FleetModels.ActionResult res = FleetClient.pushClipboard(LauncherActivity.this, payload);
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (res.ok) Haptics.approve(LauncherActivity.this);
                                        else Haptics.error(LauncherActivity.this);
                                        showToast(res.ok ? ("Pushed " + payload.length() + " chars")
                                                : ("Push failed: " + res.message), !res.ok);
                                    }
                                });
                            }
                        });
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Disown All Desktop Tiles",
                "Release Niri resize ownership for mobile",
                R.drawable.ic_beam,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        Haptics.beam(LauncherActivity.this);
                        FleetClient.disownAllAsync(LauncherActivity.this);
                        showToast("Disowned desktop tiles", false);
                    }
                }));

        M3BottomSheet.showActions(this, "Fleet Clipboard & Handoff", "Cross-device sync", items);
    }

    private void approveSession(final FleetModels.SessionInfo s) {
        Haptics.approve(this);
        showToast("Approved " + s.cleanTitle(), false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.sendApprove(LauncherActivity.this, s.host, s.id);
                if (!res.ok) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Haptics.error(LauncherActivity.this);
                            showToast("Approve failed: " + res.message, true);
                        }
                    });
                } else {
                    fetchOnceAsync();
                }
            }
        });
    }

    private void denySession(final FleetModels.SessionInfo s) {
        Haptics.error(this);
        showToast("Denied " + s.cleanTitle(), false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.sendDeny(LauncherActivity.this, s.host, s.id);
                if (!res.ok) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Haptics.error(LauncherActivity.this);
                            showToast("Deny failed: " + res.message, true);
                        }
                    });
                } else {
                    fetchOnceAsync();
                }
            }
        });
    }

    private void beamSession(final FleetModels.SessionInfo s) {
        Haptics.beam(this);
        showToast("Beamed " + s.cleanTitle() + " → desktop", false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.beamSession(LauncherActivity.this, s.host, s.id);
                if (!res.ok) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            Haptics.error(LauncherActivity.this);
                            showToast("Beam failed: " + res.message, true);
                        }
                    });
                }
            }
        });
    }

    private void interruptSession(final FleetModels.SessionInfo s) {
        Haptics.error(this);
        showToast("Sent ^C to " + s.cleanTitle(), false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                FleetClient.sendInterrupt(LauncherActivity.this, s.host, s.id);
            }
        });
    }

    private void answerKiln(final FleetModels.KilnDecision d, final String answer) {
        Haptics.approve(this);
        showToast("Answered Kiln: " + answer, false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.answerKiln(LauncherActivity.this, d.id, answer);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!res.ok) {
                            Haptics.error(LauncherActivity.this);
                            showToast("Kiln error: " + res.message, true);
                        } else {
                            fetchOnceAsync();
                        }
                    }
                });
            }
        });
    }

    private static final class ScoredApp {
        final AppCatalog.AppEntry app;
        final int score;

        ScoredApp(AppCatalog.AppEntry app, int score) {
            this.app = app;
            this.score = score;
        }
    }

    private void renderSearchResults(final String query) {
        final int gen = ++searchGeneration;
        drawerSearchResults.removeAllViews();
        final String qLower = query.toLowerCase(Locale.US);
        final String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
        final RexSessionPool pool = RexSessionPool.getInstance(this);

        // 1. Calculator / Unit / Hex Card
        final SpotlightEngine.Result calc = SpotlightEngine.evaluateExpression(query);
        if (calc != null) {
            drawerSearchResults.addView(makeSectionLabel("Calculator"));
            drawerSearchResults.addView(makeCalcSpotlightCard(calc));
        }

        // 2. Quick System Actions (Torch, AirPlay, Widgets, Wi-Fi, BT, Display, Timer)
        List<SpotlightEngine.Result> quickActions = SpotlightEngine.searchQuickActions(query);
        if (quickActions != null && !quickActions.isEmpty()) {
            drawerSearchResults.addView(makeSectionLabel("Quick actions"));
            for (final SpotlightEngine.Result qa : quickActions) {
                if (qa == null) continue;
                final String actionId = qa.actionId != null ? qa.actionId : "";
                final boolean isTorch = "toggle_torch".equals(actionId);
                int iconRes = R.drawable.ic_tune;
                String stateLabel = null;
                boolean highlightState = false;

                if (isTorch) {
                    stateLabel = SpotlightEngine.isTorchOn() ? "On" : "Off";
                    highlightState = SpotlightEngine.isTorchOn();
                } else if ("airplay_hub".equals(actionId)) {
                    iconRes = R.drawable.ic_beam;
                    boolean live = AirPlayBridge.anyActive(this);
                    stateLabel = live ? "Live" : (AirPlayBridge.installedCount(this) + "/3");
                    highlightState = live;
                } else if ("airplay_tx_audio".equals(actionId)) {
                    iconRes = R.drawable.ic_beam;
                    boolean live = AirPlayBridge.isActive(this, AirPlayBridge.PKG_CASTBRIDGE);
                    stateLabel = live ? "Live" : (AirPlayBridge.isInstalled(this, AirPlayBridge.PKG_CASTBRIDGE) ? "Audio" : "Off");
                    highlightState = live;
                } else if ("airplay_tx_screen".equals(actionId)) {
                    iconRes = R.drawable.ic_split;
                    boolean live = AirPlayBridge.isActive(this, AirPlayBridge.PKG_KITE);
                    stateLabel = live ? "Live" : (AirPlayBridge.isInstalled(this, AirPlayBridge.PKG_KITE) ? "Screen" : "Off");
                    highlightState = live;
                } else if ("airplay_rx_display".equals(actionId)) {
                    iconRes = R.drawable.ic_globe;
                    boolean live = AirPlayBridge.isActive(this, AirPlayBridge.PKG_AIRPLAY_SERVER);
                    stateLabel = live ? "Live" : (AirPlayBridge.isInstalled(this, AirPlayBridge.PKG_AIRPLAY_SERVER) ? "Receive" : "Off");
                    highlightState = live;
                } else if ("manage_widgets".equals(actionId)) {
                    iconRes = R.drawable.ic_apps;
                    int pinnedCount = widgetHost != null ? widgetHost.getPinnedWidgetCount() : 0;
                    stateLabel = pinnedCount > 0 ? (pinnedCount + " pinned") : "None";
                }

                drawerSearchResults.addView(makeSpotlightActionRow(
                        qa.title,
                        qa.subtitle,
                        iconRes,
                        stateLabel,
                        highlightState,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if ("airplay_hub".equals(actionId)) {
                                    Haptics.click(LauncherActivity.this);
                                    closeDrawer();
                                    AirPlayBridge.showSheet(LauncherActivity.this);
                                    return;
                                }
                                if ("manage_widgets".equals(actionId)) {
                                    Haptics.click(LauncherActivity.this);
                                    closeDrawer();
                                    if (widgetHost != null) {
                                        widgetHost.showManageWidgetsSheet();
                                    }
                                    return;
                                }
                                boolean ok = SpotlightEngine.executeQuickAction(LauncherActivity.this, actionId);
                                if (ok) {
                                    Haptics.approve(LauncherActivity.this);
                                    if (isTorch) {
                                        renderSearchResults(query);
                                    } else {
                                        closeDrawer();
                                    }
                                } else {
                                    Haptics.error(LauncherActivity.this);
                                    if (!actionId.startsWith("airplay_")) {
                                        showToast("Action unavailable", true);
                                    }
                                }
                            }
                        }));
            }
        }

        // 2.5. Universal 15-Item Clipboard History Ring (Continuity)
        ContinuityClient.ContinuityState cState = ContinuityClient.getCachedState();
        if (cState != null && !cState.clipboardHistory.isEmpty()) {
            boolean clipKeyword = "clip".equals(qLower)
                    || "clipboard".equals(qLower)
                    || "paste".equals(qLower)
                    || qLower.startsWith("clip")
                    || qLower.contains("clipboard")
                    || qLower.contains("paste");
            boolean otpKeyword = "otp".equals(qLower)
                    || "2fa".equals(qLower)
                    || qLower.contains("otp")
                    || qLower.contains("2fa");
            List<ContinuityClient.ClipboardEntry> matchedClips = new ArrayList<>();
            for (ContinuityClient.ClipboardEntry entry : cState.clipboardHistory) {
                if (entry == null || entry.text.isEmpty()) continue;
                boolean match;
                if (otpKeyword) {
                    match = entry.isOtp
                            || entry.text.toLowerCase(Locale.US).contains(qLower)
                            || entry.preview.toLowerCase(Locale.US).contains(qLower);
                } else if (clipKeyword) {
                    match = true;
                } else {
                    match = entry.text.toLowerCase(Locale.US).contains(qLower)
                            || entry.preview.toLowerCase(Locale.US).contains(qLower)
                            || entry.source.toLowerCase(Locale.US).contains(qLower);
                }
                if (match) {
                    matchedClips.add(entry);
                    if (matchedClips.size() >= 15) break;
                }
            }
            if (!matchedClips.isEmpty()) {
                drawerSearchResults.addView(makeSectionLabel("Clipboard"));
                for (final ContinuityClient.ClipboardEntry entry : matchedClips) {
                    drawerSearchResults.addView(makeClipboardRingRow(entry));
                }
            }
        }

        // 3. Contacts (async ContentResolver query inserted in exact section slot)
        final LinearLayout contactsSlot = new LinearLayout(this);
        contactsSlot.setOrientation(LinearLayout.VERTICAL);
        drawerSearchResults.addView(contactsSlot);

        // 4. Recent Screenshots & Files (async MediaStore query inserted in exact section slot)
        final LinearLayout filesSlot = new LinearLayout(this);
        filesSlot.setOrientation(LinearLayout.VERTICAL);
        drawerSearchResults.addView(filesSlot);

        if (query.length() >= 2) {
            FleetClient.runAsync(new Runnable() {
                @Override
                public void run() {
                    final List<SpotlightEngine.Result> contacts =
                            SpotlightEngine.searchContacts(LauncherActivity.this, query, 4);
                    final List<SpotlightEngine.Result> files =
                            SpotlightEngine.searchRecentFiles(LauncherActivity.this, query, 4);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (gen != searchGeneration || isFinishing() || isDestroyed()) return;
                            contactsSlot.removeAllViews();
                            if (contacts != null && !contacts.isEmpty()) {
                                contactsSlot.addView(makeSectionLabel("Contacts"));
                                for (final SpotlightEngine.Result c : contacts) {
                                    if (c == null) continue;
                                    contactsSlot.addView(makeContactSpotlightRow(c));
                                }
                            }
                            filesSlot.removeAllViews();
                            if (files != null && !files.isEmpty()) {
                                filesSlot.addView(makeSectionLabel("Recent files"));
                                for (final SpotlightEngine.Result f : files) {
                                    if (f == null) continue;
                                    filesSlot.addView(makeFileSpotlightRow(f));
                                }
                            }
                        }
                    });
                }
            });
        }

        // 5. Web Apps & Fold App Pairs (fuzzy matched)
        List<BridgePrefs.WebAppItem> matchedWebApps = new ArrayList<>();
        for (BridgePrefs.WebAppItem w : BridgePrefs.getWebApps(this)) {
            if (w == null) continue;
            int score = Math.max(
                    SpotlightEngine.fuzzyScore(query, w.title),
                    SpotlightEngine.fuzzyScore(query, w.url));
            if (score > 0) matchedWebApps.add(w);
        }
        List<BridgePrefs.AppPairItem> matchedPairs = new ArrayList<>();
        for (BridgePrefs.AppPairItem p : BridgePrefs.getAppPairs(this)) {
            if (p == null) continue;
            int score = SpotlightEngine.fuzzyScore(query, p.title);
            if (score > 0) matchedPairs.add(p);
        }
        if (!matchedWebApps.isEmpty() || !matchedPairs.isEmpty()) {
            drawerSearchResults.addView(makeSectionLabel("Web apps & pairs"));
            for (final BridgePrefs.WebAppItem w : matchedWebApps) {
                Bitmap ico = ThemedIconFactory.createWebAppIcon(this, w.title, w.url);
                drawerSearchResults.addView(makeSearchRowBitmap(
                        w.title,
                        w.url,
                        ico,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Haptics.click(LauncherActivity.this);
                                closeDrawer();
                                WebAppWindowActivity.launch(LauncherActivity.this, w.title, w.url, v);
                            }
                        }));
            }
            for (final BridgePrefs.AppPairItem p : matchedPairs) {
                Bitmap ico = resolveAppPairBitmap(p);
                drawerSearchResults.addView(makeSearchRowBitmap(
                        p.title,
                        "Fold App Pair",
                        ico,
                        new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                Haptics.click(LauncherActivity.this);
                                closeDrawer();
                                AppShortcutsHelper.launchAppPair(LauncherActivity.this, p.leftPkg, p.rightPkg);
                            }
                        }));
            }
        }

        // 6. Matching Android Apps (fuzzy-ranked; hidden apps still reachable when searched!)
        List<ScoredApp> scoredApps = new ArrayList<>();
        for (AppCatalog.AppEntry app : allApps) {
            int labelScore = SpotlightEngine.fuzzyScore(query, app.label);
            int pkgScore = SpotlightEngine.fuzzyScore(query, app.packageName) / 2;
            int best = Math.max(labelScore, pkgScore);
            if (best > 0) {
                scoredApps.add(new ScoredApp(app, best));
            }
        }
        Collections.sort(scoredApps, new Comparator<ScoredApp>() {
            @Override
            public int compare(ScoredApp a, ScoredApp b) {
                int cmp = Integer.compare(b.score, a.score);
                return cmp != 0 ? cmp : a.app.label.compareToIgnoreCase(b.app.label);
            }
        });
        if (!scoredApps.isEmpty()) {
            drawerSearchResults.addView(makeSectionLabel("Apps"));
            int limit = Math.min(8, scoredApps.size());
            for (int i = 0; i < limit; i++) {
                final AppCatalog.AppEntry app = scoredApps.get(i).app;
                int badge = BadgeNotificationListener.getBadgeCount(app.packageName);
                String sub = badge > 0
                        ? (badge + " unread · " + app.packageName)
                        : app.packageName;
                Bitmap themedBmp = resolveAppIconBitmap(app);
                View row = themedBmp != null
                        ? makeSearchRowBitmap(app.label, sub, themedBmp, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                closeDrawer();
                                launchAndroidApp(app);
                            }
                        })
                        : makeSearchRowDrawable(app.label, sub, app.icon, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                closeDrawer();
                                launchAndroidApp(app);
                            }
                        });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        Haptics.tick(LauncherActivity.this);
                        showAppPinSheet(app, false);
                        return true;
                    }
                });
                drawerSearchResults.addView(row);
            }
        }

        // 7. Matching Rex Sessions & Live Ports
        if (currentSnapshot != null) {
            boolean hdr = false;
            int cnt = 0;
            for (final FleetModels.SessionInfo s : currentSnapshot.sessions) {
                String hay = (s.cleanTitle() + " " + s.resolvedHostName(baseUrl) + " "
                        + s.hostSlug(baseUrl) + " " + s.status).toLowerCase(Locale.US);
                if (hay.contains(qLower) || SpotlightEngine.fuzzyScore(query, s.cleanTitle()) > 0) {
                    if (!hdr) {
                        drawerSearchResults.addView(makeSectionLabel("Sessions"));
                        hdr = true;
                    }
                    boolean warmLive = pool.isWarmLive(s.uniqueKey());
                    Bitmap ico = SessionIconFactory.createIcon(
                            this, s.cleanTitle(), s.hostSlug(baseUrl), s.status, warmLive);
                    StringBuilder subSb = new StringBuilder();
                    subSb.append(s.hostSlug(baseUrl))
                            .append(" · ")
                            .append(statusMicroTag(s.status, warmLive));
                    if (s.attentionMessage != null && !s.attentionMessage.trim().isEmpty()) {
                        subSb.append(" · ").append(s.attentionMessage.trim());
                    } else {
                        subSb.append(" · ").append(s.resolvedHostName(baseUrl));
                    }
                    drawerSearchResults.addView(makeSearchRowBitmap(
                            s.cleanTitle(),
                            subSb.toString(),
                            ico,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    Haptics.click(LauncherActivity.this);
                                    closeDrawer();
                                    SessionWindowActivity.launchFromView(LauncherActivity.this, s, baseUrl, v);
                                }
                            }));
                    if (++cnt >= 6) break;
                }
            }
        }

        if (currentSnapshot != null && !currentSnapshot.ports.isEmpty()) {
            boolean pHdr = false;
            int pCnt = 0;
            for (final FleetModels.PortEntry p : currentSnapshot.ports) {
                final String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
                if (url == null || url.isEmpty()) continue;
                String hay = (p.host + " " + p.port + " " + p.process + " " + url).toLowerCase(Locale.US);
                if (hay.contains(qLower)) {
                    if (!pHdr) {
                        drawerSearchResults.addView(makeSectionLabel("Port mesh"));
                        pHdr = true;
                    }
                    final String portTitle = ":" + p.port + (p.process.isEmpty() ? "" : " · " + p.process);
                    drawerSearchResults.addView(makeSearchRowDrawable(
                            portTitle,
                            url,
                            null,
                            new View.OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    Haptics.click(LauncherActivity.this);
                                    closeDrawer();
                                    WebAppWindowActivity.launch(LauncherActivity.this, portTitle, url, v);
                                }
                            }));
                    if (++pCnt >= 4) break;
                }
            }
        }

        // Direct Fleet Command fallback
        drawerSearchResults.addView(makeSectionLabel("Fleet command"));
        drawerSearchResults.addView(makeSearchRowDrawable(
                "Run \"" + query + "\"",
                "Voice dispatch across Rex fleet",
                null,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dispatchVoiceCommand(query);
                    }
                }));
    }

    private View makeCalcSpotlightCard(final SpotlightEngine.Result calc) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(teLeftAccentCard(OPXY_CARD, OPXY_HAIRLINE, OPXY_ORANGE, 14f));
        card.setPadding(dp(16), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView ans = new TextView(this);
        ans.setText(calc.title);
        ans.setTextColor(OPXY_INK);
        ans.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f);
        ans.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ans.setMaxLines(1);
        ans.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(ans);

        if (calc.subtitle != null && !calc.subtitle.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(calc.subtitle);
            sub.setTextColor(OPXY_SECONDARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            sub.setPadding(0, dp(2), 0, 0);
            col.addView(sub);
        }
        card.addView(col);

        TextView copyChip = new TextView(this);
        copyChip.setText("Copy");
        copyChip.setTextColor(OPXY_INVERSE);
        copyChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        copyChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copyChip.setBackground(teRippleRect(OPXY_ORANGE, 0, 16f));
        copyChip.setPadding(dp(14), dp(7), dp(14), dp(7));
        card.addView(copyChip);

        SpringAnimator.attachPressSpring(card, 0.97f);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String val = (calc.copyValue != null && !calc.copyValue.isEmpty()) ? calc.copyValue : calc.title;
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && val != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("calc", val));
                    Haptics.approve(LauncherActivity.this);
                    showToast("Copied " + val, false);
                }
            }
        });
        return card;
    }

    private View makeSpotlightActionRow(String title, String subtitle, int iconRes,
                                        String trailingPill, boolean trailingActive,
                                        View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 14f));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        FrameLayout iconWell = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(36), dp(36));
        clp.setMarginEnd(dp(12));
        iconWell.setLayoutParams(clp);
        iconWell.setBackground(teCircle(trailingActive ? OPXY_ORANGE : OPXY_KEYCAP, 0));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(trailingActive ? OPXY_INVERSE : OPXY_INK));
        iconWell.addView(iv);
        row.addView(iconWell);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(OPXY_INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextColor(OPXY_SECONDARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(sub);
        }
        row.addView(col);

        if (trailingPill != null && !trailingPill.isEmpty()) {
            TextView badge = new TextView(this);
            badge.setText(trailingPill);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            badge.setBackground(teRect(trailingActive ? OPXY_ORANGE : OPXY_KEYCAP, 0, 14f));
            badge.setTextColor(trailingActive ? OPXY_INVERSE : OPXY_SECONDARY);
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            row.addView(badge);
        }

        SpringAnimator.attachPressSpring(row, 0.97f);
        row.setOnClickListener(click);
        return row;
    }

    private View makeClipboardRingRow(final ContinuityClient.ClipboardEntry entry) {
        final String sourceLabel = (entry.source != null && !entry.source.isEmpty())
                ? entry.source : "fleet";
        String rel = formatRelativeAge(entry.tsMs);
        String subtitle = rel.isEmpty() ? sourceLabel : (sourceLabel + " · " + rel);
        String preview = !entry.preview.isEmpty() ? entry.preview : entry.text;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(teRippleRect(OPXY_CARD, entry.isOtp ? OPXY_ORANGE : OPXY_HAIRLINE, 14f));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        FrameLayout iconWell = new FrameLayout(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(36), dp(36));
        clp.setMarginEnd(dp(12));
        iconWell.setLayoutParams(clp);
        iconWell.setBackground(teCircle(entry.isOtp ? OPXY_ORANGE : OPXY_KEYCAP, 0));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER));
        iv.setImageResource(R.drawable.ic_clipboard);
        iv.setImageTintList(ColorStateList.valueOf(entry.isOtp ? OPXY_INVERSE : OPXY_INK));
        iconWell.addView(iv);
        row.addView(iconWell);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView previewTv = new TextView(this);
        previewTv.setText(preview);
        previewTv.setTextColor(OPXY_INK);
        previewTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, entry.isOtp ? 15f : 13.5f);
        previewTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        previewTv.setMaxLines(1);
        previewTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(previewTv);

        TextView subTv = new TextView(this);
        subTv.setText(subtitle);
        subTv.setTextColor(OPXY_SECONDARY);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        subTv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        subTv.setMaxLines(1);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(subTv);
        row.addView(col);

        if (entry.isOtp) {
            TextView otpBadge = new TextView(this);
            otpBadge.setText("2FA");
            otpBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            otpBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            otpBadge.setBackground(teRect(OPXY_ORANGE, 0, 14f));
            otpBadge.setTextColor(OPXY_INVERSE);
            otpBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.setMarginStart(dp(8));
            otpBadge.setLayoutParams(bLp);
            row.addView(otpBadge);
        }

        SpringAnimator.attachPressSpring(row, 0.97f);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(
                            entry.isOtp ? "rex-otp" : "rex-clip", entry.text));
                    Haptics.approve(LauncherActivity.this);
                    showToast(entry.isOtp
                            ? ("Copied 2FA " + preview)
                            : ("Copied from " + sourceLabel), false);
                    closeDrawer();
                } else {
                    Haptics.error(LauncherActivity.this);
                    showToast("Clipboard unavailable", true);
                }
            }
        });
        return row;
    }

    private static String formatRelativeAge(long tsMs) {
        if (tsMs <= 0L) return "";
        long diffMs = Math.max(0L, System.currentTimeMillis() - tsMs);
        long secs = diffMs / 1000L;
        if (secs < 45L) return "just now";
        long mins = secs / 60L;
        if (mins < 60L) return mins + "m ago";
        long hrs = mins / 60L;
        if (hrs < 24L) return hrs + "h ago";
        return (hrs / 24L) + "d ago";
    }

    private View makeContactSpotlightRow(final SpotlightEngine.Result contact) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 14f));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        TextView avatar = new TextView(this);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        avLp.setMarginEnd(dp(12));
        avatar.setLayoutParams(avLp);
        avatar.setBackground(teCircle(OPXY_KEYCAP, 0));
        avatar.setGravity(Gravity.CENTER);
        String initial = (contact.title != null && !contact.title.isEmpty())
                ? contact.title.substring(0, 1).toUpperCase(Locale.US) : "?";
        avatar.setText(initial);
        avatar.setTextColor(OPXY_INK);
        avatar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        avatar.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(avatar);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView t = new TextView(this);
        t.setText(contact.title);
        t.setTextColor(OPXY_INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);

        TextView sub = new TextView(this);
        sub.setText(contact.phoneNumber != null ? contact.phoneNumber : contact.subtitle);
        sub.setTextColor(OPXY_SECONDARY);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        sub.setMaxLines(1);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(sub);
        row.addView(col);

        TextView smsBtn = new TextView(this);
        smsBtn.setText("Message");
        smsBtn.setTextColor(OPXY_INK);
        smsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        smsBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        smsBtn.setBackground(teRippleRect(OPXY_KEYCAP, 0, 14f));
        smsBtn.setPadding(dp(12), dp(6), dp(12), dp(6));
        SpringAnimator.attachPressSpring(smsBtn, 0.92f);
        smsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                if (contact.phoneNumber != null && !contact.phoneNumber.isEmpty()) {
                    try {
                        Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(contact.phoneNumber)));
                        sms.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(sms);
                    } catch (Exception ignored) {
                        showToast("No messaging app available", true);
                    }
                }
            }
        });
        row.addView(smsBtn);

        SpringAnimator.attachPressSpring(row, 0.97f);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                closeDrawer();
                if (contact.phoneNumber != null && !contact.phoneNumber.isEmpty()) {
                    try {
                        Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(contact.phoneNumber)));
                        dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(dial);
                    } catch (Exception ignored) {
                        showToast("No dialer app available", true);
                    }
                }
            }
        });
        return row;
    }

    private View makeFileSpotlightRow(final SpotlightEngine.Result file) {
        return makeSpotlightActionRow(
                file.title,
                file.subtitle,
                R.drawable.ic_clipboard,
                "Open",
                false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.click(LauncherActivity.this);
                        closeDrawer();
                        if (file.contentUri != null) {
                            try {
                                Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                                viewIntent.setDataAndType(
                                        file.contentUri,
                                        file.mimeType != null ? file.mimeType : "image/*");
                                viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                        | Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(viewIntent);
                            } catch (Exception ignored) {
                                showToast("Unable to open file", true);
                            }
                        }
                    }
                });
    }

    private void dispatchVoiceCommand(final String query) {
        closeDrawer();
        Haptics.click(this);
        showToast("Dispatching: " + query, false);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.voiceDispatch(LauncherActivity.this, query);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        String summary = res.json != null
                                ? res.json.optString("summary", res.message)
                                : res.message;
                        if (res.ok) Haptics.approve(LauncherActivity.this);
                        else Haptics.error(LauncherActivity.this);
                        showToast(res.ok ? summary : ("Dispatch: " + summary), !res.ok);
                        fetchOnceAsync();
                    }
                });
            }
        });
    }

    private void prewarmSessionIconsAsync(final FleetModels.FleetSnapshot snap) {
        final Context appCtx = getApplicationContext();
        final List<FleetModels.SessionInfo> sessionsCopy = (snap != null && snap.sessions != null)
                ? new ArrayList<>(snap.sessions)
                : null;
        final String baseUrl = snap != null ? snap.activeBaseUrl : "";
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                try {
                    SessionIconFactory.createBlockedLedBitmap();
                    SessionIconFactory.createVectorKeyIcon(appCtx, R.drawable.ic_apps, OPXY_INK);
                    if (sessionsCopy != null) {
                        RexSessionPool pool = RexSessionPool.getInstance(appCtx);
                        for (FleetModels.SessionInfo s : sessionsCopy) {
                            if (s == null) continue;
                            boolean warmLive = pool.isWarmLive(s.uniqueKey());
                            boolean isBlocked = SessionIconFactory.isBlockedStatus(s.status);
                            SessionIconFactory.createIcon(
                                    appCtx,
                                    s.cleanTitle(),
                                    s.hostSlug(baseUrl),
                                    s.status,
                                    warmLive,
                                    isBlocked);
                        }
                    }
                    for (BridgePrefs.WebAppItem webApp : BridgePrefs.getWebApps(appCtx)) {
                        if (webApp != null) {
                            ThemedIconFactory.createWebAppIcon(appCtx, webApp.title, webApp.url);
                        }
                    }
                } catch (Throwable ignored) {
                    // Best-effort cache pre-warm
                }
            }
        });
    }

    private void prewarmHomeAndDockIconsAsync() {
        final List<AppCatalog.AppEntry> dockCopy = new ArrayList<>(currentDockApps);
        final Map<String, AppCatalog.AppEntry> pkgMapCopy = new HashMap<>(appsByPackage);
        final FleetModels.FleetSnapshot snapCopy = currentSnapshot;
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                prewarmVisibleIcons(getApplicationContext(), snapCopy, dockCopy, pkgMapCopy);
            }
        });
    }

    private static void prewarmVisibleIcons(
            Context appCtx,
            FleetModels.FleetSnapshot snap,
            List<AppCatalog.AppEntry> dockApps,
            Map<String, AppCatalog.AppEntry> pkgMap) {
        if (appCtx == null) return;
        try {
            boolean themed = BridgePrefs.isThemedIconsEnabled(appCtx);

            // 1. Pre-warm Rex session keycaps
            int packInk = ThemePackRegistry.resolve(BridgePrefs.getThemePack(appCtx)).inkPrimary;
            SessionIconFactory.createBlockedLedBitmap();
            SessionIconFactory.createVectorKeyIcon(appCtx, R.drawable.ic_apps, packInk);
            if (snap != null && snap.sessions != null) {
                RexSessionPool pool = RexSessionPool.getInstance(appCtx);
                String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : "";
                for (FleetModels.SessionInfo s : snap.sessions) {
                    if (s == null) continue;
                    boolean warmLive = pool.isWarmLive(s.uniqueKey());
                    boolean isBlocked = SessionIconFactory.isBlockedStatus(s.status);
                    SessionIconFactory.createIcon(
                            appCtx,
                            s.cleanTitle(),
                            s.hostSlug(baseUrl),
                            s.status,
                            warmLive,
                            isBlocked);
                }
            }

            // 2. Pre-warm Dock app icons
            if (dockApps != null) {
                for (AppCatalog.AppEntry app : dockApps) {
                    if (app != null) {
                        ThemedIconFactory.createAppIcon(appCtx, app.packageName, app.icon, themed);
                    }
                }
            }

            if (pkgMap != null && !pkgMap.isEmpty()) {
                // 3. Pre-warm Pinned Home apps
                for (String pkg : BridgePrefs.getPinnedHomePackages(appCtx)) {
                    AppCatalog.AppEntry app = pkgMap.get(pkg);
                    if (app != null) {
                        ThemedIconFactory.createAppIcon(appCtx, app.packageName, app.icon, themed);
                    }
                }

                // 4. Pre-warm Folder members
                Map<String, List<String>> folders = BridgePrefs.getFoldersMap(appCtx);
                for (List<String> keys : folders.values()) {
                    if (keys == null) continue;
                    int count = 0;
                    for (String k : keys) {
                        if (count >= 4) break;
                        AppCatalog.AppEntry app = pkgMap.get(k);
                        if (app != null) {
                            ThemedIconFactory.createAppIcon(appCtx, app.packageName, app.icon, themed);
                            count++;
                        }
                    }
                }

                // 5. Pre-warm Fold App Pairs
                for (BridgePrefs.AppPairItem pair : BridgePrefs.getAppPairs(appCtx)) {
                    if (pair == null) continue;
                    AppCatalog.AppEntry left = pkgMap.get(pair.leftPkg);
                    AppCatalog.AppEntry right = pkgMap.get(pair.rightPkg);
                    Bitmap leftBmp = left != null
                            ? ThemedIconFactory.createAppIcon(appCtx, left.packageName, left.icon, themed)
                            : null;
                    Bitmap rightBmp = right != null
                            ? ThemedIconFactory.createAppIcon(appCtx, right.packageName, right.icon, themed)
                            : null;
                    ThemedIconFactory.createAppPairIcon(
                            appCtx, pair.leftPkg, leftBmp, pair.rightPkg, rightBmp);
                }

                // 6. Pre-warm Top 5 Predicted Drawer apps
                for (String pkg : BridgePrefs.getTopPredictedPackages(appCtx, 5)) {
                    AppCatalog.AppEntry app = pkgMap.get(pkg);
                    if (app != null) {
                        ThemedIconFactory.createAppIcon(appCtx, app.packageName, app.icon, themed);
                    }
                }
            }

            // 7. Pre-warm Standalone Web Apps
            for (BridgePrefs.WebAppItem webApp : BridgePrefs.getWebApps(appCtx)) {
                if (webApp != null) {
                    ThemedIconFactory.createWebAppIcon(appCtx, webApp.title, webApp.url);
                }
            }
        } catch (Throwable ignored) {
            // Best-effort background cache warm-up
        }
    }

    private void loadAppsAsync() {
        final FleetModels.FleetSnapshot snapAtStart = currentSnapshot;
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final Context appCtx = getApplicationContext();
                final List<AppCatalog.AppEntry> loaded = AppCatalog.loadAll(LauncherActivity.this);
                final List<AppCatalog.AppEntry> dockApps = AppCatalog.pickDockApps(loaded, 4);
                final Map<String, String> categories = new HashMap<>(loaded.size());
                final Map<String, AppCatalog.AppEntry> pkgMap = new HashMap<>(loaded.size());
                PackageManager pm = getPackageManager();
                for (AppCatalog.AppEntry app : loaded) {
                    if (app != null) {
                        if (!categories.containsKey(app.packageName)) {
                            categories.put(app.packageName, classifyAppCategory(pm, app));
                        }
                        if (!pkgMap.containsKey(app.packageName)) {
                            pkgMap.put(app.packageName, app);
                        }
                    }
                }
                // Pre-warm visible Home & Dock bitmaps off the UI thread for zero-hitch 120fps frames
                prewarmVisibleIcons(appCtx, snapAtStart, dockApps, pkgMap);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        allApps = loaded;
                        currentDockApps = dockApps;
                        appsByPackage.clear();
                        appCategoryCache.clear();
                        appCategoryCache.putAll(categories);
                        appsByPackage.putAll(pkgMap);
                        rebuildDrawerBrowseUi();
                        rebuildPinnedHomeApps();
                        renderDock(dockApps);
                    }
                });
            }
        });
    }

    private String classifyAppCategory(PackageManager pm, AppCatalog.AppEntry app) {
        if (app == null) return CAT_TOOLS;
        int cat = ApplicationInfo.CATEGORY_UNDEFINED;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(app.packageName, 0);
            if (ai != null) {
                cat = ai.category;
            }
        } catch (Exception ignored) {}

        if (cat == ApplicationInfo.CATEGORY_GAME) return CAT_GAMES;
        if (cat == ApplicationInfo.CATEGORY_SOCIAL) return CAT_COMMS;
        if (cat == ApplicationInfo.CATEGORY_AUDIO
                || cat == ApplicationInfo.CATEGORY_VIDEO
                || cat == ApplicationInfo.CATEGORY_IMAGE
                || cat == ApplicationInfo.CATEGORY_NEWS) {
            return CAT_MEDIA;
        }
        if (cat == ApplicationInfo.CATEGORY_PRODUCTIVITY) return CAT_PRODUCTIVITY;
        if (cat == ApplicationInfo.CATEGORY_MAPS || cat == ApplicationInfo.CATEGORY_ACCESSIBILITY) {
            return CAT_TOOLS;
        }

        // Smart package/label fallback when CATEGORY_UNDEFINED
        String hay = (app.packageName + " " + app.label).toLowerCase(Locale.US);
        if (hay.contains("signal") || hay.contains("whatsapp") || hay.contains("telegram")
                || hay.contains("element") || hay.contains("zulip") || hay.contains("slack")
                || hay.contains("discord") || hay.contains("messag") || hay.contains("mms")
                || hay.contains("dialer") || hay.contains("phone") || hay.contains("contact")
                || hay.contains("mail") || hay.contains("chat") || hay.contains("meet")
                || hay.contains("zoom") || hay.contains("teams") || hay.contains("securesms")) {
            return CAT_COMMS;
        }
        if (hay.contains("game") || hay.contains("chess") || hay.contains("lichess")
                || hay.contains("retroarch") || hay.contains("steam") || hay.contains("minecraft")
                || hay.contains("puzzle") || hay.contains("dolphin") || hay.contains("ppsspp")) {
            return CAT_GAMES;
        }
        if (hay.contains("youtube") || hay.contains("spotify") || hay.contains("music")
                || hay.contains("podcast") || hay.contains("gallery") || hay.contains("photo")
                || hay.contains("camera") || hay.contains("vlc") || hay.contains("mpv")
                || hay.contains("plex") || hay.contains("netflix") || hay.contains("twitch")
                || hay.contains("audible") || hay.contains("reddit") || hay.contains("mastodon")
                || hay.contains("bluesky") || hay.contains("browser") || hay.contains("vanadium")
                || hay.contains("chrome") || hay.contains("firefox")) {
            return CAT_MEDIA;
        }
        if (hay.contains("docs") || hay.contains("sheets") || hay.contains("drive")
                || hay.contains("calendar") || hay.contains("note") || hay.contains("obsidian")
                || hay.contains("notion") || hay.contains("todo") || hay.contains("tasks")
                || hay.contains("keep") || hay.contains("office") || hay.contains("pdf")
                || hay.contains("term") || hay.contains("chompy") || hay.contains("rhubarb")
                || hay.contains("github") || hay.contains("code") || hay.contains("editor")
                || hay.contains("calc") || hay.contains("clock") || hay.contains("files")) {
            return CAT_PRODUCTIVITY;
        }
        return CAT_TOOLS;
    }

    private void buildDrawerCategoryChips() {
        if (drawerCategoryRow == null) return;
        drawerCategoryRow.removeAllViews();
        for (final String cat : DRAWER_CATEGORIES) {
            boolean selected = cat.equals(selectedDrawerCategory);
            TextView chip = new TextView(this);
            chip.setText(cat);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            chip.setTypeface(interMedium());
            chip.setBackground(selected
                    ? teRippleRect(OPXY_ACTIVE_PILL, 0, 16f)
                    : teRippleRect(0, 0, 16f));
            chip.setTextColor(selected ? OPXY_INK : OPXY_SECONDARY);
            chip.setPadding(dp(13), dp(6), dp(13), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(4));
            chip.setLayoutParams(lp);
            SpringAnimator.attachPressSpring(chip, 0.94f);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!cat.equals(selectedDrawerCategory)) {
                        Haptics.tick(LauncherActivity.this);
                        selectedDrawerCategory = cat;
                        buildDrawerCategoryChips();
                        rebuildFilteredDrawerApps();
                    }
                }
            });
            drawerCategoryRow.addView(chip);
        }
    }

    private void rebuildDrawerBrowseUi() {
        renderPredictedRow();
        rebuildFilteredDrawerApps();
    }

    private void renderPredictedRow() {
        if (drawerPredictedRow == null) return;
        drawerPredictedRow.removeAllViews();
        Set<String> hidden = BridgePrefs.getHiddenPackages(this);
        List<String> predictedPkgs = BridgePrefs.getTopPredictedPackages(this, 8);
        List<AppCatalog.AppEntry> shown = new ArrayList<>(5);
        for (String pkg : predictedPkgs) {
            if (shown.size() >= 5) break;
            if (hidden.contains(pkg)) continue;
            AppCatalog.AppEntry entry = appsByPackage.get(pkg);
            if (entry != null) {
                shown.add(entry);
            }
        }
        if (shown.isEmpty()) {
            drawerPredictedRow.setVisibility(View.GONE);
            return;
        }
        drawerPredictedRow.setVisibility(View.VISIBLE);
        for (final AppCatalog.AppEntry app : shown) {
            drawerPredictedRow.addView(makePredictedAppItem(app));
        }
        // Keep clean 5-slot symmetry when fewer than 5 predictions exist
        for (int i = shown.size(); i < 5; i++) {
            View spacer = new View(this);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1.0f));
            drawerPredictedRow.addView(spacer);
        }
    }

    private View makePredictedAppItem(final AppCatalog.AppEntry app) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setBackground(teRippleRect(0, 0, 4f));
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        cell.setPadding(dp(2), dp(4), dp(2), dp(4));

        FrameLayout frame = new FrameLayout(this);
        frame.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));
        bindAppIcon(iv, app);
        frame.addView(iv);

        View badge = new View(this);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
        blp.topMargin = dp(2);
        blp.rightMargin = dp(2);
        badge.setLayoutParams(blp);
        badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
        badge.setVisibility(BadgeNotificationListener.getBadgeCount(app.packageName) > 0
                ? View.VISIBLE : View.GONE);
        frame.addView(badge);

        cell.addView(frame);

        TextView tv = new TextView(this);
        tv.setText(app.label);
        tv.setTextColor(OPXY_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(interMedium());
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(2), dp(3), dp(2), 0);
        cell.addView(tv);

        SpringAnimator.attachPressSpring(cell);
        cell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                closeDrawer();
                launchAndroidApp(app);
            }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.tick(LauncherActivity.this);
                showAppPinSheet(app, false);
                return true;
            }
        });
        return cell;
    }

    private void rebuildFilteredDrawerApps() {
        filteredDrawerApps.clear();
        Set<String> hidden = BridgePrefs.getHiddenPackages(this);
        boolean showAll = CAT_ALL.equals(selectedDrawerCategory);
        for (AppCatalog.AppEntry app : allApps) {
            if (app == null || hidden.contains(app.packageName)) continue;
            if (showAll) {
                filteredDrawerApps.add(app);
            } else {
                String cat = appCategoryCache.get(app.packageName);
                if (selectedDrawerCategory.equals(cat)) {
                    filteredDrawerApps.add(app);
                }
            }
        }
        if (appGridAdapter != null) {
            appGridAdapter.notifyDataSetChanged();
        }
    }

    private void showScrubBubble(char letter, float centerY) {
        if (drawerScrubBubble == null || drawerAppsFrame == null) return;
        drawerScrubBubble.animate().cancel();
        drawerScrubBubble.setText(String.valueOf(letter));
        drawerScrubBubble.setAlpha(1f);
        drawerScrubBubble.setVisibility(View.VISIBLE);
        int bubbleH = drawerScrubBubble.getHeight() > 0 ? drawerScrubBubble.getHeight() : dp(54);
        int maxTop = Math.max(0, drawerAppsFrame.getHeight() - bubbleH);
        float topY = Math.max(0f, Math.min(maxTop, centerY - (bubbleH * 0.5f)));
        drawerScrubBubble.setTranslationY(topY);
    }

    private void hideScrubBubble() {
        if (drawerScrubBubble == null) return;
        drawerScrubBubble.animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        drawerScrubBubble.setVisibility(View.GONE);
                        drawerScrubBubble.setAlpha(1f);
                    }
                })
                .start();
    }

    private void scrollDrawerToLetter(char letter) {
        if (drawerAppsGrid == null || filteredDrawerApps.isEmpty()) return;
        if (letter == '★') {
            drawerAppsGrid.setSelection(0);
            return;
        }
        if (letter == '#') {
            for (int i = 0; i < filteredDrawerApps.size(); i++) {
                String lbl = filteredDrawerApps.get(i).label;
                if (lbl != null && !lbl.isEmpty()) {
                    char first = Character.toUpperCase(lbl.charAt(0));
                    if (first < 'A' || first > 'Z') {
                        drawerAppsGrid.setSelection(i);
                        return;
                    }
                }
            }
            drawerAppsGrid.setSelection(filteredDrawerApps.size() - 1);
            return;
        }
        char target = Character.toUpperCase(letter);
        for (int i = 0; i < filteredDrawerApps.size(); i++) {
            String lbl = filteredDrawerApps.get(i).label;
            if (lbl != null && !lbl.isEmpty()) {
                char first = Character.toUpperCase(lbl.charAt(0));
                if (first >= target && first <= 'Z') {
                    drawerAppsGrid.setSelection(i);
                    return;
                }
            }
        }
        drawerAppsGrid.setSelection(filteredDrawerApps.size() - 1);
    }

    private void rebuildPinnedHomeApps() {
        pinnedHomeApps.clear();
        List<String> pinnedPkgs = BridgePrefs.getPinnedHomePackages(this);
        if (!pinnedPkgs.isEmpty() && !appsByPackage.isEmpty()) {
            for (String pkg : pinnedPkgs) {
                AppCatalog.AppEntry entry = appsByPackage.get(pkg);
                if (entry != null) {
                    pinnedHomeApps.add(entry);
                }
            }
        }
        rebuildHomeItems();
    }

    private void launchAndroidApp(AppCatalog.AppEntry app) {
        if (app == null) return;
        Haptics.click(this);
        BridgePrefs.recordAppLaunch(this, app.packageName);
        ContinuityClient.pushPresenceAsync(
                this,
                "app",
                app.label,
                app.packageName,
                null,
                null,
                null,
                app.packageName);
        if (ChompyLauncher.PKG_CHOMPY.equals(app.packageName)
                || ChompyLauncher.PKG_RHUBARB.equals(app.packageName)) {
            FleetClient.disownAllAsync(LauncherActivity.this);
        }
        app.launch(LauncherActivity.this);
    }

    private void renderDock(List<AppCatalog.AppEntry> dockApps) {
        dockLayout.removeAllViews();
        for (final AppCatalog.AppEntry app : dockApps) {
            dockLayout.addView(makeDockAppItem(app, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchAndroidApp(app);
                }
            }, new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Haptics.tick(LauncherActivity.this);
                    showAppPinSheet(app, false);
                    return true;
                }
            }));
        }
        dockLayout.addView(makeDockVectorItem("Apps", R.drawable.ic_apps, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(LauncherActivity.this);
                openDrawer(false);
            }
        }));
    }

    private LinearLayout createDockSlotLayout() {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        item.setBackground(teRippleRect(0, 0, 14f));
        item.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        item.setPadding(dp(2), dp(2), dp(2), dp(2));
        item.setClipChildren(false);
        item.setClipToPadding(false);
        return item;
    }

    private FrameLayout createDockIconContainer() {
        FrameLayout frame = new FrameLayout(this);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(52), dp(52));
        flp.gravity = Gravity.CENTER_HORIZONTAL;
        frame.setLayoutParams(flp);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        return frame;
    }

    private TextView createDockLabel(String text) {
        TextView tv = new TextView(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(4);
        tv.setLayoutParams(tlp);
        tv.setText(text != null ? text : "");
        tv.setTextColor(OPXY_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(OpFonts.medium(this));
        tv.setGravity(Gravity.CENTER_HORIZONTAL);
        tv.setSingleLine(true);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private View makeDockAppItem(AppCatalog.AppEntry app, View.OnClickListener click,
                                 View.OnLongClickListener longClick) {
        LinearLayout item = createDockSlotLayout();
        FrameLayout frame = createDockIconContainer();

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        bindAppIcon(iv, app);
        frame.addView(iv);

        View badge = new View(this);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
        blp.topMargin = dp(2);
        blp.setMarginEnd(dp(2));
        badge.setLayoutParams(blp);
        badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
        badge.setVisibility(BadgeNotificationListener.getBadgeCount(app.packageName) > 0
                ? View.VISIBLE : View.GONE);
        frame.addView(badge);

        item.addView(frame);
        item.addView(createDockLabel(app.label));

        SpringAnimator.attachPressSpring(item);
        item.setOnClickListener(click);
        item.setOnLongClickListener(longClick);
        return item;
    }

    private View makeDockVectorItem(String label, int iconRes, View.OnClickListener click) {
        LinearLayout item = createDockSlotLayout();
        FrameLayout frame = createDockIconContainer();

        ImageView iv = new ImageView(this);
        iv.setLayoutParams(new FrameLayout.LayoutParams(dp(52), dp(52), Gravity.CENTER));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(SessionIconFactory.createVectorKeyIcon(this, iconRes, OPXY_INK));
        frame.addView(iv);

        item.addView(frame);
        item.addView(createDockLabel(label));

        SpringAnimator.attachPressSpring(item);
        item.setOnClickListener(click);
        return item;
    }

    private TextView makeSectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(OPXY_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(interMedium());
        tv.setPadding(dp(2), dp(14), dp(2), dp(6));
        return tv;
    }

    private View makeSearchRowBitmap(String title, String subtitle, Bitmap icon, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(38), dp(38));
        ilp.setMarginEnd(dp(12));
        iv.setLayoutParams(ilp);
        iv.setImageBitmap(icon);
        return buildSearchRow(title, subtitle, iv, click);
    }

    private View makeSearchRowDrawable(String title, String subtitle,
                                       Drawable icon, View.OnClickListener click) {
        ImageView iv = null;
        if (icon != null) {
            iv = new ImageView(this);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(36), dp(36));
            ilp.setMarginEnd(dp(12));
            iv.setLayoutParams(ilp);
            iv.setImageDrawable(icon);
        }
        return buildSearchRow(title, subtitle, iv, click);
    }

    private View buildSearchRow(String title, String subtitle, View leading, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(teRippleRect(OPXY_CARD, OPXY_HAIRLINE, 14f));
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);

        if (leading != null) {
            row.addView(leading);
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(OPXY_INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitle);
            sub.setTextColor(OPXY_SECONDARY);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            sub.setMaxLines(1);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(sub);
        }

        row.addView(col);
        SpringAnimator.attachPressSpring(row, 0.97f);
        row.setOnClickListener(click);
        return row;
    }

    private void showToast(String msg, boolean err) {
        toastView.animate().cancel();
        toastView.setAlpha(1f);
        toastView.setText(msg != null ? msg : "");
        toastView.setBackground(teRect(OPXY_SURFACE, err ? OPXY_RED : OPXY_HAIRLINE, 18f));
        toastView.setTextColor(err ? OPXY_RED : OPXY_INK);
        toastView.setVisibility(View.VISIBLE);
        mainHandler.removeCallbacks(clearToastRunnable);
        mainHandler.postDelayed(clearToastRunnable, 2600L);
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && v != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable createFolderHoverRingDrawable() {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(0x24FF4500);
        d.setStroke(Math.max(2, dp(2)), OPXY_ORANGE);
        return d;
    }

    private static final class SessionGridViewHolder {
        final LinearLayout cell;
        final FrameLayout iconFrame;
        final ImageView folderRing;
        final ImageView icon;
        final ImageView blockedLed;
        final View badge;
        final TextView label;
        final TextView tailPreview;
        ObjectAnimator blockedBreathAnim;
        HomeGridItem boundItem;
        int boundPosition = -1;

        SessionGridViewHolder(LinearLayout cell, FrameLayout iconFrame, ImageView folderRing,
                              ImageView icon, ImageView blockedLed, View badge,
                              TextView label, TextView tailPreview) {
            this.cell = cell;
            this.iconFrame = iconFrame;
            this.folderRing = folderRing;
            this.icon = icon;
            this.blockedLed = blockedLed;
            this.badge = badge;
            this.label = label;
            this.tailPreview = tailPreview;
        }
    }

    private void startBlockedLedBreath(SessionGridViewHolder holder) {
        if (holder == null || holder.blockedLed == null) return;
        holder.blockedLed.setVisibility(View.VISIBLE);
        if (holder.blockedBreathAnim != null && holder.blockedBreathAnim.isRunning()) {
            return;
        }
        stopBlockedLedBreath(holder, false);
        holder.blockedLed.setAlpha(1.0f);
        ObjectAnimator anim = ObjectAnimator.ofFloat(holder.blockedLed, View.ALPHA, 1.0f, 0.65f);
        anim.setDuration(1200L);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        holder.blockedBreathAnim = anim;
        if (activityResumed) {
            anim.start();
        }
    }

    private void stopBlockedLedBreath(SessionGridViewHolder holder, boolean hideLed) {
        if (holder == null) return;
        if (holder.blockedBreathAnim != null) {
            holder.blockedBreathAnim.cancel();
            holder.blockedBreathAnim = null;
        }
        if (holder.blockedLed != null) {
            holder.blockedLed.setAlpha(1.0f);
            if (hideLed) {
                holder.blockedLed.setVisibility(View.GONE);
            }
        }
    }

    private void stopAllBlockedLedBreathing() {
        if (sessionsGrid == null) return;
        int count = sessionsGrid.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = sessionsGrid.getChildAt(i);
            if (child != null && child.getTag() instanceof SessionGridViewHolder) {
                stopBlockedLedBreath((SessionGridViewHolder) child.getTag(), false);
            }
        }
    }

    /**
     * Zero-GC recycled adapter rendering Teenage Engineering machined hardware keycap tiles,
     * 2x2 rack folders, Rex sessions (with host Space LED pips & compact live tail previews),
     * pinned apps, web apps, Fold app pairs, and a machined "+ NEW" keycap.
     */
    private final class SessionGridAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return homeItems.size();
        }

        @Override
        public Object getItem(int position) {
            return homeItems.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final SessionGridViewHolder holder;
            if (convertView != null && convertView.getTag() instanceof SessionGridViewHolder) {
                holder = (SessionGridViewHolder) convertView.getTag();
            } else {
                final LinearLayout cell = new LinearLayout(LauncherActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setBackground(teRippleRect(0, 0, 4f));
                cell.setPadding(dp(4), dp(6), dp(4), dp(6));
                cell.setClipChildren(false);
                cell.setClipToPadding(false);

                FrameLayout iconFrame = new FrameLayout(LauncherActivity.this);
                iconFrame.setLayoutParams(new LinearLayout.LayoutParams(dp(66), dp(66)));
                iconFrame.setClipChildren(false);
                iconFrame.setClipToPadding(false);

                ImageView folderRing = new ImageView(LauncherActivity.this);
                folderRing.setLayoutParams(new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                folderRing.setImageDrawable(createFolderHoverRingDrawable());
                folderRing.setVisibility(View.GONE);
                iconFrame.addView(folderRing);

                ImageView icon = new ImageView(LauncherActivity.this);
                icon.setLayoutParams(new FrameLayout.LayoutParams(dp(62), dp(62), Gravity.CENTER));
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iconFrame.addView(icon);

                // Calm 12 o'clock Vermilion breathing LED aligned with the OP-1 keycap LED socket
                ImageView blockedLed = new ImageView(LauncherActivity.this);
                int ledSizePx = dp(12);
                FrameLayout.LayoutParams ledLp = new FrameLayout.LayoutParams(
                        ledSizePx, ledSizePx, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                ledLp.topMargin = Math.round(dp(2) + (44f / 192f) * dp(62) - (ledSizePx * 0.5f));
                blockedLed.setLayoutParams(ledLp);
                blockedLed.setScaleType(ImageView.ScaleType.FIT_CENTER);
                blockedLed.setImageBitmap(SessionIconFactory.createBlockedLedBitmap());
                blockedLed.setVisibility(View.GONE);
                iconFrame.addView(blockedLed);

                View badge = new View(LauncherActivity.this);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
                blp.topMargin = dp(2);
                blp.rightMargin = dp(2);
                badge.setLayoutParams(blp);
                badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
                badge.setVisibility(View.GONE);
                iconFrame.addView(badge);

                cell.addView(iconFrame);

                TextView label = makeIconLabel("");
                cell.addView(label);

                TextView tailPreview = makeTailPreviewLabel();
                cell.addView(tailPreview);

                holder = new SessionGridViewHolder(
                        cell, iconFrame, folderRing, icon, blockedLed, badge, label, tailPreview);
                cell.setTag(holder);

                cell.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View v) {
                        HomeGridItem bound = holder.boundItem;
                        if (bound != null
                                && bound.type == HomeGridItem.TYPE_SESSION
                                && bound.session != null
                                && SessionIconFactory.isBlockedStatus(bound.session.status)) {
                            startBlockedLedBreath(holder);
                        }
                    }

                    @Override
                    public void onViewDetachedFromWindow(View v) {
                        stopBlockedLedBreath(holder, false);
                    }
                });

                SpringAnimator.attachPressSpring(cell);
                cell.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (draggingHomeItem != null || dragPendingItem != null) return;
                        HomeGridItem bound = holder.boundItem;
                        if (bound == null) return;
                        if (bound.type == HomeGridItem.TYPE_FOLDER && bound.folderName != null) {
                            Haptics.click(LauncherActivity.this);
                            showFolderDialog(bound.folderName);
                        } else if (bound.type == HomeGridItem.TYPE_SESSION && bound.session != null) {
                            Haptics.click(LauncherActivity.this);
                            String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
                            SessionWindowActivity.launchFromView(
                                    LauncherActivity.this, bound.session, baseUrl, holder.cell);
                        } else if (bound.type == HomeGridItem.TYPE_APP && bound.app != null) {
                            launchAndroidApp(bound.app);
                        } else if (bound.type == HomeGridItem.TYPE_WEB_APP && bound.webApp != null) {
                            Haptics.click(LauncherActivity.this);
                            WebAppWindowActivity.launch(
                                    LauncherActivity.this, bound.webApp.title, bound.webApp.url, holder.cell);
                        } else if (bound.type == HomeGridItem.TYPE_APP_PAIR && bound.appPair != null) {
                            Haptics.click(LauncherActivity.this);
                            AppShortcutsHelper.launchAppPair(
                                    LauncherActivity.this, bound.appPair.leftPkg, bound.appPair.rightPkg);
                        } else if (bound.type == HomeGridItem.TYPE_NEW) {
                            Haptics.click(LauncherActivity.this);
                            showAddMenuSheet();
                        }
                    }
                });
                cell.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        return armHomeItemLongPress(holder.boundItem, holder.cell);
                    }
                });
            }

            final HomeGridItem item = homeItems.get(position);
            holder.boundItem = item;
            holder.boundPosition = position;

            // 1. Circular 2x2 Folder Dish
            if (item.type == HomeGridItem.TYPE_FOLDER) {
                stopBlockedLedBreath(holder, true);
                setIconLayoutSize(holder.icon, dp(62), 0);
                holder.icon.setBackground(null);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                List<Bitmap> previews = buildFolderPreviewBitmaps(item.folderKeys);
                holder.icon.setImageBitmap(SessionIconFactory.createFolderIcon(LauncherActivity.this, previews));
                holder.badge.setVisibility(View.GONE);
                holder.label.setText(item.folderName);
                holder.label.setTextColor(OPXY_INK);
                holder.tailPreview.setVisibility(View.GONE);
            } else if (item.type == HomeGridItem.TYPE_SESSION && item.session != null) {
                // 2. Active Rex Session Circular OP-1 Key + Compact Tail Preview
                FleetModels.SessionInfo s = item.session;
                String baseUrl = currentSnapshot != null ? currentSnapshot.activeBaseUrl : "";
                String clean = s.cleanTitle();
                String slug = s.hostSlug(baseUrl);
                boolean warmLive = RexSessionPool.getInstance(LauncherActivity.this).isWarmLive(s.uniqueKey());
                boolean isBlocked = SessionIconFactory.isBlockedStatus(s.status);

                setIconLayoutSize(holder.icon, dp(62), 0);
                holder.icon.setBackground(null);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                holder.icon.setImageBitmap(SessionIconFactory.createIcon(
                        LauncherActivity.this, clean, slug, s.status, warmLive, isBlocked));

                if (isBlocked) {
                    startBlockedLedBreath(holder);
                } else {
                    stopBlockedLedBreath(holder, true);
                }

                boolean expanded = BridgePrefs.isSessionExpanded(LauncherActivity.this, s.uniqueKey());
                if (expanded) {
                    holder.badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
                    holder.badge.setVisibility(View.VISIBLE);
                } else {
                    holder.badge.setVisibility(View.GONE);
                }

                holder.label.setText(item.displayLabel());
                holder.label.setTextColor(OPXY_INK);

                if (s.attentionMessage != null && !s.attentionMessage.trim().isEmpty()) {
                    holder.tailPreview.setText(s.attentionMessage.trim());
                    holder.tailPreview.setTextColor("error".equalsIgnoreCase(s.status) ? OPXY_RED : OPXY_ORANGE);
                    holder.tailPreview.setVisibility(View.VISIBLE);
                } else {
                    holder.tailPreview.setVisibility(View.GONE);
                }
            } else if (item.type == HomeGridItem.TYPE_APP && item.app != null) {
                // 3. Pinned Favorite Android App (Circular OP-1 Key)
                stopBlockedLedBreath(holder, true);
                setIconLayoutSize(holder.icon, dp(62), 0);
                holder.icon.setBackground(null);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                bindAppIcon(holder.icon, item.app);
                int unread = BadgeNotificationListener.getBadgeCount(item.app.packageName);
                if (unread > 0) {
                    holder.badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
                    holder.badge.setVisibility(View.VISIBLE);
                } else {
                    holder.badge.setVisibility(View.GONE);
                }
                holder.label.setText(item.app.label);
                holder.label.setTextColor(OPXY_INK);
                holder.tailPreview.setVisibility(View.GONE);
            } else if (item.type == HomeGridItem.TYPE_WEB_APP && item.webApp != null) {
                // 4. Standalone Web App
                stopBlockedLedBreath(holder, true);
                setIconLayoutSize(holder.icon, dp(62), 0);
                holder.icon.setBackground(null);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                holder.icon.setImageBitmap(ThemedIconFactory.createWebAppIcon(
                        LauncherActivity.this, item.webApp.title, item.webApp.url));
                holder.badge.setVisibility(View.GONE);
                holder.label.setText(item.webApp.title);
                holder.label.setTextColor(OPXY_INK);
                holder.tailPreview.setVisibility(View.GONE);
            } else if (item.type == HomeGridItem.TYPE_APP_PAIR && item.appPair != null) {
                // 5. 1-Tap Fold App Pair
                stopBlockedLedBreath(holder, true);
                setIconLayoutSize(holder.icon, dp(62), 0);
                holder.icon.setBackground(null);
                holder.icon.setImageTintList(null);
                holder.icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                holder.icon.setImageBitmap(resolveAppPairBitmap(item.appPair));
                holder.badge.setVisibility(View.GONE);
                holder.label.setText(item.appPair.title);
                holder.label.setTextColor(OPXY_INK);
                holder.tailPreview.setVisibility(View.GONE);
            } else {
                // 6. Final icon: Circular OP-1 matte "+" key
                stopBlockedLedBreath(holder, true);
                setIconLayoutSize(holder.icon, dp(56), dp(15));
                holder.icon.setBackground(teCircle(OPXY_KEYCAP, OPXY_HAIRLINE));
                holder.icon.setImageResource(R.drawable.ic_plus);
                holder.icon.setImageTintList(ColorStateList.valueOf(OPXY_ORANGE));
                holder.icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                holder.badge.setVisibility(View.GONE);
                holder.label.setText("New");
                holder.label.setTextColor(OPXY_SECONDARY);
                holder.tailPreview.setVisibility(View.GONE);
            }

            // Apply live drag source dim & hovered folder ring cleanly across rebinds
            String key = item.stableKey();
            boolean isDraggedSource = (draggingHomeItem != null && key.equals(draggingHomeItemKey));
            holder.cell.setAlpha(isDraggedSource ? 0.25f : 1.0f);

            boolean showRing = (draggingHomeItem != null && hoverRingActive && key.equals(hoverFolderTargetKey));
            holder.folderRing.setVisibility(showRing ? View.VISIBLE : View.GONE);
            float targetScale = showRing ? 1.07f : 1.0f;
            holder.iconFrame.setScaleX(targetScale);
            holder.iconFrame.setScaleY(targetScale);

            return holder.cell;
        }

        private void setIconLayoutSize(ImageView icon, int sizePx, int paddingPx) {
            ViewGroup.LayoutParams lp = icon.getLayoutParams();
            if (lp != null && (lp.width != sizePx || lp.height != sizePx)) {
                lp.width = sizePx;
                lp.height = sizePx;
                icon.setLayoutParams(lp);
            }
            if (icon.getPaddingLeft() != paddingPx || icon.getPaddingTop() != paddingPx) {
                icon.setPadding(paddingPx, paddingPx, paddingPx, paddingPx);
            }
        }

        private TextView makeIconLabel(String text) {
            TextView tv = new TextView(LauncherActivity.this);
            tv.setText(text);
            tv.setTextColor(OPXY_INK);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            tv.setTypeface(interMedium());
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dp(2), dp(5), dp(2), 0);
            return tv;
        }

        private TextView makeTailPreviewLabel() {
            TextView tv = new TextView(LauncherActivity.this);
            tv.setTextColor(OPXY_SECONDARY);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            tv.setTypeface(interRegular());
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dp(2), dp(1), dp(2), 0);
            tv.setVisibility(View.GONE);
            return tv;
        }
    }

    private final class AppGridAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return filteredDrawerApps.size();
        }

        @Override
        public Object getItem(int position) {
            return filteredDrawerApps.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final AppCatalog.AppEntry app = filteredDrawerApps.get(position);
            LinearLayout cell;
            ImageView iv;
            View badge;
            TextView tv;
            if (convertView instanceof LinearLayout && convertView.getTag() instanceof View[]) {
                cell = (LinearLayout) convertView;
                View[] h = (View[]) convertView.getTag();
                iv = (ImageView) h[0];
                badge = h[1];
                tv = (TextView) h[2];
            } else {
                cell = new LinearLayout(LauncherActivity.this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setBackground(teRippleRect(0, 0, 14f));
                cell.setPadding(dp(4), dp(6), dp(4), dp(6));

                FrameLayout iconFrame = new FrameLayout(LauncherActivity.this);
                iconFrame.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));

                iv = new ImageView(LauncherActivity.this);
                iv.setLayoutParams(new FrameLayout.LayoutParams(dp(50), dp(50), Gravity.CENTER));
                iconFrame.addView(iv);

                badge = new View(LauncherActivity.this);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END);
                blp.topMargin = dp(2);
                blp.rightMargin = dp(2);
                badge.setLayoutParams(blp);
                badge.setBackground(teCircleLedDrawable(OPXY_ORANGE));
                badge.setVisibility(View.GONE);
                iconFrame.addView(badge);

                cell.addView(iconFrame);

                tv = new TextView(LauncherActivity.this);
                tv.setTextColor(OPXY_INK);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                tv.setTypeface(interMedium());
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(1);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setPadding(0, dp(5), 0, 0);
                cell.addView(tv);

                SpringAnimator.attachPressSpring(cell);
                cell.setTag(new View[] { iv, badge, tv });
            }

            bindAppIcon(iv, app);
            badge.setVisibility(BadgeNotificationListener.getBadgeCount(app.packageName) > 0
                    ? View.VISIBLE : View.GONE);
            tv.setText(app.label);
            cell.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closeDrawer();
                    launchAndroidApp(app);
                }
            });
            cell.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Haptics.tick(LauncherActivity.this);
                    showAppPinSheet(app, false);
                    return true;
                }
            });
            return cell;
        }
    }
}
