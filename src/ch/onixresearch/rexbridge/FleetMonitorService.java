package ch.onixresearch.rexbridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.provider.MediaStore;
import android.util.Log;
import android.webkit.MimeTypeMap;

import org.json.JSONObject;

import java.io.OutputStream;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class FleetMonitorService extends Service {
    private static final String TAG = "RexFleetMonitor";
    public static final String ACTION_START = "ch.onixresearch.rexbridge.START_MONITOR";
    public static final String ACTION_STOP = "ch.onixresearch.rexbridge.STOP_MONITOR";
    public static final String ACTION_BROADCAST_UPDATE = "ch.onixresearch.rexbridge.FLEET_UPDATED";
    public static final String ACTION_CONTINUITY_UPDATED = "ch.onixresearch.rexbridge.CONTINUITY_UPDATED";
    public static final String ACTION_THEME_CHANGED = FleetClient.ACTION_THEME_CHANGED;

    private static final long CONTINUITY_SYNC_INTERVAL_MS = 20_000L;
    private static final int MAX_DROP_RETRY_ATTEMPTS = 3;
    private static final int MAX_TRACKED_CONTINUITY_IDS = 256;

    private static volatile boolean sRunning = false;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean continuitySyncInFlight = new AtomicBoolean(false);
    private volatile long lastContinuitySyncMs = 0L;
    private Thread workerThread;
    private final Map<String, String> lastSessionStates = new HashMap<>();
    private final Set<String> notifiedKilnIds = new HashSet<>();
    private final LinkedHashSet<String> handledReplyIds = new LinkedHashSet<>();
    private final LinkedHashSet<String> handledDropIds = new LinkedHashSet<>();
    private final LinkedHashMap<String, Integer> dropFailureCounts =
            new LinkedHashMap<String, Integer>(32, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
                    return size() > MAX_TRACKED_CONTINUITY_IDS;
                }
            };

    public static boolean isRunning() {
        return sRunning;
    }

    public static void startIfEnabled(Context ctx) {
        if (!BridgePrefs.isMonitorEnabled(ctx)) return;
        start(ctx);
    }

    public static void start(Context ctx) {
        Intent intent = new Intent(ctx, FleetMonitorService.class);
        intent.setAction(ACTION_START);
        try {
            ctx.startForegroundService(intent);
        } catch (Exception e) {
            Log.w(TAG, "Unable to start foreground service: " + e.getMessage());
        }
    }

    public static void stop(Context ctx) {
        Intent intent = new Intent(ctx, FleetMonitorService.class);
        intent.setAction(ACTION_STOP);
        try {
            ctx.stopService(intent);
        } catch (Exception ignored) {}
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        Notification notif = NotificationHelper.buildServiceNotification(this, "Connecting to fleet…");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NotificationHelper.NOTIF_ID_SERVICE, notif);
        }

        if (running.compareAndSet(false, true)) {
            sRunning = true;
            workerThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    monitorLoop();
                }
            }, "rex-fleet-monitor");
            workerThread.start();
        }
        return START_STICKY;
    }

    private void monitorLoop() {
        int backoffMs = 2000;
        syncContinuityAsync();
        while (running.get()) {
            boolean streamed = FleetClient.streamEventsOnce(this, new FleetClient.SseListener() {
                @Override
                public void onSnapshot(FleetModels.FleetSnapshot snapshot) {
                    handleSnapshot(snapshot);
                }

                @Override
                public void onContinuity(JSONObject continuityJson) {
                    onContinuity(continuityJson, BridgePrefs.getActiveUrl(FleetMonitorService.this));
                }

                @Override
                public void onContinuity(JSONObject continuityJson, String sourceBaseUrl) {
                    if (continuityJson == null) return;
                    String base = BridgePrefs.normalizeLanFastUrl(sourceBaseUrl);
                    if (base.isEmpty()) {
                        base = BridgePrefs.getActiveUrl(FleetMonitorService.this);
                    }
                    ContinuityClient.ContinuityState state =
                            ContinuityClient.parseStateJson(continuityJson, base);
                    if (state != null) {
                        handleContinuityState(state);
                    }
                }

                @Override
                public void onTheme(FleetModels.ThemeState theme) {
                    if (theme != null) {
                        FleetClient.applyRemoteThemeAndBroadcast(FleetMonitorService.this, theme);
                    }
                }
            }, running);

            if (!running.get()) break;

            if (streamed) {
                backoffMs = 2000;
            } else {
                // Fallback poll on /api/status + /api/kiln + /api/continuity/state
                FleetModels.FleetSnapshot pollSnap = FleetClient.fetchStatus(this);
                if (pollSnap != null) {
                    handleSnapshot(pollSnap);
                    syncContinuityAsync();
                    backoffMs = 15000;
                } else {
                    updateOngoing("Fleet offline — retrying…");
                    backoffMs = Math.min(30000, Math.max(5000, backoffMs * 2));
                }
            }

            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ignored) {
                break;
            }
        }
    }

    private void syncContinuityAsync() {
        if (!running.get()) return;
        if (!continuitySyncInFlight.compareAndSet(false, true)) return;
        final Context appCtx = getApplicationContext();
        FleetClient.runAsync(() -> {
            try {
                ContinuityClient.ContinuityState state = ContinuityClient.fetchState(appCtx);
                if (state != null) {
                    handleContinuityState(state);
                }
            } catch (Throwable t) {
                Log.d(TAG, "Continuity sync error: " + t.getMessage());
            } finally {
                continuitySyncInFlight.set(false);
            }
        });
    }

    private void handleContinuityState(ContinuityClient.ContinuityState state) {
        if (state == null) return;
        lastContinuitySyncMs = System.currentTimeMillis();
        ContinuityClient.updateCachedState(state);

        Intent broadcast = new Intent(ACTION_CONTINUITY_UPDATED);
        broadcast.setPackage(getPackageName());
        sendBroadcast(broadcast);

        processPendingReplies(state);
        processIncomingDrops(state);
    }

    private static boolean addBoundedFifo(LinkedHashSet<String> set, String id, int maxSize) {
        synchronized (set) {
            if (!set.add(id)) {
                return false;
            }
            while (set.size() > maxSize) {
                Iterator<String> it = set.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                } else {
                    break;
                }
            }
            return true;
        }
    }

    private void processPendingReplies(ContinuityClient.ContinuityState state) {
        if (state.pendingReplies == null || state.pendingReplies.isEmpty()) return;
        final Context appCtx = getApplicationContext();
        for (final ContinuityClient.PendingReply reply : state.pendingReplies) {
            if (reply == null) continue;
            if (!ContinuityClient.isLocalPhoneTarget(reply.deviceId)) continue;
            if (reply.replyId.isEmpty() || reply.notifKey.isEmpty() || reply.text.trim().isEmpty()) {
                continue;
            }
            if (!addBoundedFifo(handledReplyIds, reply.replyId, MAX_TRACKED_CONTINUITY_IDS)) {
                continue;
            }

            FleetClient.runAsync(() -> {
                try {
                    BadgeNotificationListener.NotifSummary ns =
                            BadgeNotificationListener.findNotificationByKey(reply.notifKey);
                    if (ns != null) {
                        boolean sent = BadgeNotificationListener.sendQuickReply(appCtx, ns, reply.text);
                        Log.i(TAG, "Continuity quick reply " + reply.replyId + " sent=" + sent);
                    } else {
                        Log.w(TAG, "Continuity quick reply " + reply.replyId + ": notification key not active");
                    }
                    ContinuityClient.ackReply(appCtx, reply.replyId);
                } catch (Throwable t) {
                    Log.w(TAG, "Continuity quick reply error: " + t.getMessage());
                }
            });
        }
    }

    private void processIncomingDrops(ContinuityClient.ContinuityState state) {
        if (state.drops == null || state.drops.isEmpty()) return;
        final Context appCtx = getApplicationContext();
        final String stateBaseUrl = state.baseUrl;
        for (final ContinuityClient.FileDrop drop : state.drops) {
            if (drop == null) continue;
            if (!ContinuityClient.isLocalPhoneTarget(drop.targetDevice)) continue;
            if (drop.dropId.isEmpty() || drop.downloadUrl.isEmpty()) continue;
            if (!addBoundedFifo(handledDropIds, drop.dropId, MAX_TRACKED_CONTINUITY_IDS)) {
                continue;
            }

            FleetClient.runAsync(() -> {
                try {
                    byte[] bytes = ContinuityClient.downloadDropBytes(
                            appCtx, stateBaseUrl, drop.downloadUrl);
                    if (bytes == null) {
                        recordDropRetryOrGiveUp(drop.dropId);
                        return;
                    }
                    String safeName = ContinuityClient.sanitizeFilename(drop.filename);
                    String resolvedMime = resolveDropMime(drop.mime, safeName);
                    Uri savedUri = saveDropToMediaStore(appCtx, safeName, resolvedMime, bytes);
                    if (savedUri == null) {
                        recordDropRetryOrGiveUp(drop.dropId);
                        return;
                    }
                    synchronized (dropFailureCounts) {
                        dropFailureCounts.remove(drop.dropId);
                    }
                    ContinuityClient.ackDrop(appCtx, drop.dropId);
                    NotificationHelper.postIncomingFileDrop(
                            appCtx, drop.fromDevice, safeName, resolvedMime, savedUri);
                } catch (Throwable t) {
                    Log.w(TAG, "Continuity incoming drop failed: " + t.getMessage());
                    recordDropRetryOrGiveUp(drop.dropId);
                }
            });
        }
    }

    private void recordDropRetryOrGiveUp(String dropId) {
        int next;
        synchronized (dropFailureCounts) {
            Integer prev = dropFailureCounts.get(dropId);
            next = (prev != null ? prev : 0) + 1;
            dropFailureCounts.put(dropId, next);
        }
        if (next < MAX_DROP_RETRY_ATTEMPTS) {
            synchronized (handledDropIds) {
                handledDropIds.remove(dropId);
            }
        }
    }

    private static String resolveDropMime(String rawMime, String filename) {
        String mime = rawMime != null ? rawMime.trim() : "";
        if (!mime.isEmpty() && !"application/octet-stream".equalsIgnoreCase(mime)) {
            return mime;
        }
        if (filename != null) {
            int dot = filename.lastIndexOf('.');
            if (dot > 0 && dot + 1 < filename.length()) {
                String ext = filename.substring(dot + 1).toLowerCase(Locale.US);
                String guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                if (guessed != null && !guessed.isEmpty()) {
                    return guessed;
                }
            }
        }
        return !mime.isEmpty() ? mime : "application/octet-stream";
    }

    private static Uri saveDropToMediaStore(
            Context ctx,
            String filename,
            String mime,
            byte[] data) {
        ContentResolver resolver = ctx.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RexDrops");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri uri = null;
        try {
            uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return null;
            try (OutputStream os = resolver.openOutputStream(uri)) {
                if (os == null) {
                    resolver.delete(uri, null, null);
                    return null;
                }
                os.write(data);
                os.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, done, null, null);
            return uri;
        } catch (Throwable t) {
            Log.w(TAG, "Failed saving RexDrop to MediaStore: " + t.getMessage());
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    private void handleSnapshot(FleetModels.FleetSnapshot snap) {
        if (snap == null) return;

        if (snap.theme != null) {
            FleetClient.applyRemoteThemeAndBroadcast(this, snap.theme);
        }

        updateOngoingLive(snap);

        Set<String> seenSessions = new HashSet<>();
        for (FleetModels.SessionInfo s : snap.sessions) {
            String key = s.uniqueKey();
            seenSessions.add(key);
            String prevState = lastSessionStates.get(key);
            lastSessionStates.put(key, s.status);

            if (s.needsAttention()) {
                boolean newlyAttention = prevState == null
                        || (!"blocked".equalsIgnoreCase(prevState) && !"error".equalsIgnoreCase(prevState));
                if (newlyAttention) {
                    NotificationHelper.postSessionAttention(this, s);
                }
            } else if ("blocked".equalsIgnoreCase(prevState) || "error".equalsIgnoreCase(prevState)) {
                NotificationHelper.cancel(this, NotificationHelper.sessionNotificationId(key));
            }
        }

        // Clear notifications for sessions that disappeared
        Set<String> removed = new HashSet<>();
        for (String oldKey : lastSessionStates.keySet()) {
            if (!seenSessions.contains(oldKey)) {
                removed.add(oldKey);
            }
        }
        for (String key : removed) {
            lastSessionStates.remove(key);
            NotificationHelper.cancel(this, NotificationHelper.sessionNotificationId(key));
        }

        // Kiln decisions
        Set<String> activeKilnIds = new HashSet<>();
        for (FleetModels.KilnDecision d : snap.kilnDecisions) {
            activeKilnIds.add(d.id);
            if (!notifiedKilnIds.contains(d.id)) {
                notifiedKilnIds.add(d.id);
                NotificationHelper.postKilnDecision(this, d);
            }
        }
        Set<String> resolvedKiln = new HashSet<>();
        for (String id : notifiedKilnIds) {
            if (!activeKilnIds.contains(id)) {
                resolvedKiln.add(id);
            }
        }
        for (String id : resolvedKiln) {
            notifiedKilnIds.remove(id);
            NotificationHelper.cancel(this, NotificationHelper.kilnNotificationId(id));
        }

        FleetWidgetProvider.updateAllWidgets(this, snap);
        FleetTileService.requestRefresh(this);

        Intent broadcast = new Intent(ACTION_BROADCAST_UPDATE);
        broadcast.setPackage(getPackageName());
        sendBroadcast(broadcast);

        if ((System.currentTimeMillis() - lastContinuitySyncMs) >= CONTINUITY_SYNC_INTERVAL_MS) {
            syncContinuityAsync();
        }
    }

    private void updateOngoingLive(FleetModels.FleetSnapshot snap) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            try {
                nm.notify(NotificationHelper.NOTIF_ID_SERVICE,
                        NotificationHelper.buildLiveUpdateNotification(this, snap));
            } catch (SecurityException ignored) {}
        }
    }

    private void updateOngoing(String subtitle) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            try {
                nm.notify(NotificationHelper.NOTIF_ID_SERVICE,
                        NotificationHelper.buildServiceNotification(this, subtitle));
            } catch (SecurityException ignored) {}
        }
    }

    @Override
    public void onDestroy() {
        running.set(false);
        sRunning = false;
        if (workerThread != null) {
            workerThread.interrupt();
        }
        super.onDestroy();
    }
}
