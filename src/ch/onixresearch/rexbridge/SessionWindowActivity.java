package ch.onixresearch.rexbridge;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Standalone native Android app window for an individual Rex session, powered by native
 * libghostty-vt (ARM64 SIMD JNI) and process-wide persistent {@link RexSessionPool}.
 *
 * Features a floating AGSL refractive Liquid Glass Dynamic Island capsule with non-overlapping
 * alert + toast stacking, true 2-pane unfolded canvas with draggable frosted splitter,
 * hinge-aware Tabletop "Pocket Laptop" cockpit deck, floating contextual semantic smart chips,
 * Tailnet Speaches/Whisper code dictation with seamless on-device fallback, 1-tap camera /
 * whiteboard upload, virtual 120Hz haptic trackpad popover, Mosh-style predictive local echo,
 * unfolded Pixel 9 Pro Fold session rail, and slide-over Port Mesh preview drawer.
 */
public final class SessionWindowActivity extends Activity {
    public static final String EXTRA_HOST = "host";
    public static final String EXTRA_HOST_ID = "host_id";
    public static final String EXTRA_SESSION_ID = "session_id";
    public static final String EXTRA_BLOCK_ID = "block_id";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_HOST_SLUG = "host_slug";
    public static final String EXTRA_RESOLVED_HOST = "resolved_host";
    public static final String EXTRA_STATUS = "status";
    public static final String EXTRA_BASE_URL = "base_url";

    private static final int UNFOLDED_DP_THRESHOLD = 580;
    private static final int REQ_RECORD_AUDIO = 301;
    private static final int REQ_PICK_IMAGE = 302;
    private static final int REQ_CAMERA_PERMISSION = 303;
    private static final int REQ_CAPTURE_PHOTO = 304;
    private static final int REQ_MEDIA_IMAGES_PERMISSION = 305;
    private static final int MAX_UPLOAD_BYTES = 8 * 1024 * 1024;
    private static final int CAMERA_DOWNSCALE_THRESHOLD_BYTES = 6 * 1024 * 1024;
    private static final long PTT_HOLD_THRESHOLD_MS = 260L;
    private static final int KEYBAR_LAYER_COUNT = 3;
    private static final int COPY_LAST_LINES_COUNT = 40;

    private static final float SPLIT_MIN_WEIGHT = 0.28f;
    private static final float SPLIT_MAX_WEIGHT = 0.72f;
    private static final float SPLIT_SNAP_CENTER = 0.50f;
    private static final float SPLIT_SNAP_EPSILON = 0.025f;

    // Hinge-aware Tabletop "Pocket Laptop" angle thresholds with 6° hysteresis
    private static final float HINGE_ENTER_MIN_DEG = 72f;
    private static final float HINGE_ENTER_MAX_DEG = 142f;
    private static final float HINGE_EXIT_MIN_DEG = 66f;
    private static final float HINGE_EXIT_MAX_DEG = 148f;

    private static final long SMART_CHIPS_DEBOUNCE_MS = 650L;
    private static final long DESKTOP_CLIPBOARD_TTL_MS = 60_000L;
    private static final long BEAM_CLIPBOARD_MAX_AGE_MS = 120_000L;
    private static final int DESKTOP_CLIPBOARD_SNIPPET_MAX = 24;
    private static final long PREDICTIVE_ECHO_RTT_THRESHOLD_MS = 80L;
    private static final long TELEMETRY_POLL_MS = 1000L;

    // Authentic OP-XY / EP-133 True Neutral Monochrome + TE Vermilion Accent
    private static final int OPXY_OLED_BLACK = 0xFF000000;
    private static final int OPXY_HEADER_BG = 0xFF080808;
    private static final int OPXY_BAR = 0xFF0A0A0A;
    private static final int OPXY_CARD = 0xFF111111;
    private static final int OPXY_KEYCAP = 0xFF161616;
    private static final int OPXY_KEYCAP_ALT = 0xFF171717;
    private static final int OPXY_BUTTON_CIRCLE = 0xFF181818;
    private static final int OPXY_RAISED_KEY = 0xFF1E1E1E;
    private static final int OPXY_CHIPS_HAIRLINE = 0xFF1E1E1E;
    private static final int OPXY_HAIRLINE = 0xFF242424;
    private static final int OPXY_KEYCAP_RIM = 0xFF262626;
    private static final int OPXY_BORDER_ACTIVE = 0xFF333333;
    private static final int OPXY_VERMILION = 0xFFFF4500;
    private static final int OPXY_LIVE_GREEN = 0xFF2EBD6E;
    private static final int OPXY_OCHRE = 0xFFE5A93C;
    private static final int OPXY_ERROR_RED = 0xFFE53935;
    private static final int OPXY_STEEL_BLUE = 0xFF7890A8;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_SECONDARY = 0xFF8A8A88;
    private static final int OPXY_MUTED = 0xFF555553;

    private static final Typeface SANS_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface SANS_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private static volatile boolean sInterLoaded = false;
    private static Typeface sInterRegular = null;
    private static Typeface sInterMedium = null;
    private static Typeface sInterSemiBold = null;

    private static void ensureInterLoaded(Context ctx) {
        if (sInterLoaded || ctx == null) return;
        synchronized (SessionWindowActivity.class) {
            if (sInterLoaded) return;
            Typeface reg = null;
            Typeface med = null;
            Typeface semi = null;
            try {
                reg = new Typeface.Builder(ctx.getAssets(), "fonts/inter-var.ttf")
                        .setFontVariationSettings("'wght' 450")
                        .build();
                med = new Typeface.Builder(ctx.getAssets(), "fonts/inter-var.ttf")
                        .setFontVariationSettings("'wght' 550")
                        .build();
                semi = new Typeface.Builder(ctx.getAssets(), "fonts/inter-var.ttf")
                        .setFontVariationSettings("'wght' 650")
                        .build();
            } catch (Throwable ignored) {
                // Fall back cleanly to sans-serif* when inter-var.ttf is absent.
            }
            sInterRegular = reg != null ? reg : SANS_REGULAR;
            sInterMedium = med != null ? med : SANS_MEDIUM;
            sInterSemiBold = semi != null ? semi : SANS_MEDIUM;
            sInterLoaded = true;
        }
    }

    private Typeface interRegular() {
        ensureInterLoaded(this);
        return sInterRegular != null ? sInterRegular : SANS_REGULAR;
    }

    private Typeface interMedium() {
        ensureInterLoaded(this);
        return sInterMedium != null ? sInterMedium : SANS_MEDIUM;
    }

    private Typeface interSemiBold() {
        ensureInterLoaded(this);
        return sInterSemiBold != null ? sInterSemiBold : SANS_MEDIUM;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Views — Hardware Telemetry Top Bar & Overlay Stack
    private LinearLayout rootLayout;
    private LinearLayout islandCapsule;
    private LinearLayout islandPrimaryRow;
    private LinearLayout headerTitleGroup;
    private LinearLayout islandExpandRow;
    private View accessoryBarContainer;
    private boolean imeVisible = false;
    private final Set<WindowInsetsAnimation> activeImeAnimations = new HashSet<>();
    private boolean imeResizeFrozen = false;
    private boolean splitDragResizeFrozen = false;
    private boolean imePinPrimaryBottom = false;
    private boolean imePinSecondaryBottom = false;
    private String lastModeLabel = "connecting";
    private View statusDot;
    private TextView titleView;
    private TextView subtitleView;
    private TextView toastView;
    private ImageButton backBtn;
    private ImageButton portsBtn;
    private ImageButton approveBtn;
    private ImageButton beamBtn;
    private ImageButton moreBtn;
    private View attentionDot;
    private TextView attentionText;
    private TextView attentionApproveBtn;
    private TextView attentionJumpBtn;

    // Primary & Secondary 2-Pane Terminal Views
    private FrameLayout primaryPaneContainer;
    private GhosttyTerminalView ghosttyView;
    private View splitDivider;
    private View splitHandle;
    private LinearLayout secondaryPaneContainer;
    private LinearLayout secondaryHeader;
    private View secondaryStatusDot;
    private TextView secondaryTitleView;
    private TextView secondarySwapBtn;
    private ImageButton secondaryCloseBtn;
    private GhosttyTerminalView secondaryGhosttyView;

    // Floating Semantic Smart Chips
    private HorizontalScrollView smartChipsScroll;
    private LinearLayout smartChipsRow;
    private final AtomicBoolean smartChipsPending = new AtomicBoolean(false);
    private final AtomicBoolean continuityFetchInFlight = new AtomicBoolean(false);
    private final Set<String> consumedClipboardIds = new HashSet<>();
    private String lastSmartChipsSignature = "";
    private volatile String lastBeamedClipText = "";

    // Tabletop "Pocket Laptop" Deck
    private LinearLayout tabletopDeck;
    private LinearLayout tabletopKeysContainer;
    private HapticTrackpadView tabletopTrackpad;
    private TextView tabletopCtrlBtn;
    private TextView tabletopAltBtn;
    private SensorManager sensorManager;
    private Sensor hingeSensor;
    private boolean hingeListenerRegistered = false;
    private boolean hingeTabletopEngaged = false;
    private boolean manualTabletopOverride = false;
    private boolean manualTabletopActive = false;

    // Virtual Haptic Trackpad Popover
    private FrameLayout trackpadOverlay;
    private HapticTrackpadView trackpadOverlayView;
    private ImageButton trackpadCloseBtn;
    private TextView trackpadTogglePill;

    // Accessory Bar & Voice Views
    private LinearLayout keybarRow;
    private LinearLayout keybar;
    private ImageButton voiceBtn;
    private ImageButton cameraBtn;
    private TextView keybarLayerBtn;
    private int keybarLayer = 1; // 1=core, 2=agent, 3=fleet
    private LinearLayout voiceBar;
    private VoiceWaveformView voiceWaveform;
    private TextView voiceText;
    private TextView voiceStopBtn;

    // Fold rail
    private ScrollView foldRailScroll;
    private View foldRailDivider;
    private LinearLayout foldRail;

    // Floating Selection Copy Pill
    private LinearLayout copyPill;
    private TextView copyPillText;
    private int selectionPane = 0;

    // Slide-over Port Mesh preview drawer
    private View portDrawerDivider;
    private LinearLayout portDrawer;
    private TextView portTitleView;
    private LinearLayout portPillsRow;
    private WebView portWebView;
    private boolean portWebViewInitialized = false;
    private String activePreviewUrl = "";

    // Sticky modifier chips
    private TextView ctrlChip;
    private TextView altChip;
    private TextView shiftChip;
    private boolean ctrlLatched = false;
    private boolean altLatched = false;
    private boolean shiftLatched = false;

    // Primary session identity
    private String host = "";
    private String hostId = "";
    private String sessionId = "";
    private String blockId = "";
    private String title = "Rex Session";
    private String hostSlug = "bd";
    private String resolvedHost = "workstation";
    private String status = "idle";
    private String activeBaseUrl = "";

    // Secondary session identity (2-Pane Unfolded Canvas)
    private String secondaryHost = "";
    private String secondaryHostId = "";
    private String secondarySessionId = "";
    private String secondaryBlockId = "";
    private String secondaryTitle = "Secondary";
    private String secondaryHostSlug = "bd";
    private String secondaryResolvedHost = "workstation";
    private String secondaryStatus = "idle";
    private String secondaryActiveBaseUrl = "";
    private boolean secondaryActive = false;
    private boolean secondaryAttached = false;
    private boolean attemptedSavedSecondaryRestore = false;
    private int focusedPane = 0; // 0 = primary, 1 = secondary
    private float splitPrimaryWeight = 0.50f;
    private boolean splitSnappedCenter = true;

    // Persistent pool + live state
    private RexSessionPool.PooledSession pooledSession;
    private RexSessionPool.PooledSession secondaryPooledSession;
    private String lastTaskDescKey = "";
    private String selectedTerminalText = "";
    private FleetModels.SessionInfo currentAttentionOther;
    private String lastExpandedAttentionKey = "";
    private boolean islandExpanded = false;
    private boolean receiverRegistered = false;

    // Inline speech-to-PTY dictation (Tailnet Speaches/Whisper + Android fallback)
    private SpeachesVoiceClient speachesClient;
    private SpeechRecognizer speechRecognizer;
    private boolean voiceListening = false;
    private boolean usingSpeachesVoice = false;
    private boolean pttSessionActive = false;

    // Pending temporary camera capture MediaStore URI
    private Uri pendingCameraCaptureUri = null;
    private String pendingUploadHost = null;
    private String pendingUploadSessionId = null;
    private int pendingUploadPane = 0;

    public static void launch(Context ctx, FleetModels.SessionInfo session, String activeBaseUrl) {
        if (session == null) return;
        NotificationHelper.cancel(ctx, NotificationHelper.sessionNotificationId(session.uniqueKey()));
        FleetClient.disownAllAsync(ctx);
        Intent intent = buildLaunchIntent(ctx, session, activeBaseUrl,
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
    }

    public static void launchFromView(Context ctx, FleetModels.SessionInfo session,
                                      String activeBaseUrl, View anchorView) {
        if (session == null) return;
        NotificationHelper.cancel(ctx, NotificationHelper.sessionNotificationId(session.uniqueKey()));
        FleetClient.disownAllAsync(ctx);
        Intent intent = buildLaunchIntent(ctx, session, activeBaseUrl,
                Intent.FLAG_ACTIVITY_NEW_DOCUMENT | Intent.FLAG_ACTIVITY_NEW_TASK);
        if (anchorView != null && anchorView.getWidth() > 0 && anchorView.getHeight() > 0) {
            try {
                Bundle opts = ActivityOptions.makeClipRevealAnimation(
                        anchorView, 0, 0, anchorView.getWidth(), anchorView.getHeight()).toBundle();
                ctx.startActivity(intent, opts);
                return;
            } catch (Exception ignored) {}
        }
        ctx.startActivity(intent);
    }

    public static void launchSplitAdjacent(Context ctx, FleetModels.SessionInfo session, String activeBaseUrl) {
        if (session == null) return;
        NotificationHelper.cancel(ctx, NotificationHelper.sessionNotificationId(session.uniqueKey()));
        FleetClient.disownAllAsync(ctx);
        Intent intent = buildLaunchIntent(ctx, session, activeBaseUrl,
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
                        | Intent.FLAG_ACTIVITY_NEW_DOCUMENT
                        | Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);
    }

    private static Intent buildLaunchIntent(Context ctx, FleetModels.SessionInfo session,
                                            String activeBaseUrl, int flags) {
        String clean = session.cleanTitle();
        String slug = session.hostSlug(activeBaseUrl);
        String resolved = session.resolvedHostName(activeBaseUrl);

        Intent intent = new Intent(ctx, SessionWindowActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("rex://session/"
                + Uri.encode(session.host) + "/" + Uri.encode(session.id)));
        intent.addFlags(flags);
        intent.putExtra(EXTRA_HOST, session.host);
        intent.putExtra(EXTRA_HOST_ID, session.hostId);
        intent.putExtra(EXTRA_SESSION_ID, session.id);
        intent.putExtra(EXTRA_BLOCK_ID, session.blockId);
        intent.putExtra(EXTRA_TITLE, clean);
        intent.putExtra(EXTRA_HOST_SLUG, slug);
        intent.putExtra(EXTRA_RESOLVED_HOST, resolved);
        intent.putExtra(EXTRA_STATUS, session.status);
        intent.putExtra(EXTRA_BASE_URL, activeBaseUrl != null ? activeBaseUrl : "");
        return intent;
    }

    private final Runnable clearToastRunnable = new Runnable() {
        @Override
        public void run() {
            if (toastView != null) {
                toastView.setVisibility(View.GONE);
            }
        }
    };

    private final Runnable hideCopyPillRunnable = new Runnable() {
        @Override
        public void run() {
            hideCopyPill();
        }
    };

    private final Runnable refreshSmartChipsRunnable = new Runnable() {
        @Override
        public void run() {
            smartChipsPending.set(false);
            if (isFinishing() || isDestroyed()) return;
            refreshSmartChips();
        }
    };

    private final Runnable expireDesktopClipRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            lastSmartChipsSignature = "";
            refreshSmartChips();
        }
    };

    private final Runnable telemetryTickRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (pooledSession != null) {
                syncHeaderFromPool(pooledSession);
            }
            mainHandler.postDelayed(this, TELEMETRY_POLL_MS);
        }
    };

    private final BroadcastReceiver fleetUpdateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (isFinishing() || isDestroyed()) return;
            String action = intent != null ? intent.getAction() : null;
            if (FleetMonitorService.ACTION_CONTINUITY_UPDATED.equals(action)) {
                lastSmartChipsSignature = "";
                scheduleSmartChipsRefresh(60L);
                return;
            }
            refreshFleetOverlays();
        }
    };

    private final SensorEventListener hingeSensorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (event == null || event.values == null || event.values.length == 0) return;
            if (isFinishing() || isDestroyed()) return;
            float angle = event.values[0];
            boolean prev = hingeTabletopEngaged;
            if (!isUnfolded()) {
                hingeTabletopEngaged = false;
            } else if (!hingeTabletopEngaged) {
                if (angle >= HINGE_ENTER_MIN_DEG && angle <= HINGE_ENTER_MAX_DEG) {
                    hingeTabletopEngaged = true;
                }
            } else {
                if (angle < HINGE_EXIT_MIN_DEG || angle > HINGE_EXIT_MAX_DEG) {
                    hingeTabletopEngaged = false;
                }
            }
            if (prev != hingeTabletopEngaged) {
                manualTabletopOverride = false;
                updateTabletopDeckVisibility(true);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    };

    private final RexSessionPool.SessionUiListener poolListener = new RexSessionPool.SessionUiListener() {
        @Override
        public void onStateChanged(final RexSessionPool.PooledSession s) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed() || s != pooledSession) return;
                    syncHeaderFromPool(s);
                }
            });
        }

        @Override
        public void onFrameAvailable(RexSessionPool.PooledSession s) {
            if (s != pooledSession || ghosttyView == null) return;
            ghosttyView.requestRedraw();
            if (focusedPane == 0) {
                scheduleSmartChipsRefresh(SMART_CHIPS_DEBOUNCE_MS);
            }
        }

        @Override
        public void onToast(final String message, final boolean error) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    showBanner(message, error);
                }
            });
        }
    };

    private final RexSessionPool.SessionUiListener secondaryPoolListener = new RexSessionPool.SessionUiListener() {
        @Override
        public void onStateChanged(final RexSessionPool.PooledSession s) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed() || s != secondaryPooledSession) return;
                    syncSecondaryHeaderFromPool(s);
                }
            });
        }

        @Override
        public void onFrameAvailable(RexSessionPool.PooledSession s) {
            if (s != secondaryPooledSession || secondaryGhosttyView == null) return;
            secondaryGhosttyView.requestRedraw();
            if (focusedPane == 1) {
                scheduleSmartChipsRefresh(SMART_CHIPS_DEBOUNCE_MS);
            }
        }

        @Override
        public void onToast(final String message, final boolean error) {
            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (isFinishing() || isDestroyed()) return;
                    showBanner(secondaryTitle + ": " + message, error);
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_session_window);

        bindViews();
        applyFitMinColsPreference();
        styleDynamicIsland(false);
        applyEdgeToEdgeInsets();
        buildKeybar();
        buildTabletopKeycaps();
        wireControls();
        initHingeSensor();
        loadFromIntent(getIntent());
        if (savedInstanceState != null) {
            String savedUri = savedInstanceState.getString("pending_camera_uri");
            if (savedUri != null && !savedUri.isEmpty()) {
                pendingCameraCaptureUri = Uri.parse(savedUri);
            }
            pendingUploadHost = savedInstanceState.getString("pending_upload_host");
            pendingUploadSessionId = savedInstanceState.getString("pending_upload_sid");
            pendingUploadPane = savedInstanceState.getInt("pending_upload_pane", 0);
        }
        updateAdaptiveLayout(getResources().getConfiguration());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingCameraCaptureUri != null) {
            outState.putString("pending_camera_uri", pendingCameraCaptureUri.toString());
        }
        if (pendingUploadHost != null) {
            outState.putString("pending_upload_host", pendingUploadHost);
        }
        if (pendingUploadSessionId != null) {
            outState.putString("pending_upload_sid", pendingUploadSessionId);
        }
        outState.putInt("pending_upload_pane", pendingUploadPane);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        detachPoolSession();
        setIntent(intent);
        hideCopyPill();
        lastExpandedAttentionKey = "";
        lastSmartChipsSignature = "";
        loadFromIntent(intent);
        // Prevent attaching the same session to both panes simultaneously
        if (secondaryActive && currentSessionKey().equals(secondarySessionKey())) {
            closeSecondaryPane(true);
        }
        attachPoolSession();
        refreshFleetOverlays();
        scheduleSmartChipsRefresh(200L);
        pushCurrentSessionPresence();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFitMinColsPreference();
        updateAdaptiveLayout(getResources().getConfiguration());
        attachPoolSession();
        if (isUnfolded()) {
            maybeRestoreSavedSecondaryPane();
            if (secondaryActive && !secondaryAttached) {
                attachSecondaryPoolSession();
            }
        }
        registerHingeSensor();
        registerFleetReceiver();
        refreshFleetOverlays();
        updateTabletopDeckVisibility(false);
        clearSessionNotification(host, sessionId);
        if (secondaryActive) {
            clearSessionNotification(secondaryHost, secondarySessionId);
        }
        scheduleSmartChipsRefresh(250L);
        refreshContinuityStateAsync();
        pushCurrentSessionPresence();
        mainHandler.removeCallbacks(telemetryTickRunnable);
        mainHandler.postDelayed(telemetryTickRunnable, TELEMETRY_POLL_MS);
    }

    @Override
    protected void onPause() {
        super.onPause();
        mainHandler.removeCallbacks(telemetryTickRunnable);
        mainHandler.removeCallbacks(expireDesktopClipRunnable);
        unregisterHingeSensor();
        unregisterFleetReceiver();
        stopInlineVoice(false);
        resetResizeFreezeState();
        detachSecondaryPoolSession();
        detachPoolSession();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!isChangingConfigurations() && !isInMultiWindowMode()) {
            if (pooledSession != null) {
                pooledSession.disownForBackground();
            }
            if (secondaryPooledSession != null) {
                secondaryPooledSession.disownForBackground();
            }
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        smartChipsPending.set(false);
        unregisterHingeSensor();
        unregisterFleetReceiver();
        stopInlineVoice(false);
        if (voiceWaveform != null) {
            voiceWaveform.setActive(false);
        }
        if (speachesClient != null) {
            try {
                speachesClient.cancel();
            } catch (Exception ignored) {}
            speachesClient = null;
        }
        if (speechRecognizer != null) {
            try {
                speechRecognizer.destroy();
            } catch (Exception ignored) {}
            speechRecognizer = null;
        }
        if (isFinishing()) {
            deletePendingCaptureUri(pendingCameraCaptureUri);
            pendingCameraCaptureUri = null;
        }
        resetResizeFreezeState();
        detachSecondaryPoolSession();
        detachPoolSession();
        if (portWebView != null) {
            try {
                portWebView.stopLoading();
                portWebView.destroy();
            } catch (Exception ignored) {}
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateAdaptiveLayout(newConfig);
        updateTabletopDeckVisibility(false);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startInlineVoice();
            } else {
                Haptics.error(this);
                showBanner("Microphone permission denied", true);
            }
        } else if (requestCode == REQ_CAMERA_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                launchCameraCapture();
            } else {
                Haptics.error(this);
                showBanner("Camera permission denied", true);
            }
        } else if (requestCode == REQ_MEDIA_IMAGES_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                sendLatestScreenshotToSession();
            } else {
                Haptics.error(this);
                showBanner("Photo access denied", true);
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            String savedHost = pendingUploadHost;
            String savedSid = pendingUploadSessionId;
            int savedPane = pendingUploadPane;
            pendingUploadHost = null;
            pendingUploadSessionId = null;
            pendingUploadPane = 0;
            if (uri != null) {
                uploadImageUriToSession(uri, false, savedHost, savedSid, savedPane);
            }
        } else if (requestCode == REQ_CAPTURE_PHOTO) {
            Uri captured = pendingCameraCaptureUri;
            String savedHost = pendingUploadHost;
            String savedSid = pendingUploadSessionId;
            int savedPane = pendingUploadPane;
            pendingCameraCaptureUri = null;
            pendingUploadHost = null;
            pendingUploadSessionId = null;
            pendingUploadPane = 0;
            if (resultCode == RESULT_OK && captured != null) {
                uploadImageUriToSession(captured, true, savedHost, savedSid, savedPane);
            } else {
                deletePendingCaptureUri(captured);
            }
        }
    }

    private void bindViews() {
        rootLayout = findViewById(R.id.session_root);
        islandCapsule = findViewById(R.id.session_island_capsule);
        islandPrimaryRow = findViewById(R.id.session_island_primary_row);
        headerTitleGroup = findViewById(R.id.session_header_title_group);
        islandExpandRow = findViewById(R.id.session_island_expand_row);
        statusDot = findViewById(R.id.session_status_dot);
        titleView = findViewById(R.id.session_title);
        subtitleView = findViewById(R.id.session_subtitle);
        toastView = findViewById(R.id.session_toast);

        backBtn = findViewById(R.id.session_btn_back);
        portsBtn = findViewById(R.id.session_btn_ports);
        approveBtn = findViewById(R.id.session_btn_approve);
        beamBtn = findViewById(R.id.session_btn_beam);
        moreBtn = findViewById(R.id.session_btn_more);

        attentionDot = findViewById(R.id.session_attention_dot);
        attentionText = findViewById(R.id.session_attention_text);
        attentionApproveBtn = findViewById(R.id.session_attention_approve);
        attentionJumpBtn = findViewById(R.id.session_attention_jump);

        primaryPaneContainer = findViewById(R.id.session_primary_pane_container);
        ghosttyView = findViewById(R.id.session_ghostty_view);
        splitDivider = findViewById(R.id.session_split_divider);
        splitHandle = findViewById(R.id.session_split_handle);
        secondaryPaneContainer = findViewById(R.id.session_secondary_pane_container);
        secondaryHeader = findViewById(R.id.session_secondary_header);
        secondaryStatusDot = findViewById(R.id.session_secondary_status_dot);
        secondaryTitleView = findViewById(R.id.session_secondary_title);
        secondarySwapBtn = findViewById(R.id.session_secondary_btn_swap);
        secondaryCloseBtn = findViewById(R.id.session_secondary_btn_close);
        secondaryGhosttyView = findViewById(R.id.session_ghostty_secondary);

        smartChipsScroll = findViewById(R.id.session_smart_chips_scroll);
        smartChipsRow = findViewById(R.id.session_smart_chips_row);

        tabletopDeck = findViewById(R.id.session_tabletop_deck);
        tabletopKeysContainer = findViewById(R.id.session_tabletop_keys);
        tabletopTrackpad = findViewById(R.id.session_tabletop_trackpad);

        trackpadOverlay = findViewById(R.id.session_trackpad_overlay);
        trackpadOverlayView = findViewById(R.id.session_trackpad_view);
        trackpadCloseBtn = findViewById(R.id.session_trackpad_close);

        keybarRow = findViewById(R.id.session_keybar_row);
        accessoryBarContainer = findViewById(R.id.session_accessory_bar);
        keybar = findViewById(R.id.session_keybar);
        voiceBtn = findViewById(R.id.session_btn_voice);
        cameraBtn = findViewById(R.id.session_btn_camera);
        keybarLayerBtn = findViewById(R.id.session_btn_keybar_layer);
        voiceBar = findViewById(R.id.session_voice_bar);
        voiceWaveform = findViewById(R.id.session_voice_waveform);
        voiceText = findViewById(R.id.session_voice_text);
        voiceStopBtn = findViewById(R.id.session_voice_stop);

        if (cameraBtn != null) {
            cameraBtn.setImageBitmap(createCameraIconBitmap(OPXY_INK));
        }

        foldRailScroll = findViewById(R.id.session_fold_rail_scroll);
        foldRailDivider = findViewById(R.id.session_fold_rail_divider);
        foldRail = findViewById(R.id.session_fold_rail);

        copyPill = findViewById(R.id.session_copy_pill);
        copyPillText = findViewById(R.id.session_copy_text);

        portDrawerDivider = findViewById(R.id.session_port_drawer_divider);
        portDrawer = findViewById(R.id.session_port_drawer);
        portTitleView = findViewById(R.id.session_port_title);
        portPillsRow = findViewById(R.id.session_port_pills);
        portWebView = findViewById(R.id.session_port_webview);
    }

    private Bitmap createCameraIconBitmap(int color) {
        int size = Math.max(24, dp(20));
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(color);
        stroke.setStrokeWidth(Math.max(2f, size * 0.085f));
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);

        float pad = size * 0.10f;
        float topY = size * 0.28f;
        float botY = size * 0.86f;
        RectF body = new RectF(pad, topY, size - pad, botY);
        c.drawRoundRect(body, size * 0.14f, size * 0.14f, stroke);

        // Top viewfinder hump
        RectF hump = new RectF(size * 0.34f, size * 0.14f, size * 0.66f, topY + size * 0.02f);
        c.drawRoundRect(hump, size * 0.08f, size * 0.08f, stroke);

        // Center lens ring
        float cx = size * 0.50f;
        float cy = (topY + botY) * 0.50f;
        c.drawCircle(cx, cy, size * 0.16f, stroke);
        return bmp;
    }

    private void styleDynamicIsland(boolean expanded) {
        if (rootLayout != null) {
            rootLayout.setBackgroundColor(OPXY_OLED_BLACK);
        }
        if (islandCapsule != null) {
            ViewGroup.LayoutParams lp = islandCapsule.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).setMargins(0, 0, 0, 0);
                islandCapsule.setLayoutParams(lp);
            }
            islandCapsule.setBackgroundColor(OPXY_HEADER_BG);
            islandCapsule.setElevation(0f);
        }
        if (titleView != null) {
            titleView.setTypeface(interMedium());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, imeVisible ? 13.5f : 15f);
            titleView.setTextColor(OPXY_INK);
            titleView.setLetterSpacing(0f);
        }
        if (subtitleView != null) {
            subtitleView.setTypeface(interRegular());
            subtitleView.setFontFeatureSettings("tnum");
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            subtitleView.setTextColor(OPXY_SECONDARY);
            subtitleView.setLetterSpacing(0f);
        }
        if (statusDot != null) {
            GradientDrawable pip = new GradientDrawable();
            pip.setShape(GradientDrawable.OVAL);
            pip.setColor(0xFFFFFFFF);
            statusDot.setBackground(pip);
        }
        if (secondaryStatusDot != null) {
            GradientDrawable pip = new GradientDrawable();
            pip.setShape(GradientDrawable.OVAL);
            pip.setColor(0xFFFFFFFF);
            secondaryStatusDot.setBackground(pip);
        }

        // Clean circular #181818 OP-1 style header action buttons
        styleHeaderCircleButton(backBtn, false, OPXY_OLED_BLACK, OPXY_SECONDARY);
        boolean portOpen = portDrawer != null && portDrawer.getVisibility() == View.VISIBLE;
        styleHeaderCircleButton(portsBtn, portOpen, OPXY_OLED_BLACK, OPXY_INK);
        boolean needsApprove = "blocked".equalsIgnoreCase(status);
        styleHeaderCircleButton(approveBtn, needsApprove, OPXY_OLED_BLACK, OPXY_LIVE_GREEN);
        styleHeaderCircleButton(beamBtn, false, OPXY_OLED_BLACK, OPXY_INK);
        styleHeaderCircleButton(moreBtn, false, OPXY_OLED_BLACK, OPXY_SECONDARY);

        // Attention card (matte #111111 + subtle 3dp left accent)
        if (islandExpandRow != null) {
            boolean isErr = currentAttentionOther != null
                    && "error".equalsIgnoreCase(currentAttentionOther.status);
            islandExpandRow.setBackground(createSignalStripDrawable(isErr ? OPXY_ERROR_RED : OPXY_OCHRE));
            islandExpandRow.setElevation(dp(4));
        }
        if (attentionDot != null) {
            GradientDrawable pip = new GradientDrawable();
            pip.setShape(GradientDrawable.OVAL);
            pip.setColor(0xFFFFFFFF);
            attentionDot.setBackground(pip);
        }
        if (attentionText != null) {
            attentionText.setTypeface(interMedium());
            attentionText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            attentionText.setTextColor(OPXY_INK);
            attentionText.setLetterSpacing(0f);
        }
        if (attentionApproveBtn != null) {
            attentionApproveBtn.setBackground(createKeycapBox(OPXY_KEYCAP_ALT, OPXY_LIVE_GREEN, 8f));
            attentionApproveBtn.setTextColor(OPXY_LIVE_GREEN);
            attentionApproveBtn.setTypeface(interMedium());
            attentionApproveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            attentionApproveBtn.setLetterSpacing(0f);
            attentionApproveBtn.setText("approve");
        }
        if (attentionJumpBtn != null) {
            attentionJumpBtn.setBackground(createKeycapBox(OPXY_VERMILION, OPXY_VERMILION, 8f));
            attentionJumpBtn.setTextColor(OPXY_OLED_BLACK);
            attentionJumpBtn.setTypeface(interMedium());
            attentionJumpBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            attentionJumpBtn.setLetterSpacing(0f);
            attentionJumpBtn.setText("open");
        }

        // Docked smart chips strip (#080808 + 1dp #1E1E1E top hairline)
        if (smartChipsScroll != null) {
            smartChipsScroll.setBackground(createTopHairlineSurface(OPXY_HEADER_BG, OPXY_CHIPS_HAIRLINE));
        }

        // Accessory bar & circular OP-1 voice / camera / layer physical keys
        if (accessoryBarContainer != null) {
            accessoryBarContainer.setBackground(createTopHairlineSurface(OPXY_BAR, OPXY_HAIRLINE));
        }
        if (voiceBtn != null) {
            voiceBtn.setBackground(createCircleButton(OPXY_VERMILION, OPXY_VERMILION));
            voiceBtn.setImageTintList(ColorStateList.valueOf(OPXY_OLED_BLACK));
        }
        if (cameraBtn != null) {
            cameraBtn.setBackground(createCircleButton(OPXY_BUTTON_CIRCLE, OPXY_KEYCAP_RIM));
            cameraBtn.setImageBitmap(createCameraIconBitmap(OPXY_INK));
        }
        styleKeybarLayerButton();
        if (voiceText != null) {
            voiceText.setTypeface(interMedium());
            voiceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            voiceText.setTextColor(OPXY_INK);
            voiceText.setLetterSpacing(0f);
        }
        if (voiceStopBtn != null) {
            voiceStopBtn.setBackground(createKeycapBox(OPXY_ERROR_RED, OPXY_ERROR_RED, 8f));
            voiceStopBtn.setBackgroundTintList(null);
            voiceStopBtn.setTextColor(OPXY_INK);
            voiceStopBtn.setTypeface(interMedium());
            voiceStopBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            voiceStopBtn.setLetterSpacing(0f);
            voiceStopBtn.setText("stop");
        }

        // Fold rail, tabletop deck, split divider, trackpad overlay, port drawer, copy pill
        if (foldRailScroll != null) {
            foldRailScroll.setBackgroundColor(OPXY_HEADER_BG);
        }
        if (foldRailDivider != null) {
            foldRailDivider.setBackgroundColor(OPXY_HAIRLINE);
        }
        if (tabletopDeck != null) {
            tabletopDeck.setBackground(createTopHairlineSurface(OPXY_BAR, OPXY_HAIRLINE));
        }
        if (trackpadOverlay != null) {
            trackpadOverlay.setBackgroundColor(OPXY_OLED_BLACK);
            trackpadOverlay.setElevation(dp(4));
        }
        if (trackpadCloseBtn != null) {
            trackpadCloseBtn.setBackground(createCircleButton(OPXY_BUTTON_CIRCLE, OPXY_KEYCAP_RIM));
            trackpadCloseBtn.setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
        }
        if (splitDivider != null) {
            splitDivider.setBackground(createSplitDividerDrawable());
        }
        if (splitHandle != null) {
            GradientDrawable grip = new GradientDrawable();
            grip.setShape(GradientDrawable.RECTANGLE);
            grip.setCornerRadius(dp(2));
            grip.setColor(OPXY_BORDER_ACTIVE);
            splitHandle.setBackground(grip);
            splitHandle.setBackgroundTintList(null);
        }
        if (secondaryPaneContainer != null) {
            secondaryPaneContainer.setBackgroundColor(OPXY_OLED_BLACK);
        }
        if (secondaryTitleView != null) {
            secondaryTitleView.setTypeface(interMedium());
            secondaryTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            secondaryTitleView.setTextColor(OPXY_INK);
            secondaryTitleView.setLetterSpacing(0f);
        }
        if (secondarySwapBtn != null) {
            secondarySwapBtn.setBackground(createKeycapBox(OPXY_BUTTON_CIRCLE, OPXY_KEYCAP_RIM, 8f));
            secondarySwapBtn.setTextColor(OPXY_INK);
            secondarySwapBtn.setTypeface(interMedium());
        }
        if (secondaryCloseBtn != null) {
            secondaryCloseBtn.setBackground(createCircleButton(OPXY_BUTTON_CIRCLE, OPXY_KEYCAP_RIM));
            secondaryCloseBtn.setImageTintList(ColorStateList.valueOf(OPXY_SECONDARY));
        }
        if (portDrawerDivider != null) {
            portDrawerDivider.setBackgroundColor(OPXY_HAIRLINE);
        }
        if (portDrawer != null) {
            portDrawer.setBackgroundColor(OPXY_OLED_BLACK);
        }
        if (portTitleView != null) {
            portTitleView.setTypeface(interMedium());
            portTitleView.setTextColor(OPXY_INK);
            portTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            portTitleView.setLetterSpacing(0f);
            if (portTitleView.getParent() instanceof View) {
                ((View) portTitleView.getParent()).setBackground(
                        createBottomHairlineSurface(OPXY_BAR, OPXY_HAIRLINE));
            }
        }
        View portPillsScroll = findViewById(R.id.session_port_pills_scroll);
        if (portPillsScroll != null) {
            portPillsScroll.setBackground(createBottomHairlineSurface(OPXY_HEADER_BG, OPXY_HAIRLINE));
        }
        View portExternalBtn = findViewById(R.id.session_port_btn_external);
        if (portExternalBtn instanceof ImageButton) {
            styleHeaderCircleButton((ImageButton) portExternalBtn, false, OPXY_OLED_BLACK, OPXY_INK);
        }
        View portCloseBtn = findViewById(R.id.session_port_btn_close);
        if (portCloseBtn instanceof ImageButton) {
            styleHeaderCircleButton((ImageButton) portCloseBtn, false, OPXY_OLED_BLACK, OPXY_SECONDARY);
        }
        if (copyPill != null) {
            copyPill.setBackground(createKeycapBox(OPXY_KEYCAP_ALT, OPXY_VERMILION, 10f));
            copyPill.setElevation(dp(4));
        }
        if (copyPillText != null) {
            copyPillText.setTypeface(interMedium());
            copyPillText.setTextColor(OPXY_INK);
            copyPillText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            copyPillText.setLetterSpacing(0f);
        }
    }

    private void applyFitMinColsPreference() {
        int fitMinCols = BridgePrefs.getFitMinCols(this);
        if (ghosttyView != null) {
            ghosttyView.setFitMinCols(fitMinCols);
        }
        if (secondaryGhosttyView != null) {
            secondaryGhosttyView.setFitMinCols(fitMinCols);
        }
    }

    private void updateRemoteResizeFreezeState() {
        boolean effectiveFrozen = imeResizeFrozen || splitDragResizeFrozen;
        if (pooledSession != null) {
            pooledSession.setResizeFrozen(effectiveFrozen);
        }
        if (secondaryPooledSession != null) {
            secondaryPooledSession.setResizeFrozen(effectiveFrozen);
        }
    }

    private void setImeResizeFrozen(boolean frozen) {
        if (imeResizeFrozen == frozen) return;
        imeResizeFrozen = frozen;
        if (frozen) {
            updateRemoteResizeFreezeState();
            if (ghosttyView != null) {
                ghosttyView.setDeferReflow(true);
            }
            if (secondaryGhosttyView != null) {
                secondaryGhosttyView.setDeferReflow(true);
            }
        } else {
            // Re-enable local Ghostty reflow first so final post-IME cols x rows
            // lands in the still-frozen coalescer, then unfreeze to flush one atomic RPC.
            if (ghosttyView != null) {
                ghosttyView.setDeferReflow(false);
            }
            if (secondaryGhosttyView != null) {
                secondaryGhosttyView.setDeferReflow(false);
            }
            updateRemoteResizeFreezeState();
        }
    }

    private void setSplitDragResizeFrozen(boolean frozen) {
        if (splitDragResizeFrozen == frozen) return;
        splitDragResizeFrozen = frozen;
        updateRemoteResizeFreezeState();
    }

    private void resetResizeFreezeState() {
        activeImeAnimations.clear();
        imeResizeFrozen = false;
        splitDragResizeFrozen = false;
        if (ghosttyView != null) {
            ghosttyView.setDeferReflow(false);
        }
        if (secondaryGhosttyView != null) {
            secondaryGhosttyView.setDeferReflow(false);
        }
        updateRemoteResizeFreezeState();
    }

    @SuppressWarnings("deprecation")
    private void applyEdgeToEdgeInsets() {
        getWindow().setDecorFitsSystemWindows(false);
        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                int bottomPad = Math.max(bars.bottom, ime.bottom);
                v.setPadding(bars.left, bars.top, bars.right, bottomPad);
                boolean nextImeVisible = ime.bottom > dp(60);
                if (nextImeVisible != imeVisible) {
                    imeVisible = nextImeVisible;
                    updateHeaderDensityForIme(imeVisible);
                }
                return WindowInsets.CONSUMED;
            }
        });
        rootLayout.setWindowInsetsAnimationCallback(
                new WindowInsetsAnimation.Callback(
                        WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                    @Override
                    public void onPrepare(WindowInsetsAnimation animation) {
                        if (animation != null && (animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                            if (activeImeAnimations.isEmpty()) {
                                imePinPrimaryBottom = (ghosttyView != null && !ghosttyView.isScrolledBack());
                                imePinSecondaryBottom = (secondaryGhosttyView != null
                                        && isSecondaryVisible()
                                        && !secondaryGhosttyView.isScrolledBack());
                            }
                            activeImeAnimations.add(animation);
                            setImeResizeFrozen(true);
                        }
                    }

                    @Override
                    public WindowInsetsAnimation.Bounds onStart(
                            WindowInsetsAnimation animation,
                            WindowInsetsAnimation.Bounds bounds) {
                        if (animation != null && (animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                            if (activeImeAnimations.isEmpty()) {
                                imePinPrimaryBottom = (ghosttyView != null && !ghosttyView.isScrolledBack());
                                imePinSecondaryBottom = (secondaryGhosttyView != null
                                        && isSecondaryVisible()
                                        && !secondaryGhosttyView.isScrolledBack());
                            }
                            activeImeAnimations.add(animation);
                            setImeResizeFrozen(true);
                        }
                        return bounds;
                    }

                    @Override
                    public WindowInsets onProgress(
                            WindowInsets insets,
                            List<WindowInsetsAnimation> runningAnimations) {
                        return insets;
                    }

                    @Override
                    public void onEnd(WindowInsetsAnimation animation) {
                        if (animation != null && (animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                            activeImeAnimations.remove(animation);
                            if (activeImeAnimations.isEmpty()) {
                                setImeResizeFrozen(false);
                                if (imePinPrimaryBottom && ghosttyView != null) {
                                    ghosttyView.scrollToBottom();
                                }
                                if (imePinSecondaryBottom && secondaryGhosttyView != null && isSecondaryVisible()) {
                                    secondaryGhosttyView.scrollToBottom();
                                }
                            }
                        }
                    }
                });
        rootLayout.requestApplyInsets();
    }

    private void updateHeaderDensityForIme(boolean imeOpen) {
        if (islandPrimaryRow != null) {
            ViewGroup.LayoutParams lp = islandPrimaryRow.getLayoutParams();
            int targetH = imeOpen ? dp(34) : dp(48);
            if (lp != null && lp.height != targetH) {
                lp.height = targetH;
                islandPrimaryRow.setLayoutParams(lp);
            }
        }
        if (subtitleView != null) {
            subtitleView.setVisibility(imeOpen ? View.GONE : View.VISIBLE);
        }
        if (titleView != null) {
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, imeOpen ? 13.5f : 15f);
        }
        int btnSize = imeOpen ? dp(28) : dp(36);
        int btnPad = imeOpen ? dp(6) : dp(8);
        resizeHeaderCircleButton(backBtn, btnSize, btnPad);
        resizeHeaderCircleButton(portsBtn, btnSize, btnPad);
        resizeHeaderCircleButton(approveBtn, btnSize, btnPad);
        resizeHeaderCircleButton(beamBtn, btnSize, btnPad);
        resizeHeaderCircleButton(moreBtn, btnSize, btnPad);
        updateTitleTextForCurrentDensity();
    }

    private void resizeHeaderCircleButton(ImageButton btn, int sizePx, int padPx) {
        if (btn == null) return;
        ViewGroup.LayoutParams lp = btn.getLayoutParams();
        if (lp != null && (lp.width != sizePx || lp.height != sizePx)) {
            lp.width = sizePx;
            lp.height = sizePx;
            btn.setLayoutParams(lp);
        }
        btn.setPadding(padPx, padPx, padPx, padPx);
    }

    private void updateTitleTextForCurrentDensity() {
        if (titleView == null) return;
        if (imeVisible) {
            titleView.setText(formatCompactTickerTitle(title, hostSlug, resolvedHost, lastModeLabel));
        } else {
            titleView.setText(formatSessionTitle(title));
        }
    }

    private boolean isUnfolded() {
        return getResources().getConfiguration().screenWidthDp >= UNFOLDED_DP_THRESHOLD;
    }

    private boolean isSecondaryVisible() {
        return secondaryAttached
                && secondaryPaneContainer != null
                && secondaryPaneContainer.getVisibility() == View.VISIBLE;
    }

    private void updateAdaptiveLayout(Configuration cfg) {
        int sw = cfg != null ? cfg.screenWidthDp : getResources().getConfiguration().screenWidthDp;
        boolean unfolded = sw >= UNFOLDED_DP_THRESHOLD;

        int railVis = unfolded ? View.VISIBLE : View.GONE;
        foldRailScroll.setVisibility(railVis);
        foldRailDivider.setVisibility(railVis);
        if (unfolded) {
            refreshFoldRail(FleetClient.getCachedSnapshot(this));
            if (secondaryActive && !secondarySessionId.isEmpty() && !secondaryAttached) {
                attachSecondaryPoolSession();
            }
        } else {
            // Folding back to cover screen cleanly detaches & hides secondary pane while preserving state
            if (secondaryAttached || (secondaryPaneContainer != null
                    && secondaryPaneContainer.getVisibility() == View.VISIBLE)) {
                detachSecondaryPoolSession();
                hideSecondaryPaneViews();
                focusedPane = 0;
                updatePaneFocusVisuals();
            }
            if (hingeTabletopEngaged) {
                hingeTabletopEngaged = false;
                updateTabletopDeckVisibility(false);
            }
        }

        // Adapt Port Mesh preview drawer width cleanly between Fold cover and unfolded inner display
        ViewGroup.LayoutParams lp = portDrawer.getLayoutParams();
        if (lp != null) {
            lp.width = unfolded ? dp(360) : dp(Math.max(260, Math.min(320, sw - 56)));
            portDrawer.setLayoutParams(lp);
        }
    }

    private void loadFromIntent(Intent intent) {
        if (intent == null) return;
        host = safeStr(intent.getStringExtra(EXTRA_HOST), "local");
        hostId = safeStr(intent.getStringExtra(EXTRA_HOST_ID), "");
        sessionId = safeStr(intent.getStringExtra(EXTRA_SESSION_ID), "");
        blockId = safeStr(intent.getStringExtra(EXTRA_BLOCK_ID), "");
        title = safeStr(intent.getStringExtra(EXTRA_TITLE), "Rex Session");
        hostSlug = safeStr(intent.getStringExtra(EXTRA_HOST_SLUG), "bd");
        resolvedHost = safeStr(intent.getStringExtra(EXTRA_RESOLVED_HOST), host);
        status = safeStr(intent.getStringExtra(EXTRA_STATUS), "idle");
        activeBaseUrl = safeStr(intent.getStringExtra(EXTRA_BASE_URL), BridgePrefs.getPrimaryUrl(this));

        lastModeLabel = "connecting";
        updateTitleTextForCurrentDensity();
        subtitleView.setText(formatSubtitleLine(hostSlug, resolvedHost, lastModeLabel, 0L, ""));
        applyStatusDot(statusDot, status, false, hostSlug, resolvedHost);
        applyTaskDescription(false);

        clearSessionNotification(host, sessionId);
        int extraNotifId = intent.getIntExtra(OpenPaneActivity.EXTRA_NOTIF_ID, 0);
        if (extraNotifId > 0) {
            NotificationHelper.cancel(this, extraNotifId);
        }
        String extraDecisionId = intent.getStringExtra(ActionReceiver.EXTRA_DECISION_ID);
        if (extraDecisionId != null && !extraDecisionId.isEmpty()) {
            clearKilnNotification(extraDecisionId);
        }
    }

    private void clearSessionNotification(String sessionHost, String sid) {
        if (sessionHost == null || sessionHost.isEmpty() || sid == null || sid.isEmpty()) return;
        NotificationHelper.cancel(this, NotificationHelper.sessionNotificationId(sessionHost + "/" + sid));
    }

    private void clearKilnNotification(String decisionId) {
        if (decisionId == null || decisionId.isEmpty()) return;
        NotificationHelper.cancel(this, NotificationHelper.kilnNotificationId(decisionId));
    }

    private void refreshContinuityStateAsync() {
        if (!continuityFetchInFlight.compareAndSet(false, true)) return;
        final Context appCtx = getApplicationContext();
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                try {
                    final ContinuityClient.ContinuityState state = ContinuityClient.fetchState(appCtx);
                    if (state != null) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                lastSmartChipsSignature = "";
                                refreshSmartChips();
                            }
                        });
                    }
                } finally {
                    continuityFetchInFlight.set(false);
                }
            }
        });
    }

    private String currentSessionKey() {
        return host + "/" + sessionId;
    }

    private String secondarySessionKey() {
        return secondaryHost + "/" + secondarySessionId;
    }

    private GhosttyTerminalView getFocusedGhosttyView() {
        if (focusedPane == 1 && isSecondaryVisible() && secondaryGhosttyView != null) {
            return secondaryGhosttyView;
        }
        return ghosttyView;
    }

    private RexSessionPool.PooledSession getFocusedPooledSession() {
        if (focusedPane == 1 && isSecondaryVisible() && secondaryPooledSession != null) {
            return secondaryPooledSession;
        }
        return pooledSession;
    }

    private String getFocusedHost() {
        return (focusedPane == 1 && isSecondaryVisible() && !secondaryHost.isEmpty())
                ? secondaryHost : host;
    }

    private String getFocusedSessionId() {
        return (focusedPane == 1 && isSecondaryVisible() && !secondarySessionId.isEmpty())
                ? secondarySessionId : sessionId;
    }

    private String getFocusedTitle() {
        return (focusedPane == 1 && isSecondaryVisible() && !secondaryTitle.isEmpty())
                ? secondaryTitle : title;
    }

    private String getFocusedShortHost() {
        if (focusedPane == 1 && isSecondaryVisible() && !secondaryHost.isEmpty()) {
            return formatShortHostName(secondaryResolvedHost, secondaryHostSlug, secondaryHost);
        }
        return formatShortHostName(resolvedHost, hostSlug, host);
    }

    private static String formatShortHostName(String resolved, String slug, String rawHost) {
        String candidate = (resolved != null && !resolved.trim().isEmpty())
                ? resolved.trim()
                : ((rawHost != null && !rawHost.trim().isEmpty()) ? rawHost.trim() : "");
        String s = slug != null ? slug.trim().toLowerCase(Locale.US) : "";
        String lower = candidate.toLowerCase(Locale.US);
        int dot = lower.indexOf('.');
        if (dot > 0) {
            lower = lower.substring(0, dot);
            candidate = candidate.substring(0, dot);
        }
        if ("bd".equals(s) || "workstation".equals(lower) || "desktop".equals(lower) || "local".equals(lower)) {
            return "desktop";
        }
        if ("a3".equals(s) || lower.startsWith("node3")) {
            return "node3";
        }
        if ("a1".equals(s) || lower.startsWith("node1")) {
            return "node1";
        }
        if ("a2".equals(s) || lower.startsWith("node2")) {
            return "node2";
        }
        if ("air".equals(s) || "britton-air".equals(lower)) {
            return "air";
        }
        if ("if".equals(s) || "instantfill-vm".equals(lower)) {
            return "instantfill";
        }
        if (!candidate.isEmpty()) {
            return candidate;
        }
        return !s.isEmpty() ? s : "desktop";
    }

    private void pushCurrentSessionPresence() {
        String focusedSid = getFocusedSessionId();
        if (focusedSid == null || focusedSid.isEmpty()) return;
        String focusedHost = getFocusedHost();
        ContinuityClient.pushPresenceAsync(
                this,
                "session",
                getFocusedTitle(),
                focusedHost,
                null,
                focusedHost,
                focusedSid,
                null);
    }

    private void setFocusedPane(int pane) {
        int next = (pane == 1 && isSecondaryVisible()) ? 1 : 0;
        boolean changed = (next != focusedPane);
        focusedPane = next;
        updatePaneFocusVisuals();
        syncPendingModifiersToFocusedView();
        if (isSecondaryVisible()) {
            GhosttyTerminalView tv = getFocusedGhosttyView();
            if (tv != null) {
                tv.requestFocus();
            }
        }
        if (changed) {
            lastSmartChipsSignature = "";
            scheduleSmartChipsRefresh(80L);
            pushCurrentSessionPresence();
        }
    }

    private void syncPendingModifiersToFocusedView() {
        if (ghosttyView != null) {
            boolean p0 = (focusedPane == 0);
            ghosttyView.setPendingModifiers(p0 && ctrlLatched, p0 && altLatched, p0 && shiftLatched);
        }
        if (secondaryGhosttyView != null) {
            boolean p1 = (focusedPane == 1 && isSecondaryVisible());
            secondaryGhosttyView.setPendingModifiers(p1 && ctrlLatched, p1 && altLatched, p1 && shiftLatched);
        }
    }

    private void updatePaneFocusVisuals() {
        if (primaryPaneContainer == null) return;
        if (!isSecondaryVisible()) {
            primaryPaneContainer.setBackground(null);
            primaryPaneContainer.setPadding(0, 0, 0, 0);
            return;
        }

        int padH = Math.max(1, dp(1));
        int padTopPrimary = (focusedPane == 0) ? Math.max(2, dp(2)) : padH;
        int padTopSecondary = (focusedPane == 1) ? Math.max(2, dp(2)) : padH;

        primaryPaneContainer.setBackground(createPaneFrameDrawable(focusedPane == 0));
        primaryPaneContainer.setPadding(padH, padTopPrimary, padH, padH);

        if (secondaryPaneContainer != null) {
            secondaryPaneContainer.setBackground(createPaneFrameDrawable(focusedPane == 1));
            secondaryPaneContainer.setPadding(padH, padTopSecondary, padH, padH);
        }
        if (secondaryHeader != null) {
            int hdrFill = (focusedPane == 1) ? OPXY_CARD : OPXY_BAR;
            secondaryHeader.setBackground(createBottomHairlineSurface(hdrFill, OPXY_HAIRLINE));
        }
    }

    private Drawable createPaneFrameDrawable(boolean focused) {
        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.RECTANGLE);
        base.setColor(OPXY_OLED_BLACK);
        base.setStroke(Math.max(1, dp(1)), OPXY_HAIRLINE);
        if (!focused) {
            return base;
        }
        GradientDrawable topAccent = new GradientDrawable();
        topAccent.setShape(GradientDrawable.RECTANGLE);
        topAccent.setColor(OPXY_VERMILION);
        topAccent.setSize(-1, Math.max(2, dp(2)));

        LayerDrawable ld = new LayerDrawable(new Drawable[] { base, topAccent });
        ld.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        return ld;
    }

    // -------------------------------------------------------------------------
    // Primary & Secondary Pool Attachment (Strict Detach on Pause/Destroy)
    // -------------------------------------------------------------------------

    private void attachPoolSession() {
        if (sessionId.isEmpty()) return;
        RexSessionPool pool = RexSessionPool.getInstance(this);
        pooledSession = pool.getOrCreate(
                host, hostId, sessionId, blockId, title,
                hostSlug, resolvedHost, status, activeBaseUrl);

        long handle = pooledSession.getNativeHandle();
        if (handle != 0L) {
            ghosttyView.attachNativeHandle(handle);
        } else {
            subtitleView.setText(resolvedHost + " · libghostty unavailable");
        }

        pooledSession.attachUi(
                poolListener,
                ghosttyView.getGridCols(),
                ghosttyView.getGridRows(),
                ghosttyView.getCellWidthPx(),
                ghosttyView.getCellHeightPx());
        syncHeaderFromPool(pooledSession);
        syncPendingModifiersToFocusedView();
    }

    private void detachPoolSession() {
        RexSessionPool.PooledSession s = pooledSession;
        if (s != null) {
            s.detachUi(poolListener);
        }
        if (ghosttyView != null) {
            ghosttyView.detachNativeHandle();
        }
    }

    private void openSecondarySession(FleetModels.SessionInfo s, String baseUrl) {
        if (s == null) return;
        String key = s.uniqueKey();
        if (currentSessionKey().equals(key)) {
            showBanner("Already open in primary pane", false);
            return;
        }
        if (secondaryActive && key.equals(secondarySessionKey()) && isSecondaryVisible()) {
            setFocusedPane(1);
            showBanner("Focused " + s.cleanTitle(), false);
            return;
        }

        detachSecondaryPoolSession();
        secondaryHost = safeStr(s.host, "local");
        secondaryHostId = safeStr(s.hostId, "");
        secondarySessionId = safeStr(s.id, "");
        secondaryBlockId = safeStr(s.blockId, "");
        secondaryTitle = safeStr(s.cleanTitle(), "Secondary");
        secondaryHostSlug = safeStr(s.hostSlug(baseUrl), "bd");
        secondaryResolvedHost = safeStr(s.resolvedHostName(baseUrl), secondaryHost);
        secondaryStatus = safeStr(s.status, "idle");
        secondaryActiveBaseUrl = safeStr(baseUrl, activeBaseUrl);
        secondaryActive = true;
        clearSessionNotification(secondaryHost, secondarySessionId);

        BridgePrefs.setSplitSecondarySessionKey(this, key);

        if (isUnfolded()) {
            attachSecondaryPoolSession();
            setFocusedPane(1);
            showBanner("Side-by-side: " + secondaryTitle, false);
            refreshFoldRail(FleetClient.getCachedSnapshot(this));
        } else {
            showBanner("Unfold Fold to view " + secondaryTitle + " side-by-side", false);
        }
    }

    private void maybeRestoreSavedSecondaryPane() {
        if (attemptedSavedSecondaryRestore || secondaryActive || !isUnfolded()) return;
        attemptedSavedSecondaryRestore = true;
        String savedKey = BridgePrefs.getSplitSecondarySessionKey(this);
        if (savedKey == null || savedKey.trim().isEmpty()) return;
        if (savedKey.equals(currentSessionKey())) return;

        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.sessions.isEmpty()) return;
        String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : activeBaseUrl;
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (savedKey.equals(s.uniqueKey())) {
                secondaryHost = safeStr(s.host, "local");
                secondaryHostId = safeStr(s.hostId, "");
                secondarySessionId = safeStr(s.id, "");
                secondaryBlockId = safeStr(s.blockId, "");
                secondaryTitle = safeStr(s.cleanTitle(), "Secondary");
                secondaryHostSlug = safeStr(s.hostSlug(baseUrl), "bd");
                secondaryResolvedHost = safeStr(s.resolvedHostName(baseUrl), secondaryHost);
                secondaryStatus = safeStr(s.status, "idle");
                secondaryActiveBaseUrl = safeStr(baseUrl, activeBaseUrl);
                secondaryActive = true;
                attachSecondaryPoolSession();
                refreshFoldRail(snap);
                break;
            }
        }
    }

    private void attachSecondaryPoolSession() {
        if (secondaryAttached || !secondaryActive || secondarySessionId.isEmpty() || !isUnfolded()) return;
        if (secondaryGhosttyView == null || secondaryPaneContainer == null) return;

        showSecondaryPaneViews();
        RexSessionPool pool = RexSessionPool.getInstance(this);
        secondaryPooledSession = pool.getOrCreate(
                secondaryHost, secondaryHostId, secondarySessionId, secondaryBlockId,
                secondaryTitle, secondaryHostSlug, secondaryResolvedHost,
                secondaryStatus, secondaryActiveBaseUrl);

        long handle = secondaryPooledSession.getNativeHandle();
        if (handle != 0L) {
            secondaryGhosttyView.attachNativeHandle(handle);
        }
        secondaryPooledSession.attachUi(
                secondaryPoolListener,
                secondaryGhosttyView.getGridCols(),
                secondaryGhosttyView.getGridRows(),
                secondaryGhosttyView.getCellWidthPx(),
                secondaryGhosttyView.getCellHeightPx());
        secondaryAttached = true;
        syncSecondaryHeaderFromPool(secondaryPooledSession);
        updatePaneFocusVisuals();
        syncPendingModifiersToFocusedView();
    }

    private void detachSecondaryPoolSession() {
        RexSessionPool.PooledSession s = secondaryPooledSession;
        if (s != null) {
            s.detachUi(secondaryPoolListener);
        }
        if (secondaryGhosttyView != null) {
            secondaryGhosttyView.detachNativeHandle();
        }
        secondaryAttached = false;
    }

    private void showSecondaryPaneViews() {
        if (splitDivider != null) {
            splitDivider.setVisibility(View.VISIBLE);
        }
        if (secondaryPaneContainer != null) {
            secondaryPaneContainer.setVisibility(View.VISIBLE);
        }
        applySplitWeights();
    }

    private void hideSecondaryPaneViews() {
        if (splitDivider != null) {
            splitDivider.setVisibility(View.GONE);
        }
        if (secondaryPaneContainer != null) {
            secondaryPaneContainer.setVisibility(View.GONE);
        }
        if (primaryPaneContainer != null) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) primaryPaneContainer.getLayoutParams();
            if (lp != null) {
                lp.weight = 1.0f;
                primaryPaneContainer.setLayoutParams(lp);
            }
        }
    }

    private void applySplitWeights() {
        if (primaryPaneContainer == null || secondaryPaneContainer == null) return;
        float wPrimary = Math.max(SPLIT_MIN_WEIGHT, Math.min(SPLIT_MAX_WEIGHT, splitPrimaryWeight));
        float wSecondary = 1.0f - wPrimary;
        LinearLayout.LayoutParams lp1 = (LinearLayout.LayoutParams) primaryPaneContainer.getLayoutParams();
        LinearLayout.LayoutParams lp2 = (LinearLayout.LayoutParams) secondaryPaneContainer.getLayoutParams();
        if (lp1 != null && lp2 != null) {
            lp1.weight = wPrimary;
            lp2.weight = wSecondary;
            primaryPaneContainer.setLayoutParams(lp1);
            secondaryPaneContainer.setLayoutParams(lp2);
        }
    }

    private void closeSecondaryPane(boolean clearPref) {
        detachSecondaryPoolSession();
        secondaryPooledSession = null;
        secondaryActive = false;
        secondarySessionId = "";
        hideSecondaryPaneViews();
        focusedPane = 0;
        if (clearPref) {
            BridgePrefs.setSplitSecondarySessionKey(this, "");
        }
        updatePaneFocusVisuals();
        syncPendingModifiersToFocusedView();
        refreshFoldRail(FleetClient.getCachedSnapshot(this));
        lastSmartChipsSignature = "";
        scheduleSmartChipsRefresh(120L);
        pushCurrentSessionPresence();
    }

    private void swapPanes() {
        if (!isSecondaryVisible() || secondarySessionId.isEmpty()) return;
        Haptics.click(this);

        detachPoolSession();
        detachSecondaryPoolSession();

        String tHost = host; host = secondaryHost; secondaryHost = tHost;
        String tHostId = hostId; hostId = secondaryHostId; secondaryHostId = tHostId;
        String tSessionId = sessionId; sessionId = secondarySessionId; secondarySessionId = tSessionId;
        String tBlockId = blockId; blockId = secondaryBlockId; secondaryBlockId = tBlockId;
        String tTitle = title; title = secondaryTitle; secondaryTitle = tTitle;
        String tSlug = hostSlug; hostSlug = secondaryHostSlug; secondaryHostSlug = tSlug;
        String tResolved = resolvedHost; resolvedHost = secondaryResolvedHost; secondaryResolvedHost = tResolved;
        String tStatus = status; status = secondaryStatus; secondaryStatus = tStatus;
        String tBase = activeBaseUrl; activeBaseUrl = secondaryActiveBaseUrl; secondaryActiveBaseUrl = tBase;

        updateTitleTextForCurrentDensity();
        BridgePrefs.setSplitSecondarySessionKey(this, secondarySessionKey());

        attachPoolSession();
        attachSecondaryPoolSession();
        focusedPane = (focusedPane == 0 ? 1 : 0);
        updatePaneFocusVisuals();
        syncPendingModifiersToFocusedView();
        refreshFoldRail(FleetClient.getCachedSnapshot(this));
        pushCurrentSessionPresence();
        showBanner("Swapped panes ⇄", false);
    }

    private void syncHeaderFromPool(RexSessionPool.PooledSession s) {
        if (s == null) return;
        if (s.blockId != null && !s.blockId.isEmpty()) {
            blockId = s.blockId;
        }
        if (s.title != null && !s.title.isEmpty()) {
            title = s.title;
        }
        if (s.status != null && !s.status.isEmpty()) {
            status = s.status;
        }

        String pwd = s.pwd != null ? s.pwd.trim() : "";
        String modeLabel;
        if (s.liveDirect) {
            modeLabel = "working".equalsIgnoreCase(status) ? "active" : "live";
        } else if (s.connecting) {
            modeLabel = "connecting";
        } else if (s.fallbackPeek) {
            modeLabel = "peek";
        } else {
            modeLabel = "idle";
        }
        lastModeLabel = modeLabel;
        updateTitleTextForCurrentDensity();

        long rttMs = s.getLastRttMs();
        String shortPwd = !pwd.isEmpty() ? pwd.replace("/home/user", "~") : "";
        subtitleView.setText(formatSubtitleLine(hostSlug, resolvedHost, modeLabel, rttMs, shortPwd));

        applyStatusDot(statusDot, status, s.liveDirect, hostSlug, resolvedHost);
        boolean needsApprove = "blocked".equalsIgnoreCase(status);
        styleHeaderCircleButton(approveBtn, needsApprove, OPXY_OLED_BLACK, OPXY_LIVE_GREEN);
        applyTaskDescription(s.liveDirect);
    }

    private void syncSecondaryHeaderFromPool(RexSessionPool.PooledSession s) {
        if (s == null || secondaryTitleView == null) return;
        if (s.blockId != null && !s.blockId.isEmpty()) {
            secondaryBlockId = s.blockId;
        }
        if (s.title != null && !s.title.isEmpty()) {
            secondaryTitle = s.title;
        }
        if (s.status != null && !s.status.isEmpty()) {
            secondaryStatus = s.status;
        }
        secondaryTitleView.setText(
                formatSecondaryTitleSpan(secondaryTitle, secondaryHostSlug));
        applyStatusDot(secondaryStatusDot, secondaryStatus, s.liveDirect,
                secondaryHostSlug, secondaryResolvedHost);
    }

    @SuppressWarnings("deprecation")
    private void applyTaskDescription(boolean warmLive) {
        String descKey = title + "|" + hostSlug + "|" + status + "|" + warmLive;
        if (descKey.equals(lastTaskDescKey)) return;
        lastTaskDescKey = descKey;
        try {
            Bitmap icon = SessionIconFactory.createIcon(this, title, hostSlug, status, warmLive);
            ActivityManager.TaskDescription td = new ActivityManager.TaskDescription(title, icon, OPXY_OLED_BLACK);
            setTaskDescription(td);
        } catch (Exception ignored) {}
    }

    private void applyStatusDot(View dotView, String st, boolean liveStream,
                                String slug, String hostName) {
        if (dotView == null) return;
        int col;
        boolean pulse = false;
        String lower = st == null ? "" : st.toLowerCase(Locale.US);
        if ("blocked".equals(lower)) {
            col = OPXY_OCHRE;
            pulse = true;
        } else if ("error".equals(lower)) {
            col = OPXY_ERROR_RED;
        } else if (liveStream) {
            col = OPXY_LIVE_GREEN;
            pulse = "working".equals(lower);
        } else if ("working".equals(lower)) {
            col = OPXY_VERMILION;
            pulse = true;
        } else {
            col = OPXY_MUTED;
        }

        dotView.setBackgroundTintList(ColorStateList.valueOf(col));
        dotView.clearAnimation();
        if (pulse) {
            AlphaAnimation a = new AlphaAnimation(1.0f, 0.35f);
            a.setDuration(1100L);
            a.setRepeatMode(Animation.REVERSE);
            a.setRepeatCount(Animation.INFINITE);
            dotView.startAnimation(a);
        }
    }

    // -------------------------------------------------------------------------
    // Focused Input Routing + Mosh-Style Predictive Local Echo
    // -------------------------------------------------------------------------

    private void sendFocusedInput(String utf8Data) {
        sendToPane(focusedPane, utf8Data);
    }

    private void sendToPane(int pane, String utf8Data) {
        if (utf8Data == null || utf8Data.isEmpty()) return;
        boolean targetSecondary = (pane == 1 && isSecondaryVisible());
        RexSessionPool.PooledSession s = targetSecondary ? secondaryPooledSession : pooledSession;
        GhosttyTerminalView tv = targetSecondary ? secondaryGhosttyView : ghosttyView;

        if (s != null) {
            if (tv != null) {
                long rtt = s.getLastRttMs();
                if (rtt > PREDICTIVE_ECHO_RTT_THRESHOLD_MS && isPrintablePredictiveText(utf8Data)) {
                    tv.recordPredictiveInput(utf8Data, rtt);
                } else if (shouldClearPredictiveEcho(utf8Data)) {
                    tv.clearPredictiveEcho();
                }
            }
            s.sendInput(utf8Data);
            return;
        }

        final String targetHost = targetSecondary ? secondaryHost : host;
        final String targetSid = targetSecondary ? secondarySessionId : sessionId;
        final String payload = utf8Data;
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                FleetClient.sendRawKeys(SessionWindowActivity.this, targetHost, targetSid, payload);
            }
        });
    }

    private static boolean isPrintablePredictiveText(String text) {
        if (text == null || text.isEmpty() || text.length() > 64) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c > 0x7E) return false;
        }
        return true;
    }

    private static boolean shouldClearPredictiveEcho(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r' || c == '\n' || c == '\u001b' || c == '\u007f' || c == '\b' || c == '\u0003') {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Hinge-Aware Tabletop "Pocket Laptop" Mode & Cockpit Deck
    // -------------------------------------------------------------------------

    private void initHingeSensor() {
        try {
            sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager != null && Build.VERSION.SDK_INT >= 30) {
                hingeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE);
            }
        } catch (Exception ignored) {
            hingeSensor = null;
        }
    }

    private void registerHingeSensor() {
        if (sensorManager == null || hingeSensor == null || hingeListenerRegistered) return;
        try {
            hingeListenerRegistered = sensorManager.registerListener(
                    hingeSensorListener, hingeSensor, SensorManager.SENSOR_DELAY_UI);
        } catch (Exception ignored) {
            hingeListenerRegistered = false;
        }
    }

    private void unregisterHingeSensor() {
        if (sensorManager == null || !hingeListenerRegistered) return;
        try {
            sensorManager.unregisterListener(hingeSensorListener);
        } catch (Exception ignored) {}
        hingeListenerRegistered = false;
    }

    private boolean isTabletopDeckEffective() {
        if (manualTabletopOverride) {
            return manualTabletopActive;
        }
        return isUnfolded() && hingeTabletopEngaged;
    }

    private void toggleManualTabletopDeck() {
        boolean next = !isTabletopDeckEffective();
        manualTabletopOverride = true;
        manualTabletopActive = next;
        updateTabletopDeckVisibility(true);
        showBanner(next ? "Tabletop Pocket Laptop: On" : "Tabletop Pocket Laptop: Off", false);
    }

    private void updateTabletopDeckVisibility(boolean animate) {
        if (tabletopDeck == null) return;
        boolean show = isTabletopDeckEffective();
        boolean currentlyVisible = tabletopDeck.getVisibility() == View.VISIBLE;
        if (show == currentlyVisible) return;

        if (show) {
            hideTrackpadOverlay();
            tabletopDeck.setVisibility(View.VISIBLE);
            if (animate) {
                Haptics.tick(this);
                tabletopDeck.setTranslationY(dp(24));
                tabletopDeck.setAlpha(0f);
                tabletopDeck.animate().alpha(1f).setDuration(180L).start();
                SpringAnimator.animateTranslationY(tabletopDeck, 0f, 0f, 380f, 0.76f, null);
            } else {
                tabletopDeck.setTranslationY(0f);
                tabletopDeck.setAlpha(1f);
            }
        } else {
            tabletopDeck.setVisibility(View.GONE);
            tabletopDeck.setTranslationY(0f);
            tabletopDeck.setAlpha(1f);
        }
    }

    private void buildTabletopKeycaps() {
        if (tabletopKeysContainer == null) return;
        tabletopKeysContainer.removeAllViews();

        // 3x4 OP-XY matte black tactile keycap matrix
        LinearLayout row1 = createTabletopKeyRow(dp(6));
        row1.addView(createTabletopKeycap("esc", "\u001b", OPXY_SECONDARY, OPXY_KEYCAP, OPXY_KEYCAP_RIM, -1, false));
        row1.addView(createTabletopKeycap("tab", "\t", OPXY_SECONDARY, OPXY_KEYCAP, OPXY_KEYCAP_RIM, -1, false));
        tabletopCtrlBtn = createTabletopKeycap("ctrl", "MOD_CTRL", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM, 0, false);
        row1.addView(tabletopCtrlBtn);
        tabletopAltBtn = createTabletopKeycap("alt", "MOD_ALT", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM, 1, true);
        row1.addView(tabletopAltBtn);
        tabletopKeysContainer.addView(row1);

        LinearLayout row2 = createTabletopKeyRow(dp(6));
        row2.addView(createTabletopKeycap("↑", "\u001b[A", OPXY_INK, OPXY_RAISED_KEY, OPXY_KEYCAP_RIM, -1, false));
        row2.addView(createTabletopKeycap("↓", "\u001b[B", OPXY_INK, OPXY_RAISED_KEY, OPXY_KEYCAP_RIM, -1, false));
        row2.addView(createTabletopKeycap("←", "\u001b[D", OPXY_INK, OPXY_RAISED_KEY, OPXY_KEYCAP_RIM, -1, false));
        row2.addView(createTabletopKeycap("→", "\u001b[C", OPXY_INK, OPXY_RAISED_KEY, OPXY_KEYCAP_RIM, -1, true));
        tabletopKeysContainer.addView(row2);

        LinearLayout row3 = createTabletopKeyRow(0);
        row3.addView(createTabletopKeycap("^c", "\u0003", OPXY_ERROR_RED, OPXY_KEYCAP, OPXY_KEYCAP_RIM, -1, false));
        row3.addView(createTabletopKeycap("return", "\r", OPXY_INK, OPXY_RAISED_KEY, OPXY_BORDER_ACTIVE, -1, false));
        row3.addView(createTabletopKeycap("yes", "y\r", OPXY_LIVE_GREEN, OPXY_KEYCAP, OPXY_KEYCAP_RIM, -1, false));
        row3.addView(createTabletopKeycap("voice", "VOICE", OPXY_OLED_BLACK, OPXY_VERMILION, OPXY_VERMILION, -1, true));
        tabletopKeysContainer.addView(row3);

        syncModifierVisuals();
    }

    private LinearLayout createTabletopKeyRow(int bottomMarginPx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.bottomMargin = bottomMarginPx;
        row.setLayoutParams(lp);
        return row;
    }

    private TextView createTabletopKeycap(final String label, final String action,
                                          int textColor, int fillColor, int strokeColor,
                                          final int modIndex, boolean lastInRow) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(interMedium());
        btn.setLetterSpacing(0f);
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(1);
        btn.setBackground(createKeycapBox(fillColor, strokeColor, 8f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!lastInRow) {
            lp.setMarginEnd(dp(6));
        }
        btn.setLayoutParams(lp);

        SpringAnimator.attachPressSpring(btn, 0.94f);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (modIndex == 0 || modIndex == 1) {
                    Haptics.tick(SessionWindowActivity.this);
                    if (modIndex == 0) ctrlLatched = !ctrlLatched;
                    else altLatched = !altLatched;
                    syncModifierVisuals();
                    syncPendingModifiersToFocusedView();
                    return;
                }
                if ("VOICE".equals(action)) {
                    Haptics.click(SessionWindowActivity.this);
                    if (voiceListening || (usingSpeachesVoice && speachesClient != null && speachesClient.isRecording())) {
                        stopInlineVoice(true);
                    } else {
                        startInlineVoice();
                    }
                    return;
                }
                dispatchKeySequence(action);
            }
        });
        return btn;
    }

    // -------------------------------------------------------------------------
    // Floating Contextual Semantic Smart Chips (650ms Debounced)
    // -------------------------------------------------------------------------

    private void scheduleSmartChipsRefresh(long delayMs) {
        if (smartChipsScroll == null) return;
        if (smartChipsPending.compareAndSet(false, true)) {
            mainHandler.postDelayed(refreshSmartChipsRunnable, delayMs);
        }
    }

    private void refreshSmartChips() {
        if (smartChipsScroll == null || smartChipsRow == null) return;
        final GhosttyTerminalView activeView = getFocusedGhosttyView();
        if (activeView == null || !activeView.isNativeReady()) {
            smartChipsScroll.setVisibility(View.GONE);
            lastSmartChipsSignature = "";
            return;
        }

        final GhosttyTerminalView.ViewportContext ctx;
        try {
            ctx = activeView.extractViewportContext();
        } catch (Throwable t) {
            smartChipsScroll.setVisibility(View.GONE);
            return;
        }
        if (ctx == null) {
            smartChipsScroll.setVisibility(View.GONE);
            lastSmartChipsSignature = "";
            return;
        }

        final String errLine = ctx.lastErrorLine != null ? ctx.lastErrorLine.trim() : "";
        final Integer primaryPort = (ctx.localhostPorts != null && !ctx.localhostPorts.isEmpty())
                ? ctx.localhostPorts.get(0) : null;
        final String primaryUrl = (ctx.urls != null && !ctx.urls.isEmpty())
                ? ctx.urls.get(0) : "";
        final String primaryUuid = (ctx.uuids != null && !ctx.uuids.isEmpty())
                ? ctx.uuids.get(0) : "";
        final String primaryPath = (ctx.paths != null && !ctx.paths.isEmpty())
                ? ctx.paths.get(0) : "";

        boolean hasContextualSignal = ctx.hasApprovalPrompt
                || primaryPort != null
                || !primaryUuid.isEmpty()
                || !primaryPath.isEmpty()
                || !errLine.isEmpty()
                || !primaryUrl.isEmpty()
                || ctx.hasDiff;

        RexSessionPool.PooledSession activeSession = getFocusedPooledSession();
        boolean hasLiveTerminal = activeSession != null && activeSession.liveDirect;

        final ContinuityClient.ClipboardEntry desktopClip = findFreshDesktopClipboardEntry();
        final String desktopClipKey = desktopClip != null ? clipboardEntryKey(desktopClip) : "";

        if (!hasContextualSignal && !hasLiveTerminal && desktopClip == null) {
            smartChipsScroll.setVisibility(View.GONE);
            lastSmartChipsSignature = "";
            return;
        }

        String sig = focusedPane + "|" + ctx.hasApprovalPrompt + "|" + primaryPort
                + "|" + primaryUuid + "|" + primaryPath
                + "|" + errLine.hashCode() + "|" + primaryUrl + "|" + ctx.hasDiff + "|" + hasLiveTerminal
                + "|" + desktopClipKey;
        if (sig.equals(lastSmartChipsSignature)) {
            return;
        }
        lastSmartChipsSignature = sig;

        smartChipsRow.removeAllViews();

        if (desktopClip != null) {
            final String clipText = desktopClip.text;
            final String clipKey = desktopClipKey;
            final String clipSnippet = formatDesktopClipSnippet(desktopClip.preview, clipText);
            final String clipSource = formatShortHostName(desktopClip.source, "", desktopClip.source);
            TextView pasteChip = addSmartChip("paste ·", clipSnippet, OPXY_VERMILION, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    pasteTextToActivePty(clipText);
                    consumedClipboardIds.add(clipKey);
                    mainHandler.removeCallbacks(expireDesktopClipRunnable);
                    lastSmartChipsSignature = "";
                    refreshSmartChips();
                    showBanner("Pasted from " + clipSource, false);
                }
            });
            pasteChip.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Haptics.tick(SessionWindowActivity.this);
                    consumedClipboardIds.add(clipKey);
                    mainHandler.removeCallbacks(expireDesktopClipRunnable);
                    lastSmartChipsSignature = "";
                    refreshSmartChips();
                    return true;
                }
            });
        }

        if (ctx.hasApprovalPrompt) {
            addSmartChip("approve", "", OPXY_LIVE_GREEN, new Runnable() {
                @Override
                public void run() {
                    Haptics.approve(SessionWindowActivity.this);
                    clearSessionNotification(getFocusedHost(), getFocusedSessionId());
                    activeView.scrollToBottom();
                    sendFocusedInput("y\r");
                    showBanner("Approved ✓", false);
                }
            });
        }

        if (primaryPort != null && primaryPort > 0) {
            final int port = primaryPort;
            addSmartChip("port", ":" + port, OPXY_LIVE_GREEN, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    openPortInDrawerByNumber(port);
                }
            });
        }

        if (!primaryUuid.isEmpty()) {
            String shortUuid = primaryUuid.length() > 8 ? primaryUuid.substring(0, 8) : primaryUuid;
            addSmartChip("uuid", shortUuid, OPXY_STEEL_BLUE, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rex-uuid", primaryUuid));
                    }
                    showBanner("Copied UUID " + shortUuid, false);
                }
            });
        }

        if (!primaryPath.isEmpty()) {
            String shortPath = abbreviatePathTag(primaryPath);
            addSmartChip("path", shortPath, OPXY_OCHRE, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rex-path", primaryPath));
                    }
                    showBanner("Copied " + shortPath, false);
                }
            });
        }

        if (!errLine.isEmpty()) {
            addSmartChip("error", "copy", OPXY_ERROR_RED, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rex-error", errLine));
                    }
                    showBanner("Copied error line", false);
                }
            });
        }

        if (!primaryUrl.isEmpty()) {
            addSmartChip("link", "open", OPXY_VERMILION, new Runnable() {
                @Override
                public void run() {
                    handleTappedUrl(primaryUrl);
                }
            });
        }

        // Prompt block navigation chips
        addSmartChip("prev", "↑", OPXY_SECONDARY, new Runnable() {
            @Override
            public void run() {
                if (!activeView.jumpPromptBlock(true)) {
                    Haptics.tick(SessionWindowActivity.this);
                    showBanner("Top prompt reached", false);
                }
            }
        });
        addSmartChip("next", "↓", OPXY_SECONDARY, new Runnable() {
            @Override
            public void run() {
                if (!activeView.jumpPromptBlock(false)) {
                    Haptics.tick(SessionWindowActivity.this);
                    activeView.scrollToBottom();
                }
            }
        });

        boolean show = smartChipsRow.getChildCount() > 0;
        if (show && smartChipsScroll.getVisibility() != View.VISIBLE) {
            smartChipsScroll.setVisibility(View.VISIBLE);
            smartChipsScroll.setAlpha(0f);
            smartChipsScroll.animate().alpha(1f).setDuration(150L).start();
        } else if (!show) {
            smartChipsScroll.setVisibility(View.GONE);
        }
    }

    private TextView addSmartChip(String uppercasePrefix, String valueText, int prefixColor, final Runnable onTap) {
        TextView chip = GhosttyTerminalView.createSmartChipTag(this, uppercasePrefix, valueText, prefixColor);
        SpringAnimator.attachPressSpring(chip, 0.94f);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onTap != null) onTap.run();
            }
        });
        smartChipsRow.addView(chip);
        return chip;
    }

    private ContinuityClient.ClipboardEntry findFreshDesktopClipboardEntry() {
        mainHandler.removeCallbacks(expireDesktopClipRunnable);
        ContinuityClient.ContinuityState state = ContinuityClient.getCachedState();
        if (state == null || state.clipboardHistory == null || state.clipboardHistory.isEmpty()) {
            return null;
        }
        ContinuityClient.ClipboardEntry newest = null;
        for (ContinuityClient.ClipboardEntry entry : state.clipboardHistory) {
            if (entry == null || entry.text == null || entry.text.trim().isEmpty()) continue;
            if (ContinuityClient.isLocalPhoneTarget(entry.source)) continue;
            if (newest == null || entry.tsMs > newest.tsMs) {
                newest = entry;
            }
        }
        if (newest == null || newest.tsMs <= 0L) {
            return null;
        }
        long ageMs = System.currentTimeMillis() - newest.tsMs;
        if (ageMs < -5_000L || ageMs > DESKTOP_CLIPBOARD_TTL_MS) {
            return null;
        }
        String key = clipboardEntryKey(newest);
        if (consumedClipboardIds.contains(key)) {
            return null;
        }
        long remainingMs = Math.max(250L, DESKTOP_CLIPBOARD_TTL_MS - Math.max(0L, ageMs) + 250L);
        mainHandler.postDelayed(expireDesktopClipRunnable, remainingMs);
        return newest;
    }

    private static String clipboardEntryKey(ContinuityClient.ClipboardEntry entry) {
        if (entry == null) return "";
        if (entry.id != null && !entry.id.isEmpty()) {
            return entry.id;
        }
        return entry.source + "|" + entry.tsMs + "|" + entry.text.hashCode();
    }

    private static String formatDesktopClipSnippet(String preview, String rawText) {
        String base = (preview != null && !preview.trim().isEmpty()) ? preview : rawText;
        if (base == null) return "";
        String single = base.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ')
                .replaceAll("\\s+", " ").trim();
        if (single.length() <= DESKTOP_CLIPBOARD_SNIPPET_MAX) {
            return single;
        }
        return single.substring(0, DESKTOP_CLIPBOARD_SNIPPET_MAX - 1) + "…";
    }

    private static String abbreviatePathTag(String path) {
        if (path == null || path.isEmpty()) return "";
        int slash = path.lastIndexOf('/');
        String tail = (slash >= 0 && slash + 1 < path.length()) ? path.substring(slash + 1) : path;
        if (tail.length() > 20) {
            return tail.substring(0, 19) + "…";
        }
        return tail;
    }

    private void openPortInDrawerByNumber(int port) {
        String localUrl = "http://localhost:" + port;
        String mapped = resolveLocalhostViaPortMesh(localUrl);
        if (mapped != null && !mapped.isEmpty()) {
            openPortDrawer(mapped, ":" + port);
            return;
        }
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap != null) {
            for (FleetModels.PortEntry p : snap.ports) {
                if (p.port == port) {
                    String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
                    if (url != null && !url.isEmpty()) {
                        String label = ":" + p.port + (p.process.isEmpty() ? "" : " · " + p.process);
                        openPortDrawer(url, label);
                        return;
                    }
                }
            }
        }
        openPortDrawer(localUrl, ":" + port);
    }

    // -------------------------------------------------------------------------
    // 3-Layer OP-XY Non-Clipped Key Rail, Sticky Modifiers & Virtual Trackpad
    // -------------------------------------------------------------------------

    private void styleKeybarLayerButton() {
        if (keybarLayerBtn == null) return;
        boolean accentLayer = keybarLayer >= 2;
        keybarLayerBtn.setText(String.valueOf(keybarLayer));
        keybarLayerBtn.setTypeface(interSemiBold());
        keybarLayerBtn.setFontFeatureSettings("tnum");
        keybarLayerBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        keybarLayerBtn.setBackground(createCircleButton(
                accentLayer ? OPXY_VERMILION : OPXY_BUTTON_CIRCLE,
                accentLayer ? OPXY_VERMILION : OPXY_KEYCAP_RIM));
        keybarLayerBtn.setTextColor(accentLayer ? OPXY_OLED_BLACK : OPXY_INK);
    }

    private void cycleKeybarLayer() {
        keybarLayer = (keybarLayer % KEYBAR_LAYER_COUNT) + 1;
        Haptics.tick(this);
        buildKeybar();
        showBannerWithDuration(layerHintText(keybarLayer), false, 800L);
    }

    private static String layerHintText(int layer) {
        if (layer == 2) return "layer 2 · agent";
        if (layer == 3) return "layer 3 · fleet";
        return "layer 1 · core";
    }

    private void buildKeybar() {
        if (keybar == null) return;
        keybar.removeAllViews();
        ctrlChip = null;
        altChip = null;
        shiftChip = null;
        trackpadTogglePill = null;
        styleKeybarLayerButton();

        if (keybarLayer == 2) {
            // Layer 2 (Agent): swarm, exp, prev, next, yes, ^c, ^d
            addWeightedKeyCap("swarm", "\u001bs", OPXY_INK, false);
            addWeightedKeyCap("exp", "\u000f", OPXY_INK, false);
            addWeightedKeyCap("prev", "\u001b[1;3A", OPXY_INK, false);
            addWeightedKeyCap("next", "\u001b[1;3B", OPXY_INK, false);
            addWeightedKeyCap("yes", "y\r", OPXY_LIVE_GREEN, false);
            addWeightedKeyCap("^c", "\u0003", OPXY_ERROR_RED, false);
            addWeightedKeyCap("^d", "\u0004", OPXY_SECONDARY, true);
            return;
        }

        if (keybarLayer == 3) {
            // Layer 3 (Fleet): split, ports, airplay, copy, ←, →, kbd
            addWeightedActionKey("split", OPXY_INK, false, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    if (isSecondaryVisible()) {
                        closeSecondaryPane(true);
                        showBanner("Closed secondary pane", false);
                    } else {
                        showSplitPickerSheet();
                    }
                }
            });
            addWeightedActionKey("ports", OPXY_INK, false, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    if (portDrawer != null && portDrawer.getVisibility() == View.VISIBLE) {
                        closePortDrawer();
                    } else {
                        openFirstOrPickPort();
                    }
                }
            });
            addWeightedActionKey("airplay", OPXY_INK, false, new Runnable() {
                @Override
                public void run() {
                    Haptics.click(SessionWindowActivity.this);
                    AirPlayBridge.showSheet(SessionWindowActivity.this);
                }
            });
            addWeightedActionKey("copy", OPXY_INK, false, new Runnable() {
                @Override
                public void run() {
                    copyLastTerminalLines(COPY_LAST_LINES_COUNT);
                }
            });
            addWeightedKeyCap("←", "\u001b[D", OPXY_INK, false);
            addWeightedKeyCap("→", "\u001b[C", OPXY_INK, false);
            addWeightedKeyCap("kbd", "KBD", OPXY_SECONDARY, true);
            return;
        }

        // Layer 1 (Core): esc, tab, ctrl, alt, pad, ↑, ↓, ↵
        addWeightedKeyCap("esc", "\u001b", OPXY_INK, false);
        addWeightedKeyCap("tab", "\t", OPXY_INK, false);
        ctrlChip = addModifierChip("ctrl", 0, false);
        altChip = addModifierChip("alt", 1, false);
        trackpadTogglePill = buildTrackpadTogglePill(false);
        keybar.addView(trackpadTogglePill);
        addWeightedKeyCap("↑", "\u001b[A", OPXY_INK, false);
        addWeightedKeyCap("↓", "\u001b[B", OPXY_INK, false);
        addWeightedKeyCap("↵", "\r", OPXY_VERMILION, true);
        syncModifierVisuals();
        syncTrackpadToggleVisual();
    }

    private TextView createWeightedKeyButton(String label, int textColor, boolean isLast) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        btn.setTypeface(interMedium());
        btn.setGravity(Gravity.CENTER);
        btn.setMaxLines(1);
        btn.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP);
        btn.setBackground(createKeycapBox(OPXY_KEYCAP, OPXY_KEYCAP_RIM, 8f));
        btn.setPadding(dp(2), 0, dp(2), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
        if (!isLast) {
            lp.setMarginEnd(dp(3));
        }
        btn.setLayoutParams(lp);
        SpringAnimator.attachPressSpring(btn, 0.94f);
        return btn;
    }

    private TextView buildTrackpadTogglePill(boolean isLast) {
        TextView pill = createWeightedKeyButton("pad", OPXY_VERMILION, isLast);
        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                toggleTrackpadOverlay();
            }
        });
        return pill;
    }

    private void syncTrackpadToggleVisual() {
        if (trackpadTogglePill == null) return;
        boolean open = trackpadOverlay != null && trackpadOverlay.getVisibility() == View.VISIBLE;
        if (open) {
            trackpadTogglePill.setBackground(createKeycapBox(OPXY_VERMILION, OPXY_VERMILION, 8f));
            trackpadTogglePill.setTextColor(OPXY_OLED_BLACK);
        } else {
            trackpadTogglePill.setBackground(createKeycapBox(OPXY_KEYCAP, OPXY_KEYCAP_RIM, 8f));
            trackpadTogglePill.setTextColor(OPXY_VERMILION);
        }
    }

    private void toggleTrackpadOverlay() {
        if (trackpadOverlay == null) return;
        if (trackpadOverlay.getVisibility() == View.VISIBLE) {
            hideTrackpadOverlay();
        } else {
            showTrackpadOverlay();
        }
    }

    private void showTrackpadOverlay() {
        if (trackpadOverlay == null) return;
        if (trackpadOverlay.getVisibility() == View.VISIBLE) return;
        trackpadOverlay.setVisibility(View.VISIBLE);
        trackpadOverlay.setTranslationY(dp(20));
        trackpadOverlay.setAlpha(0f);
        trackpadOverlay.animate().alpha(1f).setDuration(160L).start();
        SpringAnimator.animateTranslationY(trackpadOverlay, 0f, 0f, 400f, 0.74f, null);
        syncTrackpadToggleVisual();
    }

    private void hideTrackpadOverlay() {
        if (trackpadOverlay == null) return;
        trackpadOverlay.setVisibility(View.GONE);
        trackpadOverlay.setTranslationY(0f);
        trackpadOverlay.setAlpha(1f);
        syncTrackpadToggleVisual();
    }

    private TextView addModifierChip(String label, final int modIndex, boolean isLast) {
        TextView chip = createWeightedKeyButton(label, OPXY_INK, isLast);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.tick(SessionWindowActivity.this);
                if (modIndex == 0) ctrlLatched = !ctrlLatched;
                else if (modIndex == 1) altLatched = !altLatched;
                else shiftLatched = !shiftLatched;
                syncModifierVisuals();
                syncPendingModifiersToFocusedView();
            }
        });
        chip.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                toggleTrackpadOverlay();
                return true;
            }
        });
        keybar.addView(chip);
        return chip;
    }

    private void syncModifierVisuals() {
        applyChipVisual(ctrlChip, ctrlLatched);
        applyChipVisual(altChip, altLatched);
        applyChipVisual(shiftChip, shiftLatched);
        applyTabletopModVisual(tabletopCtrlBtn, ctrlLatched);
        applyTabletopModVisual(tabletopAltBtn, altLatched);
    }

    private void applyChipVisual(TextView chip, boolean latched) {
        if (chip == null) return;
        chip.setBackground(createKeycapBox(
                latched ? OPXY_VERMILION : OPXY_KEYCAP,
                latched ? OPXY_VERMILION : OPXY_KEYCAP_RIM,
                8f));
        chip.setTextColor(latched ? OPXY_OLED_BLACK : OPXY_INK);
    }

    private void applyTabletopModVisual(TextView btn, boolean latched) {
        if (btn == null) return;
        btn.setBackground(createKeycapBox(
                latched ? OPXY_VERMILION : OPXY_KEYCAP,
                latched ? OPXY_VERMILION : OPXY_KEYCAP_RIM,
                8f));
        btn.setTextColor(latched ? OPXY_OLED_BLACK : OPXY_INK);
    }

    private void clearModifiers() {
        if (!ctrlLatched && !altLatched && !shiftLatched) return;
        ctrlLatched = false;
        altLatched = false;
        shiftLatched = false;
        syncModifierVisuals();
        syncPendingModifiersToFocusedView();
    }

    private String applyModifiersToArrow(char dir) {
        int modCode = 1
                + (shiftLatched ? 1 : 0)
                + (altLatched ? 2 : 0)
                + (ctrlLatched ? 4 : 0);
        if (modCode > 1) {
            clearModifiers();
            return "\u001b[1;" + modCode + dir;
        }
        return "\u001b[" + dir;
    }

    private void toggleSoftKeyboard() {
        GhosttyTerminalView tv = getFocusedGhosttyView();
        if (tv == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return;
        if (imeVisible) {
            imm.hideSoftInputFromWindow(tv.getWindowToken(), 0);
        } else {
            tv.requestFocus();
            imm.showSoftInput(tv, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void copyLastTerminalLines(int maxLines) {
        GhosttyTerminalView tv = getFocusedGhosttyView();
        if (tv == null || !tv.isNativeReady()) {
            Haptics.error(this);
            showBanner("Terminal not ready", true);
            return;
        }
        String text = tv.extractLastLines(maxLines);
        if (text == null || text.trim().isEmpty()) {
            Haptics.error(this);
            showBanner("Terminal buffer empty", true);
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("rex-terminal-tail", text));
        }
        int lineCount = text.split("\n", -1).length;
        Haptics.approve(this);
        showBanner("Copied " + lineCount + " lines", false);
    }

    private void dispatchKeySequence(String seq) {
        if ("y\r".equals(seq)) {
            Haptics.approve(SessionWindowActivity.this);
        } else {
            Haptics.tick(SessionWindowActivity.this);
        }
        GhosttyTerminalView tv = getFocusedGhosttyView();
        if ("KBD".equals(seq)) {
            toggleSoftKeyboard();
            return;
        }
        if (tv != null) {
            tv.scrollToBottom();
        }
        String out = seq;
        if ("\r".equals(seq) && shiftLatched) {
            out = "\u001b[13;2u";
            clearModifiers();
        } else if ("\t".equals(seq) && shiftLatched) {
            out = "\u001b[Z";
            clearModifiers();
        } else if (seq.startsWith("\u001b[") && seq.length() == 3
                && (ctrlLatched || altLatched || shiftLatched)) {
            out = applyModifiersToArrow(seq.charAt(2));
        } else if (altLatched && !seq.startsWith("\u001b")) {
            out = "\u001b" + seq;
            clearModifiers();
        }
        sendFocusedInput(out);
    }

    private void addWeightedKeyCap(final String label, final String seq, int textColor, boolean isLast) {
        TextView btn = createWeightedKeyButton(label, textColor, isLast);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dispatchKeySequence(seq);
            }
        });
        btn.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                toggleTrackpadOverlay();
                return true;
            }
        });
        keybar.addView(btn);
    }

    private void addWeightedActionKey(final String label, int textColor, boolean isLast, final Runnable action) {
        TextView btn = createWeightedKeyButton(label, textColor, isLast);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (action != null) action.run();
            }
        });
        keybar.addView(btn);
    }

    private GhosttyTerminalView.Listener createTerminalListener(final int paneIndex) {
        return new GhosttyTerminalView.Listener() {
            @Override
            public void onTerminalResize(int cols, int rows, int cellWidthPx, int cellHeightPx) {
                RexSessionPool.PooledSession s = (paneIndex == 1) ? secondaryPooledSession : pooledSession;
                if (s != null) {
                    s.sendResize(cols, rows, cellWidthPx, cellHeightPx);
                }
            }

            @Override
            public void onTerminalInput(String utf8Bytes) {
                if (paneIndex != focusedPane && (paneIndex == 0 || isSecondaryVisible())) {
                    setFocusedPane(paneIndex);
                }
                sendToPane(paneIndex, utf8Bytes);
            }

            @Override
            public void onTextSelected(final String text) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (text == null || text.trim().isEmpty()) {
                            hideCopyPill();
                        } else {
                            selectionPane = paneIndex;
                            showCopyPill(text);
                        }
                    }
                });
            }

            @Override
            public void onUrlTapped(final String url) {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed() || url == null || url.trim().isEmpty()) return;
                        handleTappedUrl(url.trim());
                    }
                });
            }

            @Override
            public void onModifierConsumed() {
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        clearModifiers();
                    }
                });
            }
        };
    }

    private HapticTrackpadView.Listener createTrackpadListener(final boolean allowDismissOverlay) {
        return new HapticTrackpadView.Listener() {
            @Override
            public void onMove(int dxCols, int dyRows) {
                GhosttyTerminalView tv = getFocusedGhosttyView();
                if (tv != null) {
                    tv.scrollToBottom();
                    tv.sendTrackpadDelta(dxCols, dyRows, true);
                }
            }

            @Override
            public void onTap() {
                GhosttyTerminalView tv = getFocusedGhosttyView();
                if (tv != null) tv.scrollToBottom();
                sendFocusedInput("\r");
            }

            @Override
            public void onTwoFingerTap() {
                sendFocusedInput("\u001b");
            }

            @Override
            public void onDismiss() {
                if (allowDismissOverlay) {
                    hideTrackpadOverlay();
                }
            }
        };
    }

    @SuppressLint("ClickableViewAccessibility")
    private void wireControls() {
        ghosttyView.setListener(createTerminalListener(0));
        ghosttyView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN && focusedPane != 0) {
                    setFocusedPane(0);
                }
                return false;
            }
        });

        if (secondaryGhosttyView != null) {
            secondaryGhosttyView.setListener(createTerminalListener(1));
            secondaryGhosttyView.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN && focusedPane != 1) {
                        setFocusedPane(1);
                    }
                    return false;
                }
            });
        }

        if (secondaryHeader != null) {
            secondaryHeader.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (focusedPane != 1) {
                        Haptics.tick(SessionWindowActivity.this);
                        setFocusedPane(1);
                    }
                }
            });
        }

        if (secondarySwapBtn != null) {
            SpringAnimator.attachPressSpring(secondarySwapBtn, 0.90f);
            secondarySwapBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    swapPanes();
                }
            });
        }

        if (secondaryCloseBtn != null) {
            SpringAnimator.attachPressSpring(secondaryCloseBtn, 0.90f);
            secondaryCloseBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(SessionWindowActivity.this);
                    closeSecondaryPane(true);
                }
            });
        }

        // Draggable 2-pane frosted splitter (0.28f..0.72f with Haptics.tick snap at 0.50f)
        if (splitDivider != null) {
            splitDivider.setOnTouchListener(new View.OnTouchListener() {
                private float startRawX;
                private float startWeight;

                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            startRawX = event.getRawX();
                            startWeight = splitPrimaryWeight;
                            setSplitDragResizeFrozen(true);
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                            Haptics.tick(SessionWindowActivity.this);
                            if (splitHandle != null) {
                                GradientDrawable grip = new GradientDrawable();
                                grip.setShape(GradientDrawable.RECTANGLE);
                                grip.setCornerRadius(dp(2));
                                grip.setColor(OPXY_VERMILION);
                                splitHandle.setBackground(grip);
                            }
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            int totalW = primaryPaneContainer.getWidth() + secondaryPaneContainer.getWidth();
                            if (totalW > 0) {
                                float dx = event.getRawX() - startRawX;
                                float rawW = startWeight + (dx / (float) totalW);
                                float clamped = Math.max(SPLIT_MIN_WEIGHT, Math.min(SPLIT_MAX_WEIGHT, rawW));
                                if (Math.abs(clamped - SPLIT_SNAP_CENTER) <= SPLIT_SNAP_EPSILON) {
                                    clamped = SPLIT_SNAP_CENTER;
                                    if (!splitSnappedCenter) {
                                        splitSnappedCenter = true;
                                        Haptics.tick(SessionWindowActivity.this);
                                    }
                                } else {
                                    splitSnappedCenter = false;
                                }
                                splitPrimaryWeight = clamped;
                                applySplitWeights();
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            setSplitDragResizeFrozen(false);
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(false);
                            }
                            if (splitHandle != null) {
                                GradientDrawable grip = new GradientDrawable();
                                grip.setShape(GradientDrawable.RECTANGLE);
                                grip.setCornerRadius(dp(2));
                                grip.setColor(OPXY_BORDER_ACTIVE);
                                splitHandle.setBackground(grip);
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
        }

        // Wire Virtual Haptic Trackpads (popover + tabletop deck)
        if (trackpadOverlayView != null) {
            trackpadOverlayView.setListener(createTrackpadListener(true));
        }
        if (tabletopTrackpad != null) {
            tabletopTrackpad.setListener(createTrackpadListener(false));
        }
        if (trackpadCloseBtn != null) {
            SpringAnimator.attachPressSpring(trackpadCloseBtn, 0.90f);
            trackpadCloseBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tick(SessionWindowActivity.this);
                    hideTrackpadOverlay();
                }
            });
        }

        // Long-pressing Quick-Key Bar reveals trackpad popover
        if (keybarRow != null) {
            keybarRow.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Haptics.click(SessionWindowActivity.this);
                    toggleTrackpadOverlay();
                    return true;
                }
            });
        }

        // Attach Apple-grade press springs to all Dynamic Island controls & pills
        SpringAnimator.attachPressSpring(backBtn, 0.90f);
        SpringAnimator.attachPressSpring(portsBtn, 0.90f);
        SpringAnimator.attachPressSpring(approveBtn, 0.90f);
        SpringAnimator.attachPressSpring(beamBtn, 0.90f);
        SpringAnimator.attachPressSpring(moreBtn, 0.90f);
        SpringAnimator.attachPressSpring(attentionApproveBtn, 0.93f);
        SpringAnimator.attachPressSpring(attentionJumpBtn, 0.93f);
        SpringAnimator.attachPressSpring(copyPill, 0.94f);
        if (cameraBtn != null) {
            SpringAnimator.attachPressSpring(cameraBtn, 0.90f);
        }
        if (keybarLayerBtn != null) {
            SpringAnimator.attachPressSpring(keybarLayerBtn, 0.90f);
            keybarLayerBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cycleKeybarLayer();
                }
            });
        }
        SpringAnimator.attachPressSpring(voiceStopBtn, 0.93f);

        wireHeaderRotarySwipe();

        View portCloseBtn = findViewById(R.id.session_port_btn_close);
        View portExternalBtn = findViewById(R.id.session_port_btn_external);
        SpringAnimator.attachPressSpring(portCloseBtn, 0.90f);
        SpringAnimator.attachPressSpring(portExternalBtn, 0.90f);

        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(home);
            }
        });

        portsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                if (portDrawer.getVisibility() == View.VISIBLE) {
                    closePortDrawer();
                } else {
                    openFirstOrPickPort();
                }
            }
        });

        approveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.approve(SessionWindowActivity.this);
                clearSessionNotification(getFocusedHost(), getFocusedSessionId());
                showBanner(focusedPane == 1 ? ("Approved " + secondaryTitle + " ✓") : "Approved ✓", false);
                sendFocusedInput("y\r");
            }
        });

        beamBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.beam(SessionWindowActivity.this);
                final String targetHost = getFocusedHost();
                final String targetSid = getFocusedSessionId();
                final String shortHost = getFocusedShortHost();
                final String freshClip = readFreshLocalClipboardText(BEAM_CLIPBOARD_MAX_AGE_MS);
                final boolean shouldPushClip = freshClip != null
                        && !freshClip.isEmpty()
                        && !freshClip.equals(lastBeamedClipText);
                final boolean clipIsOtp = shouldPushClip
                        && ContinuityClient.extractOtpCode(null, freshClip) != null;

                showBanner("Focusing on " + shortHost + "…", false);
                FleetClient.runAsync(new Runnable() {
                    @Override
                    public void run() {
                        final FleetModels.ActionResult res = FleetClient.beamSession(
                                SessionWindowActivity.this, targetHost, targetSid);
                        boolean synced = false;
                        if (shouldPushClip) {
                            synced = ContinuityClient.pushClipboard(
                                    SessionWindowActivity.this, freshClip, clipIsOtp);
                            if (synced) {
                                lastBeamedClipText = freshClip;
                            }
                        }
                        final boolean clipSynced = synced;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (isFinishing() || isDestroyed()) return;
                                if (res != null && res.ok) {
                                    Haptics.approve(SessionWindowActivity.this);
                                    showBanner(clipSynced
                                            ? ("Focused on " + shortHost + " · clip synced")
                                            : ("Focused on " + shortHost), false);
                                } else {
                                    Haptics.error(SessionWindowActivity.this);
                                    String msg = (res != null && res.message != null && !res.message.isEmpty())
                                            ? res.message : "network error";
                                    showBanner("Beam failed: " + msg, true);
                                }
                            }
                        });
                    }
                });
            }
        });

        moreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                showMoreMenu();
            }
        });

        wireVoiceTransceiver();

        if (cameraBtn != null) {
            cameraBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.click(SessionWindowActivity.this);
                    launchCameraCapture();
                }
            });
            cameraBtn.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    Haptics.click(SessionWindowActivity.this);
                    showCameraActionSheet();
                    return true;
                }
            });
        }

        voiceStopBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                stopInlineVoice(true);
            }
        });

        copyPill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                String txt = selectedTerminalText;
                if (txt != null && !txt.isEmpty()) {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("rex-terminal", txt));
                    }
                    showBanner("Copied " + txt.length() + " chars", false);
                }
                if (selectionPane == 1 && secondaryGhosttyView != null) {
                    secondaryGhosttyView.clearSelection();
                } else if (ghosttyView != null) {
                    ghosttyView.clearSelection();
                }
                hideCopyPill();
            }
        });

        attentionApproveBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final FleetModels.SessionInfo other = currentAttentionOther;
                if (other == null) return;
                Haptics.approve(SessionWindowActivity.this);
                clearSessionNotification(other.host, other.id);
                collapseDynamicIsland();
                showBanner("Approved " + other.cleanTitle() + " ✓", false);
                FleetClient.runAsync(new Runnable() {
                    @Override
                    public void run() {
                        final FleetModels.ActionResult res = FleetClient.sendApprove(
                                SessionWindowActivity.this, other.host, other.id);
                        if (!res.ok) {
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    Haptics.error(SessionWindowActivity.this);
                                    showBanner("Approve failed: " + res.message, true);
                                }
                            });
                        }
                    }
                });
            }
        });

        attentionJumpBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FleetModels.SessionInfo other = currentAttentionOther;
                if (other == null) return;
                Haptics.click(SessionWindowActivity.this);
                FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(SessionWindowActivity.this);
                String baseUrl = snap != null ? snap.activeBaseUrl : activeBaseUrl;
                SessionWindowActivity.launchFromView(
                        SessionWindowActivity.this, other, baseUrl, islandCapsule);
            }
        });

        portCloseBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                closePortDrawer();
            }
        });

        portExternalBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                if (!activePreviewUrl.isEmpty()) {
                    ChompyLauncher.openUrlInBrowser(SessionWindowActivity.this, activePreviewUrl);
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Rotary Swipe Session Switcher on Header
    // -------------------------------------------------------------------------

    @SuppressLint("ClickableViewAccessibility")
    private void wireHeaderRotarySwipe() {
        if (islandPrimaryRow == null) return;
        final float touchSlopPx = dp(12);
        final float detentPx = dp(44);
        final float maxVisualShiftPx = dp(18);

        islandPrimaryRow.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private boolean dragging;
            private boolean detentFired;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getRawX();
                        downY = event.getRawY();
                        dragging = false;
                        detentFired = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = event.getRawX() - downX;
                        float dy = event.getRawY() - downY;
                        if (!dragging && Math.abs(dx) > touchSlopPx && Math.abs(dx) > Math.abs(dy)) {
                            dragging = true;
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                        }
                        if (dragging) {
                            if (headerTitleGroup != null) {
                                float clamped = Math.max(-maxVisualShiftPx, Math.min(maxVisualShiftPx, dx * 0.35f));
                                headerTitleGroup.setTranslationX(clamped);
                            }
                            if (Math.abs(dx) >= detentPx && !detentFired) {
                                detentFired = true;
                                Haptics.tick(SessionWindowActivity.this);
                            } else if (Math.abs(dx) < detentPx * 0.7f && detentFired) {
                                detentFired = false;
                            }
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP: {
                        float dx = event.getRawX() - downX;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (headerTitleGroup != null) {
                            SpringAnimator.animateTranslationX(headerTitleGroup, 0f, 0f, 440f, 0.74f, null);
                        }
                        if (dragging && Math.abs(dx) >= detentPx) {
                            // Swipe left -> next session (+1); swipe right -> previous session (-1)
                            cycleHeaderSession(dx < 0f ? 1 : -1);
                        }
                        dragging = false;
                        detentFired = false;
                        return true;
                    }
                    case MotionEvent.ACTION_CANCEL:
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (headerTitleGroup != null) {
                            SpringAnimator.animateTranslationX(headerTitleGroup, 0f, 0f, 440f, 0.74f, null);
                        }
                        dragging = false;
                        detentFired = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void cycleHeaderSession(int delta) {
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.sessions == null || snap.sessions.isEmpty()) {
            showBanner("1/1 · " + formatSessionTitle(title), false);
            return;
        }
        List<FleetModels.SessionInfo> ordered = new ArrayList<>(snap.sessions);
        Collections.sort(ordered, new Comparator<FleetModels.SessionInfo>() {
            @Override
            public int compare(FleetModels.SessionInfo a, FleetModels.SessionInfo b) {
                int h = safeStr(a.host, "").compareToIgnoreCase(safeStr(b.host, ""));
                if (h != 0) return h;
                int t = safeStr(a.cleanTitle(), "").compareToIgnoreCase(safeStr(b.cleanTitle(), ""));
                if (t != 0) return t;
                return safeStr(a.id, "").compareToIgnoreCase(safeStr(b.id, ""));
            }
        });

        int total = ordered.size();
        if (total < 2) {
            showBanner("1/1 · " + ordered.get(0).cleanTitle(), false);
            return;
        }

        String selfKey = currentSessionKey();
        int curIdx = -1;
        for (int i = 0; i < total; i++) {
            if (selfKey.equals(ordered.get(i).uniqueKey())) {
                curIdx = i;
                break;
            }
        }
        int nextIdx = (curIdx < 0)
                ? 0
                : ((curIdx + delta) % total + total) % total;
        FleetModels.SessionInfo target = ordered.get(nextIdx);
        String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : activeBaseUrl;
        switchToSession(target, baseUrl, nextIdx + 1, total);
    }

    private void switchToSession(
            FleetModels.SessionInfo target,
            String baseUrl,
            int oneBasedIndex,
            int totalCount) {
        if (target == null) return;
        String nextKey = target.uniqueKey();
        if (currentSessionKey().equals(nextKey)) {
            showBanner(oneBasedIndex + "/" + totalCount + " · " + target.cleanTitle(), false);
            return;
        }

        detachPoolSession();
        hideCopyPill();
        lastExpandedAttentionKey = "";
        lastSmartChipsSignature = "";

        String effectiveBase = safeStr(baseUrl, activeBaseUrl);
        Intent nextIntent = buildLaunchIntent(this, target, effectiveBase, 0);
        setIntent(nextIntent);
        loadFromIntent(nextIntent);

        if (secondaryActive && currentSessionKey().equals(secondarySessionKey())) {
            closeSecondaryPane(true);
        }

        attachPoolSession();
        refreshFleetOverlays();
        scheduleSmartChipsRefresh(180L);
        pushCurrentSessionPresence();
        showBanner(oneBasedIndex + "/" + totalCount + " · " + target.cleanTitle(), false);
    }

    // -------------------------------------------------------------------------
    // Hold-to-Talk Voice Transceiver + Tap-to-Toggle Dictation
    // -------------------------------------------------------------------------

    private boolean isVoiceRecordingActive() {
        return voiceListening
                || (usingSpeachesVoice && speachesClient != null && speachesClient.isRecording());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void wireVoiceTransceiver() {
        if (voiceBtn == null) return;
        voiceBtn.setOnTouchListener(new View.OnTouchListener() {
            private boolean pressed = false;
            private boolean pttTriggered = false;
            private final Runnable pttStartRunnable = new Runnable() {
                @Override
                public void run() {
                    if (!pressed || isFinishing() || isDestroyed()) return;
                    if (!isVoiceRecordingActive()) {
                        pttTriggered = true;
                        pttSessionActive = true;
                        Haptics.click(SessionWindowActivity.this);
                        startInlineVoice();
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        pressed = true;
                        pttTriggered = false;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        SpringAnimator.animateScale(v, 0.90f, 540f, 0.72f);
                        mainHandler.removeCallbacks(pttStartRunnable);
                        mainHandler.postDelayed(pttStartRunnable, PTT_HOLD_THRESHOLD_MS);
                        return true;
                    case MotionEvent.ACTION_UP:
                        pressed = false;
                        mainHandler.removeCallbacks(pttStartRunnable);
                        SpringAnimator.animateScale(v, 1.0f, 380f, 0.62f);
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (pttTriggered) {
                            pttTriggered = false;
                            if (isVoiceRecordingActive()) {
                                Haptics.tick(SessionWindowActivity.this);
                                stopInlineVoice(true);
                            }
                        } else {
                            pttSessionActive = false;
                            Haptics.click(SessionWindowActivity.this);
                            if (isVoiceRecordingActive()) {
                                stopInlineVoice(true);
                            } else {
                                startInlineVoice();
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        pressed = false;
                        mainHandler.removeCallbacks(pttStartRunnable);
                        SpringAnimator.animateScale(v, 1.0f, 380f, 0.62f);
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        if (pttTriggered) {
                            pttTriggered = false;
                            if (isVoiceRecordingActive()) {
                                stopInlineVoice(true);
                            }
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    // -------------------------------------------------------------------------
    // Tailnet Speaches/Whisper Code Dictation + Seamless On-Device Fallback
    // -------------------------------------------------------------------------

    private void startInlineVoice() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, REQ_RECORD_AUDIO);
            showBanner("Grant microphone permission for dictation", false);
            return;
        }

        if (BridgePrefs.isSpeachesEnabled(this)) {
            startSpeachesVoice();
        } else {
            startAndroidSpeechRecognizer();
        }
    }

    private void startSpeachesVoice() {
        if (speachesClient == null) {
            speachesClient = new SpeachesVoiceClient(this);
        }
        usingSpeachesVoice = true;
        voiceListening = true;
        setVoiceVisualsActive(true, pttSessionActive
                ? "Release to transcribe (Whisper)…"
                : "Listening (Whisper)…");

        final boolean[] fallbackHandled = new boolean[] { false };
        boolean started = speachesClient.start(new SpeachesVoiceClient.Callback() {
            @Override
            public void onAmplitude(float rmsDb) {
                if (isFinishing() || isDestroyed()) return;
                if (voiceWaveform != null && voiceListening) {
                    voiceWaveform.setAmplitude(rmsDb);
                }
            }

            @Override
            public void onTranscribing() {
                if (isFinishing() || isDestroyed()) return;
                voiceListening = false;
                if (voiceWaveform != null) {
                    voiceWaveform.setActive(false);
                }
                if (voiceText != null) {
                    voiceText.setText("Transcribing (Whisper)…");
                }
                if (voiceStopBtn != null) {
                    voiceStopBtn.setText("Cancel");
                }
            }

            @Override
            public void onResult(String transcript) {
                if (isFinishing() || isDestroyed()) return;
                usingSpeachesVoice = false;
                voiceListening = false;
                pttSessionActive = false;
                setVoiceVisualsActive(false, null);
                if (transcript != null && !transcript.trim().isEmpty()) {
                    injectDictatedText(transcript.trim(), "Whisper");
                } else {
                    showBanner("No speech heard", false);
                }
            }

            @Override
            public void onFallbackNeeded(String reason) {
                if (isFinishing() || isDestroyed() || fallbackHandled[0]) return;
                fallbackHandled[0] = true;
                usingSpeachesVoice = false;
                voiceListening = false;
                startAndroidSpeechRecognizer();
            }

            @Override
            public void onError(String message) {
                if (isFinishing() || isDestroyed()) return;
                usingSpeachesVoice = false;
                voiceListening = false;
                pttSessionActive = false;
                setVoiceVisualsActive(false, null);
                Haptics.error(SessionWindowActivity.this);
                showBanner("Whisper error: " + safeStr(message, "failed"), true);
            }
        });

        if (!started && !fallbackHandled[0]) {
            fallbackHandled[0] = true;
            usingSpeachesVoice = false;
            voiceListening = false;
            startAndroidSpeechRecognizer();
        }
    }

    private void startAndroidSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setVoiceVisualsActive(false, null);
            startActivity(new Intent(this, AssistActivity.class));
            return;
        }

        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
                speechRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override
                    public void onReadyForSpeech(Bundle params) {
                        voiceText.setText("Listening (On-Device)…");
                    }

                    @Override
                    public void onBeginningOfSpeech() {}

                    @Override
                    public void onRmsChanged(float rmsdB) {
                        if (voiceWaveform != null && voiceListening) {
                            voiceWaveform.setAmplitude(rmsdB);
                        }
                    }

                    @Override
                    public void onBufferReceived(byte[] buffer) {}

                    @Override
                    public void onEndOfSpeech() {
                        voiceText.setText("Processing…");
                    }

                    @Override
                    public void onError(int error) {
                        stopInlineVoice(false);
                        if (error == SpeechRecognizer.ERROR_NO_MATCH
                                || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            showBanner("No speech heard", false);
                        } else if (error == SpeechRecognizer.ERROR_CLIENT
                                || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                                || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            startActivity(new Intent(SessionWindowActivity.this, AssistActivity.class));
                        } else {
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Dictation error (" + error + ")", true);
                        }
                    }

                    @Override
                    public void onResults(Bundle results) {
                        stopInlineVoice(false);
                        ArrayList<String> matches = results != null
                                ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (matches != null && !matches.isEmpty()) {
                            String text = matches.get(0);
                            if (text != null && !text.trim().isEmpty()) {
                                injectDictatedText(text.trim(), "Dictated");
                            }
                        }
                    }

                    @Override
                    public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> partial = partialResults != null
                                ? partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) : null;
                        if (partial != null && !partial.isEmpty()) {
                            String txt = partial.get(0);
                            if (txt != null && !txt.trim().isEmpty()) {
                                String clean = txt.trim();
                                if (clean.length() > 34) {
                                    clean = "…" + clean.substring(clean.length() - 33);
                                }
                                voiceText.setText(clean);
                            }
                        }
                    }

                    @Override
                    public void onEvent(int eventType, Bundle params) {}
                });
            }

            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);

            usingSpeachesVoice = false;
            voiceListening = true;
            setVoiceVisualsActive(true, pttSessionActive
                    ? "Release to transcribe…"
                    : "Listening (On-Device)…");
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            stopInlineVoice(false);
            startActivity(new Intent(this, AssistActivity.class));
        }
    }

    private void injectDictatedText(String cleaned, String sourceLabel) {
        GhosttyTerminalView tv = getFocusedGhosttyView();
        if (tv != null) {
            tv.scrollToBottom();
        }
        sendFocusedInput(cleaned);
        Haptics.approve(SessionWindowActivity.this);
        String preview = cleaned.length() > 34 ? (cleaned.substring(0, 34) + "…") : cleaned;
        showBanner(sourceLabel + " → PTY: " + preview, false);
    }

    private void stopInlineVoice(boolean stopAndCommit) {
        if (usingSpeachesVoice && speachesClient != null) {
            if (stopAndCommit && speachesClient.isRecording()) {
                voiceListening = false;
                if (voiceWaveform != null) {
                    voiceWaveform.setActive(false);
                }
                if (voiceText != null) {
                    voiceText.setText("Transcribing (Whisper)…");
                }
                if (voiceStopBtn != null) {
                    voiceStopBtn.setText("Cancel");
                }
                speachesClient.stopAndTranscribe();
                return;
            }
            speachesClient.cancel();
            usingSpeachesVoice = false;
            voiceListening = false;
            setVoiceVisualsActive(false, null);
            return;
        }

        boolean wasActive = voiceListening || (voiceBar != null && voiceBar.getVisibility() == View.VISIBLE);
        voiceListening = false;
        if (wasActive) {
            setVoiceVisualsActive(false, null);
        }
        if (speechRecognizer != null) {
            try {
                if (stopAndCommit) {
                    speechRecognizer.stopListening();
                } else {
                    speechRecognizer.cancel();
                }
            } catch (Exception ignored) {}
        }
    }

    private void setVoiceVisualsActive(boolean active, String initialLabel) {
        if (voiceBar == null || keybarRow == null) return;
        if (active) {
            voiceText.setText(initialLabel != null ? initialLabel : "Listening…");
            if (voiceStopBtn != null) {
                voiceStopBtn.setText("stop");
            }
            voiceBar.setBackground(createKeycapBox(OPXY_CARD, OPXY_KEYCAP_RIM, 8f));
            // Keep keybarRow VISIBLE (alpha 0) while voiceBar covers it so active hold-to-talk
            // touch streams on voiceBtn are never cancelled mid-hold by Android ViewGroup.
            keybarRow.animate().cancel();
            keybarRow.setAlpha(0f);
            if (voiceBar.getVisibility() != View.VISIBLE) {
                voiceBar.setVisibility(View.VISIBLE);
                voiceBar.setTranslationY(dp(12));
                voiceBar.setAlpha(0f);
                voiceBar.animate().alpha(1f).setDuration(160L).start();
                SpringAnimator.animateTranslationY(voiceBar, 0f, 0f, 400f, 0.74f, null);
            }
            if (voiceWaveform != null) {
                voiceWaveform.setActive(true);
            }
        } else {
            pttSessionActive = false;
            if (voiceWaveform != null) {
                voiceWaveform.setActive(false);
            }
            if (voiceStopBtn != null) {
                voiceStopBtn.setText("stop");
            }
            voiceBar.setVisibility(View.GONE);
            keybarRow.setVisibility(View.VISIBLE);
            keybarRow.setTranslationY(dp(8));
            keybarRow.setAlpha(0f);
            keybarRow.animate().alpha(1f).setDuration(150L).start();
            SpringAnimator.animateTranslationY(keybarRow, 0f, 0f, 420f, 0.78f, null);
        }
    }

    // -------------------------------------------------------------------------
    // 1-Tap Camera / Whiteboard Capture + Latest Screenshot -> Focused PTY
    // -------------------------------------------------------------------------

    private void showCameraActionSheet() {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Capture photo",
                "Snap photo or whiteboard and inject path",
                R.drawable.ic_plus,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        launchCameraCapture();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Send latest screenshot",
                "Upload newest screenshot straight into " + getFocusedTitle(),
                R.drawable.ic_send,
                R.color.status_ok,
                new Runnable() {
                    @Override
                    public void run() {
                        sendLatestScreenshotToSession();
                    }
                }));
        M3BottomSheet.showActions(
                this,
                "Attach image",
                "Uploads and injects path into active terminal",
                items);
    }

    private boolean hasMediaImagesPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                    == PackageManager.PERMISSION_GRANTED) {
                return true;
            }
            if (Build.VERSION.SDK_INT >= 34
                    && checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                            == PackageManager.PERMISSION_GRANTED) {
                return true;
            }
            return false;
        }
        return true;
    }

    private void sendLatestScreenshotToSession() {
        if (!hasMediaImagesPermission()) {
            if (Build.VERSION.SDK_INT >= 33) {
                requestPermissions(
                        new String[] { Manifest.permission.READ_MEDIA_IMAGES },
                        REQ_MEDIA_IMAGES_PERMISSION);
                showBanner("Grant photo access to send latest screenshot", false);
                return;
            }
        }

        final String targetHost = getFocusedHost();
        final String targetSid = getFocusedSessionId();
        final int targetPane = focusedPane;
        showBanner("Finding latest screenshot…", false);

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                Uri chosenUri = null;
                String chosenName = null;
                String chosenMime = null;

                Uri fallbackUri = null;
                String fallbackName = null;
                String fallbackMime = null;

                String[] projection = new String[] {
                        MediaStore.Images.Media._ID,
                        MediaStore.Images.Media.DISPLAY_NAME,
                        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
                        MediaStore.Images.Media.RELATIVE_PATH,
                        MediaStore.Images.Media.MIME_TYPE,
                        MediaStore.Images.Media.DATE_ADDED
                };

                try (Cursor c = getContentResolver().query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        projection,
                        null,
                        null,
                        MediaStore.Images.Media.DATE_ADDED + " DESC")) {
                    if (c != null) {
                        int idCol = c.getColumnIndex(MediaStore.Images.Media._ID);
                        int nameCol = c.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME);
                        int bucketCol = c.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME);
                        int relCol = c.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH);
                        int mimeCol = c.getColumnIndex(MediaStore.Images.Media.MIME_TYPE);

                        int scanned = 0;
                        while (c.moveToNext() && scanned < 48) {
                            scanned++;
                            if (idCol < 0) break;
                            long id = c.getLong(idCol);
                            Uri rowUri = ContentUris.withAppendedId(
                                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                            String name = nameCol >= 0 ? c.getString(nameCol) : null;
                            String bucket = bucketCol >= 0 ? c.getString(bucketCol) : null;
                            String relPath = relCol >= 0 ? c.getString(relCol) : null;
                            String mime = mimeCol >= 0 ? c.getString(mimeCol) : null;

                            if (fallbackUri == null) {
                                fallbackUri = rowUri;
                                fallbackName = name;
                                fallbackMime = mime;
                            }

                            String bLow = bucket != null ? bucket.toLowerCase(Locale.US) : "";
                            String rLow = relPath != null ? relPath.toLowerCase(Locale.US) : "";
                            String nLow = name != null ? name.toLowerCase(Locale.US) : "";
                            if (bLow.contains("screenshot")
                                    || rLow.contains("screenshot")
                                    || nLow.startsWith("screenshot")) {
                                chosenUri = rowUri;
                                chosenName = name;
                                chosenMime = mime;
                                break;
                            }
                        }
                    }
                } catch (Throwable ignored) {}

                if (chosenUri == null) {
                    chosenUri = fallbackUri;
                    chosenName = fallbackName;
                    chosenMime = fallbackMime;
                }

                if (chosenUri == null) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("No screenshots found", true);
                        }
                    });
                    return;
                }

                final String filename = (chosenName != null && !chosenName.trim().isEmpty())
                        ? chosenName.trim()
                        : resolveDisplayName(chosenUri);
                final String mime = (chosenMime != null && !chosenMime.trim().isEmpty())
                        ? chosenMime.trim()
                        : "image/png";

                final byte[] bytes;
                try {
                    bytes = readCameraJpegWithDownscale(chosenUri);
                } catch (IllegalArgumentException tooBig) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Screenshot exceeds 8 MB limit", true);
                        }
                    });
                    return;
                } catch (Throwable e) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Could not read screenshot", true);
                        }
                    });
                    return;
                }

                if (bytes == null || bytes.length == 0) {
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Screenshot file was empty", true);
                        }
                    });
                    return;
                }

                FleetModels.ActionResult uploadRes = FleetClient.uploadFile(
                        SessionWindowActivity.this, targetHost, targetSid, filename, bytes);
                if (!uploadRes.ok) {
                    FleetModels.ActionResult dropRes = ContinuityClient.dropFileToHost(
                            SessionWindowActivity.this, targetHost, filename, mime, bytes);
                    if (dropRes.ok) {
                        uploadRes = dropRes;
                    }
                }

                final FleetModels.ActionResult finalRes = uploadRes;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (finalRes.ok) {
                            Haptics.approve(SessionWindowActivity.this);
                            String remotePath = extractRemotePath(finalRes.json);
                            boolean alreadyInjected = finalRes.json != null
                                    && finalRes.json.optBoolean("injected", false);
                            GhosttyTerminalView tv = (targetPane == 1 && isSecondaryVisible())
                                    ? secondaryGhosttyView : ghosttyView;
                            if (!remotePath.isEmpty() && !alreadyInjected) {
                                if (tv != null) tv.scrollToBottom();
                                sendToPane(targetPane, remotePath + " ");
                                showBanner("Screenshot → " + remotePath, false);
                            } else if (!remotePath.isEmpty()) {
                                showBanner("Screenshot → " + remotePath, false);
                            } else {
                                showBanner("Sent " + filename + " ✓", false);
                            }
                        } else {
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Screenshot upload failed: " + finalRes.message, true);
                        }
                    }
                });
            }
        });
    }

    private void launchCameraCapture() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.CAMERA }, REQ_CAMERA_PERMISSION);
            showBanner("Grant camera permission for whiteboard capture", false);
            return;
        }
        deletePendingCaptureUri(pendingCameraCaptureUri);
        pendingCameraCaptureUri = null;

        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME,
                    "whiteboard_" + System.currentTimeMillis() + ".jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/RexBridge");
            }
            Uri captureUri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (captureUri == null) {
                Haptics.error(this);
                showBanner("Unable to prepare camera capture", true);
                return;
            }
            pendingCameraCaptureUri = captureUri;
            pendingUploadHost = getFocusedHost();
            pendingUploadSessionId = getFocusedSessionId();
            pendingUploadPane = focusedPane;
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, captureUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQ_CAPTURE_PHOTO);
        } catch (Exception e) {
            deletePendingCaptureUri(pendingCameraCaptureUri);
            pendingCameraCaptureUri = null;
            pendingUploadHost = null;
            pendingUploadSessionId = null;
            pendingUploadPane = 0;
            Haptics.error(this);
            showBanner("Camera unavailable", true);
        }
    }

    private void deletePendingCaptureUri(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().delete(uri, null, null);
        } catch (Exception ignored) {}
    }

    private void launchImagePicker() {
        try {
            pendingUploadHost = getFocusedHost();
            pendingUploadSessionId = getFocusedSessionId();
            pendingUploadPane = focusedPane;
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("image/*");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(pick, "Attach image to " + getFocusedTitle()), REQ_PICK_IMAGE);
        } catch (Exception e) {
            pendingUploadHost = null;
            pendingUploadSessionId = null;
            pendingUploadPane = 0;
            Haptics.error(this);
            showBanner("Unable to open image picker", true);
        }
    }

    private void uploadImageUriToSession(
            final Uri uri,
            final boolean deleteTempMediaStoreRow,
            final String explicitHost,
            final String explicitSid,
            final int explicitPane) {
        final String targetHost = (explicitHost != null && !explicitHost.isEmpty())
                ? explicitHost : getFocusedHost();
        final String targetSid = (explicitSid != null && !explicitSid.isEmpty())
                ? explicitSid : getFocusedSessionId();
        final int targetPane = (explicitSid != null && !explicitSid.isEmpty())
                ? explicitPane : focusedPane;
        showBanner(deleteTempMediaStoreRow ? "Processing whiteboard photo…" : "Uploading image…", false);

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                try {
                    final String filename = deleteTempMediaStoreRow
                            ? ("whiteboard_" + (System.currentTimeMillis() % 100000L) + ".jpg")
                            : resolveDisplayName(uri);
                    final byte[] bytes;
                    try {
                        bytes = deleteTempMediaStoreRow
                                ? readCameraJpegWithDownscale(uri)
                                : readUriBytesBounded(uri, MAX_UPLOAD_BYTES);
                    } catch (IllegalArgumentException tooBig) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                Haptics.error(SessionWindowActivity.this);
                                showBanner("Image exceeds 8 MB limit", true);
                            }
                        });
                        return;
                    } catch (Throwable e) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                Haptics.error(SessionWindowActivity.this);
                                showBanner("Could not read image", true);
                            }
                        });
                        return;
                    }

                    if (bytes == null || bytes.length == 0) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                Haptics.error(SessionWindowActivity.this);
                                showBanner("Selected image was empty", true);
                            }
                        });
                        return;
                    }

                    final FleetModels.ActionResult res = FleetClient.uploadFile(
                            SessionWindowActivity.this, targetHost, targetSid, filename, bytes);
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (isFinishing() || isDestroyed()) return;
                            if (res.ok) {
                                Haptics.approve(SessionWindowActivity.this);
                                String remotePath = extractRemotePath(res.json);
                                boolean alreadyInjected = res.json != null && res.json.optBoolean("injected", false);
                                GhosttyTerminalView tv = (targetPane == 1 && isSecondaryVisible())
                                        ? secondaryGhosttyView : ghosttyView;
                                if (!remotePath.isEmpty() && !alreadyInjected) {
                                    if (tv != null) tv.scrollToBottom();
                                    sendToPane(targetPane, remotePath + " ");
                                    showBanner("Attached → " + remotePath, false);
                                } else if (!remotePath.isEmpty()) {
                                    showBanner("Attached " + filename + " → " + remotePath, false);
                                } else {
                                    showBanner("Uploaded " + filename + " ✓", false);
                                }
                            } else {
                                Haptics.error(SessionWindowActivity.this);
                                showBanner("Upload failed: " + res.message, true);
                            }
                        }
                    });
                } finally {
                    if (deleteTempMediaStoreRow) {
                        deletePendingCaptureUri(uri);
                    }
                }
            }
        });
    }

    private byte[] readCameraJpegWithDownscale(Uri uri) throws Exception {
        // First check raw size; if <= 6 MB, send crisp original JPEG directly
        try {
            byte[] raw = readUriBytesBounded(uri, CAMERA_DOWNSCALE_THRESHOLD_BYTES);
            if (raw != null && raw.length > 0) {
                return raw;
            }
        } catch (IllegalArgumentException overSixMb) {
            // Downscale via BitmapFactory when captured JPEG exceeds 6 MB
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            BitmapFactory.decodeStream(is, null, bounds);
        }

        int srcW = bounds.outWidth;
        int srcH = bounds.outHeight;
        if (srcW <= 0 || srcH <= 0) {
            return readUriBytesBounded(uri, MAX_UPLOAD_BYTES);
        }

        int sampleSize = 1;
        int maxDim = 2048;
        while ((srcW / (sampleSize * 2)) >= maxDim || (srcH / (sampleSize * 2)) >= maxDim) {
            sampleSize *= 2;
        }
        if (sampleSize < 2) {
            sampleSize = 2;
        }

        BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
        decodeOpts.inSampleSize = sampleSize;
        Bitmap bmp = null;
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            bmp = BitmapFactory.decodeStream(is, null, decodeOpts);
        }
        if (bmp == null) {
            return readUriBytesBounded(uri, MAX_UPLOAD_BYTES);
        }
        try {
            int quality = 85;
            while (quality >= 55) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, out);
                byte[] encoded = out.toByteArray();
                if (encoded.length <= MAX_UPLOAD_BYTES) {
                    return encoded;
                }
                quality -= 15;
            }
            throw new IllegalArgumentException("exceeds limit");
        } finally {
            bmp.recycle();
        }
    }

    private String resolveDisplayName(Uri uri) {
        String name = null;
        try (Cursor c = getContentResolver().query(
                uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    name = c.getString(idx);
                }
            }
        } catch (Exception ignored) {}
        if (name != null && !name.trim().isEmpty()) {
            return name.trim();
        }
        String mime = null;
        try {
            mime = getContentResolver().getType(uri);
        } catch (Exception ignored) {}
        if (mime != null) {
            if (mime.contains("jpeg") || mime.contains("jpg")) return "screenshot.jpg";
            if (mime.contains("webp")) return "screenshot.webp";
            if (mime.contains("gif")) return "screenshot.gif";
        }
        return "screenshot.png";
    }

    private byte[] readUriBytesBounded(Uri uri, int maxBytes) throws Exception {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int total = 0;
            int n;
            while ((n = is.read(buf)) != -1) {
                total += n;
                if (total > maxBytes) {
                    throw new IllegalArgumentException("exceeds limit");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String extractRemotePath(JSONObject json) {
        if (json == null) return "";
        String[] keys = new String[] { "path", "remote_path", "file_path", "saved_path", "file" };
        for (String k : keys) {
            String v = json.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    // -------------------------------------------------------------------------
    // Selection Copy Pill & Tap-to-Open URL
    // -------------------------------------------------------------------------

    private void showCopyPill(String text) {
        selectedTerminalText = text;
        copyPillText.setText("Copy (" + text.length() + ")");
        if (copyPill.getVisibility() != View.VISIBLE) {
            copyPill.setVisibility(View.VISIBLE);
            copyPill.setScaleX(0.88f);
            copyPill.setScaleY(0.88f);
            SpringAnimator.animateScale(copyPill, 1.0f, 420f, 0.72f);
        }
        mainHandler.removeCallbacks(hideCopyPillRunnable);
        mainHandler.postDelayed(hideCopyPillRunnable, 8000L);
    }

    private void hideCopyPill() {
        selectedTerminalText = "";
        copyPill.setVisibility(View.GONE);
        mainHandler.removeCallbacks(hideCopyPillRunnable);
    }

    private void handleTappedUrl(String rawUrl) {
        String url = rawUrl;
        if (url.startsWith("localhost:") || url.startsWith("127.0.0.1:")) {
            url = "http://" + url;
        }
        // Rewrite localhost:<port> through live Port Mesh if available
        if (url.startsWith("http://localhost:") || url.startsWith("http://127.0.0.1:")) {
            String mapped = resolveLocalhostViaPortMesh(url);
            if (mapped != null) {
                url = mapped;
            }
        }
        Haptics.tick(this);
        if (isUnfolded() && (url.startsWith("https://") || url.startsWith("http://"))) {
            openPortDrawer(url, url);
        } else {
            ChompyLauncher.openUrlInBrowser(this, url);
        }
    }

    private String resolveLocalhostViaPortMesh(String localUrl) {
        try {
            Uri uri = Uri.parse(localUrl);
            int port = uri.getPort();
            if (port <= 0) return null;
            FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
            if (snap == null) return null;
            for (FleetModels.PortEntry p : snap.ports) {
                if (p.port == port) {
                    String base = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
                    if (base != null && !base.isEmpty()) {
                        String path = uri.getEncodedPath();
                        String query = uri.getEncodedQuery();
                        StringBuilder out = new StringBuilder(base);
                        if (path != null && !path.isEmpty() && !"/".equals(path)) {
                            if (base.endsWith("/") && path.startsWith("/")) {
                                out.append(path.substring(1));
                            } else {
                                out.append(path);
                            }
                        }
                        if (query != null && !query.isEmpty()) {
                            out.append('?').append(query);
                        }
                        return out.toString();
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    // -------------------------------------------------------------------------
    // Dynamic Island Expansion, Fold Session Rail & Port Mesh Drawer
    // -------------------------------------------------------------------------

    private void registerFleetReceiver() {
        if (receiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(FleetMonitorService.ACTION_BROADCAST_UPDATE);
        filter.addAction(FleetMonitorService.ACTION_CONTINUITY_UPDATED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(fleetUpdateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(fleetUpdateReceiver, filter);
        }
        receiverRegistered = true;
    }

    private void unregisterFleetReceiver() {
        if (!receiverRegistered) return;
        try {
            unregisterReceiver(fleetUpdateReceiver);
        } catch (Exception ignored) {}
        receiverRegistered = false;
    }

    private void refreshFleetOverlays() {
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        refreshDynamicIslandAttention(snap);
        refreshPortsState(snap);
        if (isUnfolded()) {
            maybeRestoreSavedSecondaryPane();
            refreshFoldRail(snap);
        }
    }

    private void refreshDynamicIslandAttention(FleetModels.FleetSnapshot snap) {
        currentAttentionOther = null;
        if (snap != null) {
            String selfKey = currentSessionKey();
            String secKey = isSecondaryVisible() ? secondarySessionKey() : "";
            for (FleetModels.SessionInfo s : snap.sessions) {
                String k = s.uniqueKey();
                if (s.needsAttention() && !selfKey.equals(k) && !secKey.equals(k)) {
                    currentAttentionOther = s;
                    break;
                }
            }
        }
        if (currentAttentionOther == null) {
            if (islandExpanded) {
                collapseDynamicIsland();
            }
            lastExpandedAttentionKey = "";
            return;
        }

        boolean isError = "error".equalsIgnoreCase(currentAttentionOther.status);
        int barColor = isError ? OPXY_ERROR_RED : OPXY_OCHRE;
        if (islandExpandRow != null) {
            islandExpandRow.setBackground(createSignalStripDrawable(barColor));
        }
        attentionDot.setBackgroundTintList(ColorStateList.valueOf(barColor));
        SpannableStringBuilder attnSsb = new SpannableStringBuilder();
        String name = currentAttentionOther.cleanTitle();
        attnSsb.append(name);
        int statusStart = attnSsb.length();
        attnSsb.append(isError ? " · error" : " · needs approval");
        attnSsb.setSpan(
                new ForegroundColorSpan(barColor),
                statusStart, attnSsb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        attentionText.setText(attnSsb);
        attentionApproveBtn.setVisibility(isError ? View.GONE : View.VISIBLE);

        String attentionKey = currentAttentionOther.uniqueKey() + "|" + currentAttentionOther.status;
        if (!islandExpanded) {
            expandDynamicIsland();
            lastExpandedAttentionKey = attentionKey;
        } else if (!attentionKey.equals(lastExpandedAttentionKey)) {
            lastExpandedAttentionKey = attentionKey;
            islandCapsule.setScaleX(0.98f);
            islandCapsule.setScaleY(0.97f);
            SpringAnimator.animateScale(islandCapsule, 1.0f, 380f, 0.72f);
            Haptics.tick(this);
        }
    }

    private void expandDynamicIsland() {
        islandExpanded = true;
        styleDynamicIsland(true);
        SpringAnimator.cancel(islandExpandRow);
        islandExpandRow.animate().cancel();
        islandExpandRow.setVisibility(View.VISIBLE);
        islandExpandRow.setTranslationY(-dp(12));
        islandExpandRow.setAlpha(0f);
        islandExpandRow.animate().alpha(1f).setDuration(180L).start();
        SpringAnimator.animateTranslationY(islandExpandRow, 0f, 0f, 380f, 0.72f, null);

        islandCapsule.setScaleX(0.97f);
        islandCapsule.setScaleY(0.96f);
        SpringAnimator.animateScale(islandCapsule, 1.0f, 360f, 0.70f);

        attentionDot.clearAnimation();
        AlphaAnimation pulse = new AlphaAnimation(1.0f, 0.35f);
        pulse.setDuration(900L);
        pulse.setRepeatMode(Animation.REVERSE);
        pulse.setRepeatCount(Animation.INFINITE);
        attentionDot.startAnimation(pulse);
        Haptics.tick(this);
    }

    private void collapseDynamicIsland() {
        islandExpanded = false;
        attentionDot.clearAnimation();
        SpringAnimator.cancel(islandExpandRow);
        islandExpandRow.animate().cancel();
        islandExpandRow.animate().alpha(0f).setDuration(130L).start();
        SpringAnimator.animateTranslationY(islandExpandRow, -dp(12), 0f, 440f, 0.85f, new Runnable() {
            @Override
            public void run() {
                if (!islandExpanded && islandExpandRow != null) {
                    islandExpandRow.setVisibility(View.GONE);
                    islandExpandRow.setTranslationY(0f);
                    islandExpandRow.setAlpha(1f);
                    styleDynamicIsland(false);
                }
            }
        });
    }

    private void refreshFoldRail(FleetModels.FleetSnapshot snap) {
        foldRail.removeAllViews();
        if (snap == null || snap.sessions.isEmpty()) return;

        final String selfKey = currentSessionKey();
        final String secKey = isSecondaryVisible() ? secondarySessionKey() : "";
        final String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : activeBaseUrl;
        final RexSessionPool pool = RexSessionPool.getInstance(this);

        for (final FleetModels.SessionInfo s : snap.sessions) {
            final boolean isSelf = selfKey.equals(s.uniqueKey());
            final boolean isSecondary = !secKey.isEmpty() && secKey.equals(s.uniqueKey());
            final FrameLayout row = new FrameLayout(this);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
            rlp.bottomMargin = dp(4);
            row.setLayoutParams(rlp);
            row.setBackgroundResource(R.drawable.bg_row_ripple);

            if (isSelf || isSecondary) {
                View indicator = new View(this);
                FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(dp(3), dp(isSelf ? 24 : 16));
                indLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
                indicator.setLayoutParams(indLp);
                indicator.setBackgroundColor(isSelf ? OPXY_VERMILION : OPXY_STEEL_BLUE);
                row.addView(indicator);
            }

            ImageView iv = new ImageView(this);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(42), dp(42));
            ilp.gravity = Gravity.CENTER;
            iv.setLayoutParams(ilp);
            iv.setAlpha((isSelf || isSecondary) ? 1.0f : 0.86f);
            boolean warm = pool.isWarmLive(s.uniqueKey());
            iv.setImageBitmap(SessionIconFactory.createIcon(
                    this, s.cleanTitle(), s.hostSlug(baseUrl), s.status, warm));
            row.addView(iv);

            if (!isSelf) {
                SpringAnimator.attachPressSpring(row, 0.92f);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Haptics.click(SessionWindowActivity.this);
                        if (isSecondary) {
                            setFocusedPane(1);
                            showBanner("Focused " + s.cleanTitle(), false);
                        } else {
                            SessionWindowActivity.launchFromView(
                                    SessionWindowActivity.this, s, baseUrl, row);
                        }
                    }
                });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        Haptics.click(SessionWindowActivity.this);
                        // Open side-by-side right inside the 2-Pane Unfolded Canvas!
                        openSecondarySession(s, baseUrl);
                        return true;
                    }
                });
            }
            foldRail.addView(row);
        }

        // Circular OP-1 style '+' spawn button at bottom of the rail
        FrameLayout addWrap = new FrameLayout(this);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(40), dp(40));
        alp.topMargin = dp(6);
        addWrap.setLayoutParams(alp);
        addWrap.setBackground(createCircleButton(OPXY_BUTTON_CIRCLE, OPXY_KEYCAP_RIM));

        ImageView plus = new ImageView(this);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(18), dp(18));
        plp.gravity = Gravity.CENTER;
        plus.setLayoutParams(plp);
        plus.setImageResource(R.drawable.ic_plus);
        plus.setImageTintList(ColorStateList.valueOf(OPXY_VERMILION));
        addWrap.addView(plus);
        SpringAnimator.attachPressSpring(addWrap, 0.90f);
        addWrap.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(SessionWindowActivity.this);
                showSpawnSheet();
            }
        });
        foldRail.addView(addWrap);
    }

    private void refreshPortsState(FleetModels.FleetSnapshot snap) {
        boolean hasPorts = snap != null && !snap.ports.isEmpty();
        portsBtn.setVisibility(hasPorts ? View.VISIBLE : View.GONE);
        if (portDrawer.getVisibility() == View.VISIBLE) {
            renderPortPills(snap);
        }
    }

    private void renderPortPills(FleetModels.FleetSnapshot snap) {
        portPillsRow.removeAllViews();
        if (snap == null || snap.ports.isEmpty()) return;
        for (final FleetModels.PortEntry p : snap.ports) {
            final String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
            if (url == null || url.isEmpty()) continue;
            final String label = ":" + p.port + (p.process.isEmpty() ? "" : " " + p.process);
            boolean active = url.equals(activePreviewUrl);

            TextView pill = new TextView(this);
            pill.setText(label);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            pill.setTypeface(interMedium());
            pill.setFontFeatureSettings("tnum");
            pill.setBackground(createKeycapBox(
                    active ? OPXY_VERMILION : OPXY_KEYCAP,
                    active ? OPXY_VERMILION : OPXY_KEYCAP_RIM,
                    8f));
            pill.setTextColor(active ? OPXY_OLED_BLACK : OPXY_INK);
            pill.setPadding(dp(10), dp(5), dp(10), dp(5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(6));
            pill.setLayoutParams(lp);
            SpringAnimator.attachPressSpring(pill, 0.93f);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tick(SessionWindowActivity.this);
                    openPortDrawer(url, label);
                }
            });
            portPillsRow.addView(pill);
        }
    }

    private void openFirstOrPickPort() {
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.ports.isEmpty()) {
            showBanner("No live dev ports", false);
            return;
        }
        if (!activePreviewUrl.isEmpty()) {
            openPortDrawer(activePreviewUrl, portTitleView.getText().toString());
            return;
        }
        for (FleetModels.PortEntry p : snap.ports) {
            String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
            if (url != null && !url.isEmpty()) {
                String label = ":" + p.port + (p.process.isEmpty() ? "" : " · " + p.process);
                openPortDrawer(url, label);
                return;
            }
        }
        showBanner("No live dev ports", false);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void openPortDrawer(String url, String label) {
        if (!portWebViewInitialized) {
            portWebViewInitialized = true;
            WebSettings settings = portWebView.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setLoadWithOverviewMode(true);
            settings.setUseWideViewPort(true);
            portWebView.setWebViewClient(new WebViewClient() {
                @Override
                public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                    return false;
                }
            });
        }
        activePreviewUrl = url;
        portTitleView.setText(label != null && !label.isEmpty() ? label : url);
        portDrawerDivider.setVisibility(View.VISIBLE);
        portDrawer.setVisibility(View.VISIBLE);
        styleHeaderCircleButton(portsBtn, true, OPXY_OLED_BLACK, OPXY_INK);
        renderPortPills(FleetClient.getCachedSnapshot(this));
        portWebView.loadUrl(url);
    }

    private void closePortDrawer() {
        portDrawer.setVisibility(View.GONE);
        portDrawerDivider.setVisibility(View.GONE);
        styleHeaderCircleButton(portsBtn, false, OPXY_OLED_BLACK, OPXY_INK);
    }

    // -------------------------------------------------------------------------
    // Material 3 Expressive Bottom Sheets (Zero AlertDialogs!)
    // -------------------------------------------------------------------------

    private void showMoreMenu() {
        final boolean speachesOn = BridgePrefs.isSpeachesEnabled(this);
        final boolean tabletopOn = isTabletopDeckEffective();
        final boolean fit80On = BridgePrefs.getFitMinCols(this) >= BridgePrefs.FIT_MIN_COLS_80;

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        items.add(new M3BottomSheet.ActionItem(
                "Cover Fit 80 Cols",
                fit80On
                        ? "On · auto-scales narrow cover screen to 80 cols"
                        : "Off · manual font size (pinch to zoom)",
                R.drawable.ic_tune,
                fit80On ? R.color.status_ok : R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        int nextCols = (BridgePrefs.getFitMinCols(SessionWindowActivity.this)
                                >= BridgePrefs.FIT_MIN_COLS_80)
                                ? BridgePrefs.DEFAULT_FIT_MIN_COLS
                                : BridgePrefs.FIT_MIN_COLS_80;
                        BridgePrefs.setFitMinCols(SessionWindowActivity.this, nextCols);
                        applyFitMinColsPreference();
                        Haptics.tick(SessionWindowActivity.this);
                        showBanner(nextCols > 0 ? "Cover Fit: 80 cols" : "Cover Fit: Manual font", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Side-by-Side Pane…",
                isUnfolded()
                        ? (isSecondaryVisible()
                                ? ("Active: " + secondaryTitle + " · pick or replace")
                                : "Open a second live terminal right beside this one")
                        : "Launch another session in Android Split-Screen",
                R.drawable.ic_split,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        showSplitPickerSheet();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Tabletop Deck",
                "Pocket Laptop keycaps + trackpad · " + (tabletopOn ? "On" : "Off"),
                R.drawable.ic_tune,
                tabletopOn ? R.color.status_ok : R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        toggleManualTabletopDeck();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                speachesOn ? "Voice Engine: Whisper (Tailnet)" : "Voice Engine: On-Device",
                speachesOn
                        ? (BridgePrefs.getSpeachesUrl(SessionWindowActivity.this) + " · tap to switch")
                        : "Android SpeechRecognizer · tap to switch to Whisper",
                R.drawable.ic_mic,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        boolean next = !BridgePrefs.isSpeachesEnabled(SessionWindowActivity.this);
                        BridgePrefs.setSpeachesEnabled(SessionWindowActivity.this, next);
                        Haptics.tick(SessionWindowActivity.this);
                        showBanner(next ? "Voice: Whisper (Tailnet)" : "Voice: On-Device", false);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Capture Photo / Whiteboard",
                "Snap photo, auto-downscale & inject remote path",
                R.drawable.ic_plus,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        launchCameraCapture();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Attach Screenshot / Image",
                "Pick gallery image & inject remote path into agent",
                R.drawable.ic_plus,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        launchImagePicker();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Reconnect live libghostty",
                "Refresh direct wss:// terminal stream",
                R.drawable.ic_terminal,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        RexSessionPool.PooledSession target = getFocusedPooledSession();
                        if (target != null) {
                            target.forceReconnect();
                        } else {
                            attachPoolSession();
                        }
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Paste Pixel Clipboard",
                "Bracketed paste straight into focused PTY",
                R.drawable.ic_clipboard,
                R.color.m3_on_surface,
                new Runnable() {
                    @Override
                    public void run() {
                        pasteClipboardToPty();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Live Ports Preview",
                "Inspect :3000 / :5173 beside terminal",
                R.drawable.ic_globe,
                R.color.status_ok,
                new Runnable() {
                    @Override
                    public void run() {
                        showLivePortsSheet();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Pull Fleet Clipboard → Pixel",
                "Copy shared fleet clipboard to Android",
                R.drawable.ic_clipboard,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        pullClipboard();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Push Pixel Clipboard → Fleet",
                "Share Android clipboard across hosts",
                R.drawable.ic_send,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        pushClipboard();
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Open in Chompy",
                "Hand off pane to Chompy client",
                R.drawable.ic_beam,
                R.color.m3_on_surface_variant,
                new Runnable() {
                    @Override
                    public void run() {
                        ChompyLauncher.openPane(SessionWindowActivity.this, hostId, sessionId, blockId);
                    }
                }));
        items.add(new M3BottomSheet.ActionItem(
                "Close Session Window",
                "Disconnect pooled stream & remove Recents task",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        closeSessionWindow();
                    }
                }));

        M3BottomSheet.showActions(this, title, resolvedHost + " · " + status, items);
    }

    private void showLivePortsSheet() {
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.ports.isEmpty()) {
            showBanner("No live dev ports", false);
            return;
        }
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final FleetModels.PortEntry p : snap.ports) {
            final String url = !p.tailnetUrl.isEmpty() ? p.tailnetUrl : p.pathUrl;
            if (url == null || url.isEmpty()) continue;
            String slug = FleetModels.canonicalHostSlug(p.host, false, snap.activeBaseUrl);
            final String label = ":" + p.port + (p.process.isEmpty() ? "" : " · " + p.process);
            items.add(new M3BottomSheet.ActionItem(
                    label,
                    (slug != null ? slug : p.host) + " · " + url,
                    R.drawable.ic_globe,
                    R.color.status_ok,
                    new Runnable() {
                        @Override
                        public void run() {
                            openPortDrawer(url, label);
                        }
                    }));
        }
        if (items.isEmpty()) {
            showBanner("No live dev ports", false);
            return;
        }
        M3BottomSheet.showActions(this, "Live Port Mesh", "Opens in slide-over preview drawer", items);
    }

    private void showSplitPickerSheet() {
        FleetModels.FleetSnapshot snap = FleetClient.getCachedSnapshot(this);
        if (snap == null || snap.sessions.isEmpty()) {
            showBanner("No other active sessions", false);
            return;
        }
        final String selfKey = currentSessionKey();
        final String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : activeBaseUrl;
        final boolean useInAppCanvas = isUnfolded();
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();

        if (isSecondaryVisible()) {
            items.add(new M3BottomSheet.ActionItem(
                    "Close Secondary Pane",
                    "Return to full-width " + title,
                    R.drawable.ic_close,
                    R.color.m3_error,
                    new Runnable() {
                        @Override
                        public void run() {
                            closeSecondaryPane(true);
                        }
                    }));
        }

        for (final FleetModels.SessionInfo s : snap.sessions) {
            if (selfKey.equals(s.uniqueKey())) continue;
            items.add(new M3BottomSheet.ActionItem(
                    s.cleanTitle(),
                    s.resolvedHostName(baseUrl) + " · " + s.status,
                    R.drawable.ic_split,
                    R.color.m3_primary,
                    new Runnable() {
                        @Override
                        public void run() {
                            if (useInAppCanvas) {
                                openSecondarySession(s, baseUrl);
                            } else {
                                SessionWindowActivity.launchSplitAdjacent(SessionWindowActivity.this, s, baseUrl);
                            }
                        }
                    }));
        }
        if (items.isEmpty()) {
            showBanner("No other active sessions", false);
            return;
        }
        M3BottomSheet.showActions(
                this,
                "Side-by-Side Pane",
                useInAppCanvas
                        ? "Opens live beside primary terminal (drag divider to resize)"
                        : "Launches in native Android Split-Screen",
                items);
    }

    private void showSpawnSheet() {
        M3BottomSheet.showSpawnSheet(this, new M3BottomSheet.SpawnCallback() {
            @Override
            public void onSpawn(final String targetHost, final String agent, final String cwd) {
                showBanner("Spawning " + agent + " on " + targetHost + "…", false);
                FleetClient.runAsync(new Runnable() {
                    @Override
                    public void run() {
                        final FleetModels.ActionResult res = FleetClient.spawnSession(
                                SessionWindowActivity.this,
                                targetHost,
                                agent,
                                (cwd == null || cwd.trim().isEmpty()) ? "~" : cwd.trim(),
                                "",
                                "");
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (res.ok) {
                                    Haptics.approve(SessionWindowActivity.this);
                                } else {
                                    Haptics.error(SessionWindowActivity.this);
                                }
                                showBanner(res.ok ? ("Spawned " + agent) : ("Spawn failed: " + res.message), !res.ok);
                            }
                        });
                    }
                });
            }
        });
    }

    private void closeSessionWindow() {
        detachSecondaryPoolSession();
        secondaryPooledSession = null;
        RexSessionPool.PooledSession s = pooledSession;
        pooledSession = null;
        if (ghosttyView != null) {
            ghosttyView.detachNativeHandle();
        }
        if (s != null) {
            s.detachUi(poolListener);
            s.closeAndDestroy();
        } else if (!sessionId.isEmpty()) {
            RexSessionPool.getInstance(this).closeSession(currentSessionKey());
        }
        finishAndRemoveTask();
    }

    private void pasteTextToActivePty(String text) {
        if (text == null || text.isEmpty()) return;
        GhosttyTerminalView tv = getFocusedGhosttyView();
        if (tv != null) {
            tv.scrollToBottom();
        }
        RexSessionPool.PooledSession s = getFocusedPooledSession();
        if (s != null) {
            s.sendPaste(text);
        } else {
            sendFocusedInput(text);
        }
    }

    private String readFreshLocalClipboardText(long maxAgeMs) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            ClipDescription desc = clip.getDescription();
            if (desc != null) {
                long ts = desc.getTimestamp();
                if (ts > 0L && (System.currentTimeMillis() - ts) > maxAgeMs) {
                    return null;
                }
            }
            CharSequence cs = clip.getItemAt(0).coerceToText(this);
            if (cs == null) return null;
            String text = cs.toString();
            if (text.trim().isEmpty()) return null;
            ContinuityClient.ContinuityState state = ContinuityClient.getCachedState();
            if (state != null && state.clipboardHistory != null && !state.clipboardHistory.isEmpty()) {
                ContinuityClient.ClipboardEntry top = state.clipboardHistory.get(0);
                if (top != null && text.equals(top.text)) {
                    return null;
                }
            }
            return text;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void pasteClipboardToPty() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                || cm.getPrimaryClip().getItemCount() == 0) {
            Haptics.error(this);
            showBanner("Pixel clipboard empty", true);
            return;
        }
        CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (cs != null && cs.length() > 0) {
            String text = cs.toString();
            pasteTextToActivePty(text);
            Haptics.tick(this);
            showBanner("Pasted " + text.length() + " chars", false);
        }
    }

    private void pullClipboard() {
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.pullClipboard(SessionWindowActivity.this);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (res.ok && res.json != null) {
                            String txt = res.json.optString("text", "");
                            if (!txt.isEmpty()) {
                                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("rex-fleet", txt));
                                Haptics.approve(SessionWindowActivity.this);
                                showBanner("Pulled " + txt.length() + " chars", false);
                            } else {
                                showBanner("Fleet clipboard empty", false);
                            }
                        } else {
                            Haptics.error(SessionWindowActivity.this);
                            showBanner("Pull failed: " + res.message, true);
                        }
                    }
                });
            }
        });
    }

    private void pushClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        String txt = "";
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (cs != null) txt = cs.toString();
        }
        if (txt.isEmpty()) {
            Haptics.error(this);
            showBanner("Pixel clipboard empty", true);
            return;
        }
        final String payload = txt;
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.pushClipboard(SessionWindowActivity.this, payload);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (res.ok) {
                            Haptics.approve(SessionWindowActivity.this);
                        } else {
                            Haptics.error(SessionWindowActivity.this);
                        }
                        showBanner(res.ok ? ("Pushed " + payload.length() + " chars")
                                : ("Push failed: " + res.message), !res.ok);
                    }
                });
            }
        });
    }

    private void showBanner(String msg, boolean err) {
        showBannerWithDuration(msg, err, 2200L);
    }

    private void showBannerWithDuration(String msg, boolean err, long durationMs) {
        if (toastView == null) return;
        int signalColor = err ? OPXY_ERROR_RED : OPXY_VERMILION;
        toastView.setText(msg != null ? msg : "");
        toastView.setTypeface(interMedium());
        toastView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        toastView.setLetterSpacing(0f);
        toastView.setTextColor(OPXY_INK);
        toastView.setBackground(createSignalStripDrawable(signalColor));
        toastView.setPadding(dp(14), dp(7), dp(14), dp(7));
        toastView.setElevation(dp(6));
        if (toastView.getVisibility() != View.VISIBLE) {
            toastView.setVisibility(View.VISIBLE);
            toastView.setScaleX(0.95f);
            toastView.setScaleY(0.95f);
            SpringAnimator.animateScale(toastView, 1.0f, 420f, 0.74f);
        }
        mainHandler.removeCallbacks(clearToastRunnable);
        mainHandler.postDelayed(clearToastRunnable, Math.max(400L, durationMs));
    }

    // -------------------------------------------------------------------------
    // OP-XY Matte Black Industrial Chrome Helpers
    // -------------------------------------------------------------------------

    private CharSequence formatSessionTitle(String sessionTitle) {
        return (sessionTitle != null && !sessionTitle.trim().isEmpty())
                ? sessionTitle.trim()
                : "Rex Session";
    }

    private CharSequence formatCompactTickerTitle(
            String sessionTitle, String slug, String resolvedName, String modeLabel) {
        String cleanTitle = (sessionTitle != null && !sessionTitle.trim().isEmpty())
                ? sessionTitle.trim()
                : "Rex Session";
        String hostLabel = (slug != null && !slug.trim().isEmpty())
                ? slug.trim().toLowerCase(Locale.US)
                : (resolvedName != null && !resolvedName.trim().isEmpty()
                        ? resolvedName.trim().toLowerCase(Locale.US)
                        : "bd");
        String state = (modeLabel != null && !modeLabel.trim().isEmpty())
                ? modeLabel.trim().toLowerCase(Locale.US)
                : "live";

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        ssb.append(cleanTitle);
        int metaStart = ssb.length();
        ssb.append(" · ").append(hostLabel).append(" · ");
        ssb.setSpan(
                new ForegroundColorSpan(OPXY_SECONDARY),
                metaStart, ssb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int stateStart = ssb.length();
        ssb.append(state);
        int stateColor = OPXY_SECONDARY;
        if ("live".equals(state) || "active".equals(state)) {
            stateColor = OPXY_LIVE_GREEN;
        } else if ("connecting".equals(state)) {
            stateColor = OPXY_OCHRE;
        }
        ssb.setSpan(
                new ForegroundColorSpan(stateColor),
                stateStart, ssb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ssb.setSpan(
                new RelativeSizeSpan(0.84f),
                metaStart, ssb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private CharSequence formatSecondaryTitleSpan(String sessionTitle, String slug) {
        String clean = (sessionTitle != null && !sessionTitle.trim().isEmpty())
                ? sessionTitle.trim()
                : "Secondary";
        String hostLabel = (slug != null && !slug.trim().isEmpty())
                ? slug.trim().toLowerCase(Locale.US)
                : "";
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        ssb.append(clean);
        if (!hostLabel.isEmpty()) {
            int start = ssb.length();
            ssb.append(" · ").append(hostLabel);
            ssb.setSpan(
                    new ForegroundColorSpan(OPXY_SECONDARY),
                    start, ssb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ssb;
    }

    private CharSequence formatSubtitleLine(
            String slug, String resolvedName, String modeLabel, long rttMs, String shortPwd) {
        String hostLabel = (slug != null && !slug.trim().isEmpty())
                ? slug.trim().toLowerCase(Locale.US)
                : (resolvedName != null && !resolvedName.trim().isEmpty()
                        ? resolvedName.trim().toLowerCase(Locale.US)
                        : "bd");
        String state = (modeLabel != null && !modeLabel.trim().isEmpty())
                ? modeLabel.trim().toLowerCase(Locale.US)
                : "idle";

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        ssb.append(hostLabel).append(" · ");
        int stateStart = ssb.length();
        ssb.append(state);
        if ("live".equals(state) || "active".equals(state)) {
            ssb.setSpan(
                    new ForegroundColorSpan(OPXY_LIVE_GREEN),
                    stateStart, ssb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else if ("connecting".equals(state)) {
            ssb.setSpan(
                    new ForegroundColorSpan(OPXY_OCHRE),
                    stateStart, ssb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (rttMs > 0L) {
            ssb.append(" · ").append(String.valueOf(rttMs)).append("ms");
        }
        if (shortPwd != null && !shortPwd.isEmpty()) {
            ssb.append(" · ").append(shortPwd);
        }
        return ssb;
    }

    private void styleHeaderCircleButton(ImageButton btn, boolean active, int activeTint, int idleTint) {
        if (btn == null) return;
        btn.setBackground(createCircleButton(
                active ? OPXY_VERMILION : OPXY_BUTTON_CIRCLE,
                active ? OPXY_VERMILION : OPXY_KEYCAP_RIM));
        btn.setImageTintList(ColorStateList.valueOf(active ? activeTint : idleTint));
    }

    private GradientDrawable createCircleButton(int fillColor, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    private GradientDrawable createKeycapBox(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    private Drawable createSignalStripDrawable(int leftBarColor) {
        float r = 10f * getResources().getDisplayMetrics().density;
        GradientDrawable base = new GradientDrawable();
        base.setShape(GradientDrawable.RECTANGLE);
        base.setColor(OPXY_CARD);
        base.setCornerRadius(r);
        base.setStroke(Math.max(1, dp(1)), OPXY_HAIRLINE);

        GradientDrawable leftBar = new GradientDrawable();
        leftBar.setShape(GradientDrawable.RECTANGLE);
        leftBar.setColor(leftBarColor);
        leftBar.setCornerRadii(new float[] { r, r, 0f, 0f, 0f, 0f, r, r });
        leftBar.setSize(Math.max(3, dp(3)), -1);

        LayerDrawable ld = new LayerDrawable(new Drawable[] { base, leftBar });
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        return ld;
    }

    private Drawable createSplitDividerDrawable() {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(OPXY_OLED_BLACK);

        GradientDrawable hairline = new GradientDrawable();
        hairline.setShape(GradientDrawable.RECTANGLE);
        hairline.setColor(OPXY_HAIRLINE);
        hairline.setSize(Math.max(1, dp(1)), -1);

        LayerDrawable ld = new LayerDrawable(new Drawable[] { bg, hairline });
        ld.setLayerGravity(1, Gravity.CENTER_HORIZONTAL | Gravity.FILL_VERTICAL);
        return ld;
    }

    private Drawable createTopHairlineSurface(int fillColor, int lineColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(fillColor);

        GradientDrawable line = new GradientDrawable();
        line.setShape(GradientDrawable.RECTANGLE);
        line.setColor(lineColor);
        line.setSize(-1, Math.max(1, dp(1)));

        LayerDrawable ld = new LayerDrawable(new Drawable[] { bg, line });
        ld.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        return ld;
    }

    private Drawable createBottomHairlineSurface(int fillColor, int lineColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(fillColor);

        GradientDrawable line = new GradientDrawable();
        line.setShape(GradientDrawable.RECTANGLE);
        line.setColor(lineColor);
        line.setSize(-1, Math.max(1, dp(1)));

        LayerDrawable ld = new LayerDrawable(new Drawable[] { bg, line });
        ld.setLayerGravity(1, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
        return ld;
    }

    private static String safeStr(String v, String fallback) {
        return (v != null && !v.trim().isEmpty()) ? v.trim() : fallback;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
