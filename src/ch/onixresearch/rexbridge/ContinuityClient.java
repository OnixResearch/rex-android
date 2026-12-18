package ch.onixresearch.rexbridge;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTP client and immutable models for the frozen Rex Continuity protocol (/api/continuity/*).
 * Tries the configured Wi-Fi LAN fast-path URL first (800ms connect timeout) before falling back
 * to Tailscale endpoints from FleetClient.
 */
public final class ContinuityClient {
    private static final String TAG = "RexContinuity";

    public static final String DEVICE_ID = "comet";
    public static final int MAX_DROP_BYTES = 16 * 1024 * 1024;

    private static final int MAX_CLIPBOARD_BYTES = 128 * 1024;
    private static final int MAX_MIRRORED_NOTIFS = 20;
    private static final int LAN_CONNECT_TIMEOUT_MS = 800;
    private static final int CONNECT_TIMEOUT_MS = 3500;
    private static final int READ_TIMEOUT_MS = 6500;
    private static final int DROP_READ_TIMEOUT_MS = 30000;
    private static final int MAX_JSON_BODY_BYTES = 1024 * 1024;
    private static final long PRESENCE_DEDUP_MS = 15_000L;

    private static final String DROP_FILE_PREFIX = "/api/continuity/drop/file?id=";
    private static final Pattern SAFE_DROP_ID = Pattern.compile("^[A-Za-z0-9._-]{1,128}$");

    private static final Pattern URL_STRIP_PATTERN =
            Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);
    private static final Pattern OTP_KEYWORD_PATTERN = Pattern.compile(
            "\\b(?:verification|verify|otp|one[- ]?time|passcode|pass[- ]?code|security|login|log[- ]?in|sign[- ]?in|2fa|mfa|auth(?:entication)?|confirmation|confirm|code)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern OTP_TOKEN_PATTERN = Pattern.compile(
            "(?<![A-Za-z0-9])(?:[Gg]-)?(\\d{3}[-\\s]\\d{3}|\\d{4,8})(?![A-Za-z0-9])");
    private static final Pattern PRECEDING_NON_OTP_WORD = Pattern.compile(
            "(?i)\\b(?:usd|eur|gbp|cad|aud|chf|jpy|order|ticket|invoice|case|issue|ref|pr|port|ext|tel|phone|call)\\s*#?\\s*$");
    private static final Pattern FOLLOWING_NON_OTP_UNIT = Pattern.compile(
            "(?i)^\\s*(?:usd|eur|gbp|cad|aud|chf|jpy|px|dp|sp|kb|mb|gb|tb|ms|sec|min|hr|hrs|am|pm)\\b");

    private static final ExecutorService CONTINUITY_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "rex-continuity");
        t.setDaemon(true);
        return t;
    });

    private static final ConcurrentHashMap<String, String> APP_LABEL_CACHE = new ConcurrentHashMap<>();
    private static final Object PRESENCE_LOCK = new Object();

    private static volatile ContinuityState sCachedState;
    private static String sLastPresenceSig = "";
    private static long sLastPresencePushMs = 0L;

    private ContinuityClient() {}

    // -------------------------------------------------------------------------
    // Immutable Models
    // -------------------------------------------------------------------------

    public static final class RemoteDevice {
        public final String deviceId;
        public final String deviceName;
        public final String platform;
        public final boolean active;
        public final String kind;
        public final String title;
        public final String subtitle;
        public final String url;
        public final String host;
        public final String sessionId;
        public final String packageName;
        public final long updatedMs;

        public RemoteDevice(
                String deviceId,
                String deviceName,
                String platform,
                boolean active,
                String kind,
                String title,
                String subtitle,
                String url,
                String host,
                String sessionId,
                String packageName,
                long updatedMs) {
            this.deviceId = safeStr(deviceId);
            this.deviceName = safeStr(deviceName);
            this.platform = safeStr(platform);
            this.active = active;
            this.kind = safeStr(kind);
            this.title = safeStr(title);
            this.subtitle = safeStr(subtitle);
            this.url = safeStr(url);
            this.host = safeStr(host);
            this.sessionId = safeStr(sessionId);
            this.packageName = safeStr(packageName);
            this.updatedMs = updatedMs;
        }

        public boolean isFresh(long maxAgeMs) {
            if (updatedMs <= 0L) return active;
            return (System.currentTimeMillis() - updatedMs) <= maxAgeMs;
        }

        public boolean isRemoteDesktop() {
            return !DEVICE_ID.equalsIgnoreCase(deviceId)
                    && !"android".equalsIgnoreCase(platform);
        }

        public boolean hasHandoffTarget() {
            boolean hasHttpUrl = url.startsWith("http://") || url.startsWith("https://");
            boolean hasSession = !sessionId.isEmpty();
            return hasHttpUrl || hasSession;
        }

        public String displayHost() {
            if (!host.isEmpty()) return host;
            if (!deviceName.isEmpty()) return deviceName;
            return deviceId;
        }

        public String displayTitle() {
            if (!title.isEmpty()) return title;
            if (!subtitle.isEmpty()) return subtitle;
            if (!url.isEmpty()) return url;
            return sessionId;
        }
    }

    public static final class ClipboardEntry {
        public final String id;
        public final String source;
        public final String mime;
        public final String text;
        public final String preview;
        public final boolean isOtp;
        public final long tsMs;

        public ClipboardEntry(
                String id,
                String source,
                String mime,
                String text,
                String preview,
                boolean isOtp,
                long tsMs) {
            this.id = safeStr(id);
            this.source = safeStr(source);
            this.mime = !safeStr(mime).isEmpty() ? safeStr(mime) : "text/plain";
            this.text = text != null ? text : "";
            String p = safeStr(preview);
            if (p.isEmpty() && !this.text.isEmpty()) {
                p = singleLinePreview(this.text, 96);
            }
            this.preview = p;
            this.isOtp = isOtp;
            this.tsMs = tsMs;
        }
    }

    public static final class PendingReply {
        public final String replyId;
        public final String deviceId;
        public final String notifKey;
        public final String text;
        public final long tsMs;

        public PendingReply(
                String replyId,
                String deviceId,
                String notifKey,
                String text,
                long tsMs) {
            this.replyId = safeStr(replyId);
            this.deviceId = safeStr(deviceId);
            this.notifKey = safeStr(notifKey);
            this.text = text != null ? text : "";
            this.tsMs = tsMs;
        }
    }

    public static final class FileDrop {
        public final String dropId;
        public final String fromDevice;
        public final String targetDevice;
        public final String filename;
        public final String mime;
        public final long sizeBytes;
        public final String savedPath;
        public final String downloadUrl;
        public final long tsMs;

        public FileDrop(
                String dropId,
                String fromDevice,
                String targetDevice,
                String filename,
                String mime,
                long sizeBytes,
                String savedPath,
                String downloadUrl,
                long tsMs) {
            this.dropId = safeStr(dropId);
            this.fromDevice = safeStr(fromDevice);
            this.targetDevice = safeStr(targetDevice);
            this.filename = safeStr(filename);
            this.mime = safeStr(mime);
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.savedPath = safeStr(savedPath);
            this.downloadUrl = safeStr(downloadUrl);
            this.tsMs = tsMs;
        }
    }

    public static final class ContinuityState {
        public final String baseUrl;
        public final long updatedMs;
        public final List<RemoteDevice> devices;
        public final List<ClipboardEntry> clipboardHistory;
        public final List<PendingReply> pendingReplies;
        public final List<FileDrop> drops;

        public ContinuityState(
                String baseUrl,
                long updatedMs,
                List<RemoteDevice> devices,
                List<ClipboardEntry> clipboardHistory,
                List<PendingReply> pendingReplies,
                List<FileDrop> drops) {
            this.baseUrl = safeStr(baseUrl);
            this.updatedMs = updatedMs;
            this.devices = devices != null
                    ? Collections.unmodifiableList(new ArrayList<>(devices))
                    : Collections.emptyList();
            this.clipboardHistory = clipboardHistory != null
                    ? Collections.unmodifiableList(new ArrayList<>(clipboardHistory))
                    : Collections.emptyList();
            this.pendingReplies = pendingReplies != null
                    ? Collections.unmodifiableList(new ArrayList<>(pendingReplies))
                    : Collections.emptyList();
            this.drops = drops != null
                    ? Collections.unmodifiableList(new ArrayList<>(drops))
                    : Collections.emptyList();
        }

        public RemoteDevice freshestRemoteHandoff(long maxAgeMs) {
            RemoteDevice best = null;
            for (RemoteDevice d : devices) {
                if (d == null || !d.active || !d.isRemoteDesktop() || !d.hasHandoffTarget()) {
                    continue;
                }
                if (!d.isFresh(maxAgeMs)) continue;
                if (best == null || d.updatedMs > best.updatedMs) {
                    best = d;
                }
            }
            return best;
        }
    }

    // -------------------------------------------------------------------------
    // Cached State
    // -------------------------------------------------------------------------

    public static ContinuityState getCachedState() {
        return sCachedState;
    }

    public static void updateCachedState(ContinuityState s) {
        if (s != null) {
            sCachedState = s;
        }
    }

    // -------------------------------------------------------------------------
    // Fetch & Parse
    // -------------------------------------------------------------------------

    public static ContinuityState fetchState(Context ctx) {
        if (ctx == null) return null;
        String lanUrl = getActiveLanFastUrl(ctx);
        for (String base : buildCandidateUrls(ctx, lanUrl)) {
            int connectMs = base.equals(lanUrl) ? LAN_CONNECT_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
            FleetModels.ActionResult res = httpOnce(
                    base, "GET", "/api/continuity/state", null, null, connectMs, READ_TIMEOUT_MS);
            if (res.httpCode >= 200 && res.httpCode < 300 && res.json != null) {
                ContinuityState state = parseStateJson(res.json, base);
                if (state != null) {
                    updateCachedState(state);
                    BridgePrefs.setActiveUrl(ctx, base);
                    return state;
                }
            }
        }
        return null;
    }

    public static ContinuityState parseStateJson(JSONObject json, String baseUrl) {
        if (json == null) return null;
        try {
            long updatedMs = json.optLong("updated_ms", System.currentTimeMillis());

            List<RemoteDevice> devices = new ArrayList<>();
            Object devObj = json.opt("devices");
            if (devObj instanceof JSONArray) {
                JSONArray arr = (JSONArray) devObj;
                for (int i = 0; i < arr.length(); i++) {
                    RemoteDevice d = parseDevice(arr.optJSONObject(i), null);
                    if (d != null) devices.add(d);
                }
            } else if (devObj instanceof JSONObject) {
                JSONObject map = (JSONObject) devObj;
                Iterator<String> keys = map.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    RemoteDevice d = parseDevice(map.optJSONObject(k), k);
                    if (d != null) devices.add(d);
                }
            }

            List<ClipboardEntry> clipboard = new ArrayList<>();
            JSONArray clipArr = json.optJSONArray("clipboard_history");
            if (clipArr == null) {
                clipArr = json.optJSONArray("history");
            }
            if (clipArr != null) {
                for (int i = 0; i < clipArr.length(); i++) {
                    JSONObject c = clipArr.optJSONObject(i);
                    if (c == null) continue;
                    String text = c.optString("text", "");
                    if (text.isEmpty()) continue;
                    String id = optStr(c, "id");
                    String source = optStr(c, "source", "device_id");
                    String mime = optStr(c, "mime");
                    String preview = optStr(c, "preview");
                    boolean isOtp = c.optBoolean("is_otp", c.optBoolean("isOtp", false));
                    long tsMs = c.optLong("ts_ms", 0L);
                    clipboard.add(new ClipboardEntry(id, source, mime, text, preview, isOtp, tsMs));
                }
            }

            List<PendingReply> replies = new ArrayList<>();
            JSONArray replyArr = json.optJSONArray("pending_replies");
            if (replyArr != null) {
                for (int i = 0; i < replyArr.length(); i++) {
                    JSONObject r = replyArr.optJSONObject(i);
                    if (r == null) continue;
                    String replyId = optStr(r, "reply_id", "id");
                    String deviceId = optStr(r, "device_id");
                    String notifKey = optStr(r, "notif_key", "key");
                    String text = r.optString("text", "");
                    long tsMs = r.optLong("ts_ms", 0L);
                    if (!replyId.isEmpty() && !notifKey.isEmpty() && !text.trim().isEmpty()) {
                        replies.add(new PendingReply(replyId, deviceId, notifKey, text, tsMs));
                    }
                }
            }

            List<FileDrop> drops = new ArrayList<>();
            JSONArray dropArr = json.optJSONArray("drops");
            if (dropArr != null) {
                for (int i = 0; i < dropArr.length(); i++) {
                    JSONObject d = dropArr.optJSONObject(i);
                    if (d == null) continue;
                    String dropId = optStr(d, "drop_id", "id");
                    String fromDevice = optStr(d, "from_device");
                    String targetDevice = optStr(d, "target_device");
                    String filename = optStr(d, "filename");
                    String mime = optStr(d, "mime");
                    long sizeBytes = d.optLong("size_bytes", 0L);
                    String savedPath = optStr(d, "saved_path");
                    String downloadUrl = optStr(d, "download_url");
                    long tsMs = d.optLong("ts_ms", 0L);
                    if (!dropId.isEmpty()) {
                        drops.add(new FileDrop(
                                dropId, fromDevice, targetDevice, filename,
                                mime, sizeBytes, savedPath, downloadUrl, tsMs));
                    }
                }
            }

            return new ContinuityState(baseUrl, updatedMs, devices, clipboard, replies, drops);
        } catch (Exception e) {
            Log.w(TAG, "Failed parsing continuity state: " + e.getMessage());
            return null;
        }
    }

    private static RemoteDevice parseDevice(JSONObject obj, String fallbackId) {
        if (obj == null) return null;
        String deviceId = optStr(obj, "device_id", "id");
        if (deviceId.isEmpty() && fallbackId != null) {
            deviceId = fallbackId.trim();
        }
        if (deviceId.isEmpty()) return null;
        String deviceName = optStr(obj, "device_name", "name");
        String platform = optStr(obj, "platform");
        boolean active = obj.optBoolean("active", true);
        String kind = optStr(obj, "kind");
        String title = optStr(obj, "title");
        String subtitle = optStr(obj, "subtitle");
        String url = optStr(obj, "url");
        String host = optStr(obj, "host");
        String sessionId = optStr(obj, "session_id");
        String packageName = optStr(obj, "package_name");
        long updatedMs = obj.optLong("updated_ms", 0L);
        return new RemoteDevice(
                deviceId, deviceName, platform, active, kind,
                title, subtitle, url, host, sessionId, packageName, updatedMs);
    }

    // -------------------------------------------------------------------------
    // Presence, Clipboard, Notifications, Replies, Drops
    // -------------------------------------------------------------------------

    public static void pushPresenceAsync(
            Context ctx,
            String kind,
            String title,
            String subtitle,
            String url,
            String host,
            String sessionId,
            String pkg) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        final String cleanKind = clampStr(kind, 32);
        final String cleanTitle = clampStr(title, 200);
        final String cleanSubtitle = clampStr(subtitle, 200);
        final String cleanUrl = clampStr(url, 2048);
        final String cleanHost = clampStr(host, 128);
        final String cleanSessionId = clampStr(sessionId, 128);
        final String cleanPkg = clampStr(pkg, 160);

        final String sig = cleanKind + "|" + cleanTitle + "|" + cleanSubtitle + "|"
                + cleanUrl + "|" + cleanHost + "|" + cleanSessionId + "|" + cleanPkg;
        final long now = System.currentTimeMillis();
        synchronized (PRESENCE_LOCK) {
            if (sig.equals(sLastPresenceSig) && (now - sLastPresencePushMs) < PRESENCE_DEDUP_MS) {
                return;
            }
            sLastPresenceSig = sig;
            sLastPresencePushMs = now;
        }

        CONTINUITY_EXECUTOR.execute(() -> {
            try {
                JSONObject obj = new JSONObject();
                obj.put("device_id", DEVICE_ID);
                obj.put("device_name", BridgePrefs.getContinuityDeviceName(appCtx));
                obj.put("platform", "android");
                obj.put("active", true);
                obj.put("kind", cleanKind);
                obj.put("title", cleanTitle);
                if (!cleanSubtitle.isEmpty()) obj.put("subtitle", cleanSubtitle);
                if (!cleanUrl.isEmpty()) obj.put("url", cleanUrl);
                if (!cleanHost.isEmpty()) obj.put("host", cleanHost);
                if (!cleanSessionId.isEmpty()) obj.put("session_id", cleanSessionId);
                if (!cleanPkg.isEmpty()) obj.put("package_name", cleanPkg);
                obj.put("updated_ms", System.currentTimeMillis());

                FleetModels.ActionResult res = postJson(appCtx, "/api/continuity/presence", obj, READ_TIMEOUT_MS);
                if (!res.ok) {
                    synchronized (PRESENCE_LOCK) {
                        if (sig.equals(sLastPresenceSig)) {
                            sLastPresenceSig = "";
                            sLastPresencePushMs = 0L;
                        }
                    }
                }
            } catch (Exception e) {
                Log.d(TAG, "Presence push error: " + e.getMessage());
            }
        });
    }

    public static boolean pushClipboard(Context ctx, String text, boolean isOtp) {
        if (ctx == null || text == null || text.isEmpty()) return false;
        String payloadText = truncateUtf8(text, MAX_CLIPBOARD_BYTES);
        if (payloadText.isEmpty()) return false;
        try {
            JSONObject obj = new JSONObject();
            obj.put("source", DEVICE_ID);
            obj.put("device_id", DEVICE_ID);
            obj.put("mime", "text/plain");
            obj.put("text", payloadText);
            obj.put("is_otp", isOtp);
            FleetModels.ActionResult res = postJson(
                    ctx.getApplicationContext(), "/api/continuity/clipboard", obj, READ_TIMEOUT_MS);
            return res.ok;
        } catch (Exception e) {
            Log.d(TAG, "Clipboard push error: " + e.getMessage());
            return false;
        }
    }

    public static FleetModels.ActionResult pushClipboardToHost(
            Context ctx,
            String targetHost,
            String text,
            String mime,
            String kind) {
        if (ctx == null) {
            return new FleetModels.ActionResult(false, 0, "No context", null);
        }
        if (text == null || text.isEmpty()) {
            return new FleetModels.ActionResult(false, 400, "Empty clipboard text", null);
        }
        String payloadText = truncateUtf8(text, MAX_CLIPBOARD_BYTES);
        if (payloadText.isEmpty()) {
            return new FleetModels.ActionResult(false, 400, "Empty clipboard text", null);
        }
        Context appCtx = ctx.getApplicationContext();
        List<String> candidates = candidateUrlsForTargetHost(appCtx, targetHost);
        if (candidates.isEmpty()) {
            String hostLabel = safeStr(targetHost);
            return new FleetModels.ActionResult(
                    false, 0, "No reachable endpoint for " + (hostLabel.isEmpty() ? "target" : hostLabel), null);
        }
        try {
            String cleanMime = safeStr(mime);
            if (cleanMime.isEmpty()) cleanMime = "text/plain";
            String cleanKind = safeStr(kind);
            JSONObject obj = new JSONObject();
            obj.put("source", DEVICE_ID);
            obj.put("device_id", DEVICE_ID);
            obj.put("mime", cleanMime);
            obj.put("text", payloadText);
            obj.put("is_otp", "otp".equalsIgnoreCase(cleanKind));
            if (!cleanKind.isEmpty()) {
                obj.put("kind", cleanKind);
            }
            byte[] payload = obj.toString().getBytes(StandardCharsets.UTF_8);
            return postPayloadToCandidates(
                    appCtx, candidates, "/api/continuity/clipboard", payload, READ_TIMEOUT_MS, false);
        } catch (Exception e) {
            return new FleetModels.ActionResult(
                    false, 0, e.getMessage() != null ? e.getMessage() : "clipboard push failed", null);
        }
    }

    public static void clearMirroredNotificationsAsync(Context ctx) {
        pushNotificationsAsync(ctx, Collections.emptyList());
    }

    public static void pushNotificationsAsync(
            Context ctx,
            List<BadgeNotificationListener.NotifSummary> notifs) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        final List<BadgeNotificationListener.NotifSummary> snapshot =
                notifs != null ? new ArrayList<>(notifs) : Collections.emptyList();

        CONTINUITY_EXECUTOR.execute(() -> {
            try {
                boolean forwardOtp = BridgePrefs.isAutoOtpForwardEnabled(appCtx);
                List<BadgeNotificationListener.NotifSummary> sorted = new ArrayList<>(snapshot);
                sorted.sort(Comparator.comparingLong((BadgeNotificationListener.NotifSummary n) -> n.postTimeMs)
                        .reversed());

                JSONArray arr = new JSONArray();
                int count = Math.min(MAX_MIRRORED_NOTIFS, sorted.size());
                for (int i = 0; i < count; i++) {
                    BadgeNotificationListener.NotifSummary ns = sorted.get(i);
                    if (ns == null || ns.key.isEmpty()) continue;

                    String appLabel = resolveAppLabel(appCtx, ns.packageName);
                    String title = clampStr(ns.title, 200);
                    String text = clampStr(ns.text, 600);
                    String otp = forwardOtp ? extractOtpCode(ns.title, ns.text) : null;
                    boolean canReply = ns.replyAction != null
                            && ns.replyAction.actionIntent != null
                            && ns.replyRemoteInput != null;

                    JSONObject item = new JSONObject();
                    item.put("key", clampStr(ns.key, 256));
                    item.put("device_id", DEVICE_ID);
                    item.put("package_name", clampStr(ns.packageName, 160));
                    item.put("app_label", clampStr(appLabel, 80));
                    item.put("title", title);
                    item.put("text", text);
                    if (otp != null && !otp.isEmpty()) {
                        item.put("otp_code", otp);
                    }
                    item.put("can_reply", canReply);
                    item.put("ts_ms", ns.postTimeMs);
                    arr.put(item);
                }

                JSONObject body = new JSONObject();
                body.put("device_id", DEVICE_ID);
                body.put("notifications", arr);
                postJson(appCtx, "/api/continuity/notifications", body, READ_TIMEOUT_MS);
            } catch (Exception e) {
                Log.d(TAG, "Notification mirror push error: " + e.getMessage());
            }
        });
    }

    public static boolean ackReply(Context ctx, String replyId) {
        if (ctx == null || replyId == null || replyId.trim().isEmpty()) return false;
        try {
            JSONObject obj = new JSONObject();
            obj.put("reply_id", replyId.trim());
            obj.put("device_id", DEVICE_ID);
            FleetModels.ActionResult res = postJson(
                    ctx.getApplicationContext(), "/api/continuity/notif-reply-ack", obj, READ_TIMEOUT_MS);
            return res.ok;
        } catch (Exception e) {
            return false;
        }
    }

    public static FleetModels.ActionResult dropFileToHost(
            Context ctx,
            String targetDevice,
            String filename,
            String mime,
            byte[] data) {
        if (ctx == null) {
            return new FleetModels.ActionResult(false, 0, "No context", null);
        }
        if (data == null || data.length == 0) {
            return new FleetModels.ActionResult(false, 400, "Empty file", null);
        }
        if (data.length > MAX_DROP_BYTES) {
            return new FleetModels.ActionResult(false, 413, "File exceeds 16 MiB limit", null);
        }
        Context appCtx = ctx.getApplicationContext();
        String target = safeStr(targetDevice);
        if (target.isEmpty()) target = "workstation";
        List<String> candidates = candidateUrlsForTargetHost(appCtx, target);
        if (candidates.isEmpty()) {
            return new FleetModels.ActionResult(
                    false, 0, "No reachable endpoint for " + target, null);
        }
        try {
            String cleanName = sanitizeFilename(filename);
            String cleanMime = safeStr(mime);
            if (cleanMime.isEmpty()) cleanMime = "application/octet-stream";

            // Build JSON directly so base64 '/' chars are not escaped to '\/' by org.json.JSONObject,
            // keeping worst-case 16 MiB payloads strictly under port_mesh.rs's 23 MiB body limit.
            String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
            StringBuilder sb = new StringBuilder(b64.length() + 256);
            sb.append("{\"from_device\":").append(JSONObject.quote(DEVICE_ID))
                    .append(",\"target_device\":").append(JSONObject.quote(target))
                    .append(",\"filename\":").append(JSONObject.quote(cleanName))
                    .append(",\"mime\":").append(JSONObject.quote(cleanMime))
                    .append(",\"data_base64\":\"").append(b64).append("\"}");
            byte[] payload = sb.toString().getBytes(StandardCharsets.UTF_8);

            return postPayloadToCandidates(
                    appCtx, candidates, "/api/continuity/drop", payload, DROP_READ_TIMEOUT_MS, false);
        } catch (Throwable e) {
            return new FleetModels.ActionResult(
                    false, 0, e.getMessage() != null ? e.getMessage() : "drop failed", null);
        }
    }

    public static byte[] downloadDropBytes(Context ctx, String baseUrl, String downloadUrl) {
        if (ctx == null || downloadUrl == null) return null;
        String cleanPath = downloadUrl.trim();
        if (!isValidDropDownloadPath(cleanPath)) {
            Log.w(TAG, "Rejected invalid drop download path: " + cleanPath);
            return null;
        }

        String lanUrl = getActiveLanFastUrl(ctx);
        String configuredLanUrl = BridgePrefs.getLanFastUrl(ctx);
        List<String> bases = new ArrayList<>();
        String cleanBase = normalizeHttpBase(baseUrl);
        if (!cleanBase.isEmpty()) {
            bases.add(cleanBase);
        }
        for (String candidate : buildCandidateUrls(ctx, lanUrl)) {
            if (!bases.contains(candidate)) {
                bases.add(candidate);
            }
        }

        for (String base : bases) {
            boolean isLanCandidate = (!lanUrl.isEmpty() && base.equals(lanUrl))
                    || (!configuredLanUrl.isEmpty() && base.equals(configuredLanUrl));
            int connectMs = isLanCandidate ? LAN_CONNECT_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
            HttpURLConnection conn = null;
            try {
                URL url = URI.create(base + cleanPath).toURL();
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(connectMs);
                conn.setReadTimeout(DROP_READ_TIMEOUT_MS);
                conn.setUseCaches(false);
                conn.setRequestProperty("X-Rex-Client", "rex-bridge");

                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    if (code >= 400 && code < 500) {
                        if (isLanCandidate && (code == 403 || code == 404)) {
                            continue;
                        }
                        return null;
                    }
                    continue;
                }

                long contentLength = conn.getContentLengthLong();
                if (contentLength > MAX_DROP_BYTES) {
                    Log.w(TAG, "Drop file exceeds 16 MiB Content-Length: " + contentLength);
                    return null;
                }

                int initialCap = (contentLength > 0 && contentLength <= MAX_DROP_BYTES)
                        ? (int) contentLength
                        : 8192;
                ByteArrayOutputStream out = new ByteArrayOutputStream(initialCap);
                try (InputStream is = conn.getInputStream()) {
                    byte[] buf = new byte[8192];
                    int total = 0;
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_DROP_BYTES) {
                            Log.w(TAG, "Drop stream exceeded 16 MiB cap");
                            return null;
                        }
                        out.write(buf, 0, n);
                    }
                }
                return out.toByteArray();
            } catch (Exception e) {
                Log.d(TAG, "Drop download failed on " + base + ": " + e.getMessage());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    public static boolean ackDrop(Context ctx, String dropId) {
        if (ctx == null || dropId == null || dropId.trim().isEmpty()) return false;
        try {
            JSONObject obj = new JSONObject();
            obj.put("drop_id", dropId.trim());
            obj.put("device_id", DEVICE_ID);
            FleetModels.ActionResult res = postJson(
                    ctx.getApplicationContext(), "/api/continuity/drop-ack", obj, READ_TIMEOUT_MS);
            return res.ok;
        } catch (Exception e) {
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // High-Precision 2FA OTP Detector
    // -------------------------------------------------------------------------

    public static String extractOtpCode(String title, String text) {
        String combined = ((title != null ? title : "") + " " + (text != null ? text : "")).trim();
        if (combined.isEmpty()) return null;

        String cleaned = URL_STRIP_PATTERN.matcher(combined).replaceAll(" ");

        List<int[]> keywordSpans = new ArrayList<>();
        Matcher kwMatcher = OTP_KEYWORD_PATTERN.matcher(cleaned);
        while (kwMatcher.find()) {
            keywordSpans.add(new int[] { kwMatcher.start(), kwMatcher.end() });
        }
        if (keywordSpans.isEmpty()) {
            return null;
        }

        String bestCode = null;
        int bestDist = Integer.MAX_VALUE;
        boolean bestIsSix = false;

        int len = cleaned.length();
        Matcher tokMatcher = OTP_TOKEN_PATTERN.matcher(cleaned);
        while (tokMatcher.find()) {
            int matchStart = tokMatcher.start();
            int matchEnd = tokMatcher.end();
            String rawGroup = tokMatcher.group(1);
            if (rawGroup == null) continue;

            // Reject currency symbols, decimal fragments, hash refs, and phone-number segments
            if (matchStart > 0) {
                char prev = cleaned.charAt(matchStart - 1);
                if (prev == '$' || prev == '€' || prev == '£' || prev == '¥'
                        || prev == '#' || prev == '.' || prev == '+' || prev == '/') {
                    continue;
                }
                if (prev == ':' && matchStart >= 2 && Character.isDigit(cleaned.charAt(matchStart - 2))) {
                    continue;
                }
                if (prev == '-' && matchStart >= 2 && Character.isDigit(cleaned.charAt(matchStart - 2))) {
                    continue;
                }
                // Check short prefix context for currency / order / phone words
                int prefixStart = Math.max(0, matchStart - 16);
                String prefix = cleaned.substring(prefixStart, matchStart);
                if (PRECEDING_NON_OTP_WORD.matcher(prefix).find()) {
                    continue;
                }
            }

            if (matchEnd < len) {
                char next = cleaned.charAt(matchEnd);
                if (next == '%' || next == '/') {
                    continue;
                }
                if (next == '.' && matchEnd + 1 < len && Character.isDigit(cleaned.charAt(matchEnd + 1))) {
                    continue;
                }
                if (next == ':' && matchEnd + 1 < len && Character.isDigit(cleaned.charAt(matchEnd + 1))) {
                    continue;
                }
                if (next == '-' && matchEnd + 1 < len && Character.isDigit(cleaned.charAt(matchEnd + 1))) {
                    continue;
                }
                int suffixEnd = Math.min(len, matchEnd + 10);
                String suffix = cleaned.substring(matchEnd, suffixEnd);
                if (FOLLOWING_NON_OTP_UNIT.matcher(suffix).find()) {
                    continue;
                }
            }

            String digits = rawGroup.replace("-", "").replace(" ", "");
            int digitLen = digits.length();
            if (digitLen < 4 || digitLen > 8) {
                continue;
            }

            if (digitLen == 4) {
                try {
                    int yearVal = Integer.parseInt(digits);
                    if (yearVal >= 2020 && yearVal <= 2039) {
                        continue;
                    }
                } catch (NumberFormatException ignored) {
                    continue;
                }
            }

            int dist = minDistanceToKeyword(matchStart, matchEnd, keywordSpans);
            if (dist > 64) {
                continue;
            }

            boolean isSix = (digitLen == 6);
            boolean better = (bestCode == null)
                    || (isSix && !bestIsSix && dist <= 32)
                    || (isSix == bestIsSix && dist < bestDist)
                    || (!bestIsSix && dist < bestDist);
            if (better) {
                bestCode = digits;
                bestDist = dist;
                bestIsSix = isSix;
            }
        }

        return bestCode;
    }

    private static int minDistanceToKeyword(int start, int end, List<int[]> spans) {
        int best = Integer.MAX_VALUE;
        for (int[] span : spans) {
            int d;
            if (start >= span[1]) {
                d = start - span[1];
            } else if (span[0] >= end) {
                d = span[0] - end;
            } else {
                d = 0;
            }
            if (d < best) best = d;
        }
        return best;
    }

    // -------------------------------------------------------------------------
    // HTTP & Candidate URL Helpers
    // -------------------------------------------------------------------------

    private static boolean isWifiActive(Context ctx) {
        if (ctx == null) return false;
        try {
            ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
            if (cm == null) return false;
            Network active = cm.getActiveNetwork();
            if (active == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(active);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String getActiveLanFastUrl(Context ctx) {
        if (ctx == null || !isWifiActive(ctx)) return "";
        return BridgePrefs.getLanFastUrl(ctx);
    }

    public static List<String> candidateUrlsForTargetHost(Context ctx, String targetHost) {
        if (ctx == null) return Collections.emptyList();
        String lanUrl = getActiveLanFastUrl(ctx);
        String norm = targetHost != null ? targetHost.trim().toLowerCase(Locale.US) : "";
        if (norm.endsWith(".local")) {
            norm = norm.substring(0, norm.length() - ".local".length());
        }
        if (norm.isEmpty() || "any".equals(norm)) {
            return buildCandidateUrls(ctx, lanUrl);
        }
        List<String> explicit = resolveTargetHostCandidates(
                norm,
                lanUrl,
                BridgePrefs.getActiveUrl(ctx),
                BridgePrefs.getPrimaryUrl(ctx),
                BridgePrefs.getFallbackUrl(ctx));
        if (!explicit.isEmpty()) {
            return explicit;
        }

        // Other explicit host targets: only match endpoints belonging to that host; never misroute.
        Set<String> ordered = new LinkedHashSet<>();
        for (String candidate : buildCandidateUrls(ctx, lanUrl)) {
            String h = extractHostLower(candidate);
            if (h.equals(norm) || h.startsWith(norm + ".") || h.startsWith(norm + "-")) {
                ordered.add(candidate);
            }
        }
        return new ArrayList<>(ordered);
    }

    public static List<String> resolveTargetHostCandidates(
            String targetHost,
            String lanUrl,
            String activeUrl,
            String primaryUrl,
            String fallbackUrl) {
        String norm = targetHost != null ? targetHost.trim().toLowerCase(Locale.US) : "";
        if (norm.endsWith(".local")) {
            norm = norm.substring(0, norm.length() - ".local".length());
        }
        String cleanLan = normalizeHttpBase(lanUrl);
        String cleanActive = normalizeHttpBase(activeUrl);
        String cleanPrimary = normalizeHttpBase(primaryUrl);
        String cleanFallback = normalizeHttpBase(fallbackUrl);

        Set<String> ordered = new LinkedHashSet<>();
        if ("node3".equals(norm) || "node3-1".equals(norm) || "a3".equals(norm)) {
            if (!cleanLan.isEmpty() && extractHostLower(cleanLan).startsWith("node3")) {
                ordered.add(cleanLan);
            }
            if (!cleanActive.isEmpty() && extractHostLower(cleanActive).startsWith("node3")) {
                ordered.add(cleanActive);
            }
            if (!cleanFallback.isEmpty() && extractHostLower(cleanFallback).startsWith("node3")) {
                ordered.add(cleanFallback);
            }
            if (!cleanPrimary.isEmpty() && extractHostLower(cleanPrimary).startsWith("node3")) {
                ordered.add(cleanPrimary);
            }
            ordered.add(BridgePrefs.DEFAULT_FALLBACK_URL);
            return new ArrayList<>(ordered);
        }

        if ("workstation".equals(norm) || "desktop".equals(norm)
                || "bd".equals(norm) || "local".equals(norm)) {
            if (!cleanLan.isEmpty() && isBrittonDesktopHost(extractHostLower(cleanLan))) {
                ordered.add(cleanLan);
            }
            if (!cleanActive.isEmpty() && isBrittonDesktopHost(extractHostLower(cleanActive))) {
                ordered.add(cleanActive);
            }
            if (!cleanPrimary.isEmpty() && !extractHostLower(cleanPrimary).startsWith("node3")) {
                ordered.add(cleanPrimary);
            }
            if (!cleanFallback.isEmpty() && isBrittonDesktopHost(extractHostLower(cleanFallback))) {
                ordered.add(cleanFallback);
            }
            ordered.add(BridgePrefs.DEFAULT_PRIMARY_URL);
            return new ArrayList<>(ordered);
        }

        return Collections.emptyList();
    }

    private static boolean isBrittonDesktopHost(String hostLower) {
        return hostLower.startsWith("workstation")
                || "127.0.0.1".equals(hostLower)
                || "localhost".equals(hostLower);
    }

    static String extractHostLower(String baseUrl) {
        if (baseUrl == null || baseUrl.isEmpty()) return "";
        try {
            String host = URI.create(baseUrl).getHost();
            return host != null ? host.toLowerCase(Locale.US) : "";
        } catch (Exception ignored) {
            return "";
        }
    }

    private static List<String> buildCandidateUrls(Context ctx, String activeLanUrl) {
        Set<String> ordered = new LinkedHashSet<>();
        if (activeLanUrl != null && !activeLanUrl.isEmpty()) {
            ordered.add(activeLanUrl);
        }
        for (String u : FleetClient.candidateUrls(ctx)) {
            if (u != null && !u.trim().isEmpty()) {
                ordered.add(u.trim());
            }
        }
        return new ArrayList<>(ordered);
    }

    private static FleetModels.ActionResult postJson(
            Context ctx,
            String path,
            JSONObject body,
            int readTimeoutMs) {
        byte[] payload = (body != null ? body.toString() : "{}").getBytes(StandardCharsets.UTF_8);
        String lanUrl = getActiveLanFastUrl(ctx);
        return postPayloadToCandidates(
                ctx, buildCandidateUrls(ctx, lanUrl), path, payload, readTimeoutMs, true);
    }

    private static FleetModels.ActionResult postPayloadToCandidates(
            Context ctx,
            List<String> candidates,
            String path,
            byte[] payload,
            int readTimeoutMs,
            boolean updateActiveUrl) {
        String lanUrl = getActiveLanFastUrl(ctx);
        String configuredLanUrl = BridgePrefs.getLanFastUrl(ctx);
        FleetModels.ActionResult last = new FleetModels.ActionResult(false, 0, "offline", null);
        for (String base : candidates) {
            boolean isLanCandidate = (!lanUrl.isEmpty() && base.equals(lanUrl))
                    || (!configuredLanUrl.isEmpty() && base.equals(configuredLanUrl));
            int connectMs = isLanCandidate ? LAN_CONNECT_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
            FleetModels.ActionResult res = httpOnce(
                    base, "POST", path, "application/json; charset=utf-8",
                    payload, connectMs, readTimeoutMs);
            if (res.httpCode > 0 && res.httpCode < 500) {
                if (isLanCandidate && (res.httpCode == 403 || res.httpCode == 404)) {
                    last = res;
                    continue;
                }
                if (updateActiveUrl) {
                    BridgePrefs.setActiveUrl(ctx, base);
                }
                return res;
            }
            last = res;
        }
        return last;
    }

    private static FleetModels.ActionResult httpOnce(
            String baseUrl,
            String method,
            String path,
            String contentType,
            byte[] bodyBytes,
            int connectTimeoutMs,
            int readTimeoutMs) {
        HttpURLConnection conn = null;
        try {
            String cleanBase = baseUrl != null ? baseUrl.trim() : "";
            while (cleanBase.endsWith("/")) {
                cleanBase = cleanBase.substring(0, cleanBase.length() - 1);
            }
            URL url = URI.create(cleanBase + path).toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod(method);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("X-Rex-Client", "rex-bridge");
            if ("POST".equals(method)) {
                conn.setRequestProperty("X-Rex-Cockpit", "1");
                conn.setRequestProperty("Origin", cleanBase);
                if (contentType != null) {
                    conn.setRequestProperty("Content-Type", contentType);
                }
                conn.setDoOutput(true);
                byte[] payload = bodyBytes != null
                        ? bodyBytes
                        : "{}".getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(payload.length);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                    os.flush();
                }
            }

            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 400)
                    ? conn.getInputStream()
                    : conn.getErrorStream();
            String resp = readBoundedText(stream);
            JSONObject parsed = null;
            try {
                if (!resp.trim().isEmpty()) {
                    parsed = new JSONObject(resp);
                }
            } catch (Exception ignored) {}

            boolean ok = code >= 200 && code < 300;
            if (ok && parsed != null && parsed.has("ok")) {
                ok = parsed.optBoolean("ok", true);
            }
            String msg = "";
            if (parsed != null) {
                msg = parsed.optString("error",
                        parsed.optString("message", parsed.optString("text", "")));
            }
            if (msg.isEmpty()) {
                if (ok) {
                    msg = "OK";
                } else {
                    String hostTag = extractHostLower(cleanBase);
                    if (code == 404) {
                        msg = hostTag.isEmpty()
                                ? "HTTP 404 (endpoint missing)"
                                : ("HTTP 404 (Continuity API missing on " + hostTag + ")");
                    } else if (code == 403) {
                        msg = hostTag.isEmpty()
                                ? "HTTP 403 (auth rejected)"
                                : ("HTTP 403 (auth rejected by " + hostTag + ")");
                    } else {
                        msg = "HTTP " + code;
                    }
                }
            }
            return new FleetModels.ActionResult(ok, code, msg, parsed);
        } catch (Exception e) {
            return new FleetModels.ActionResult(
                    false, 0, e.getMessage() != null ? e.getMessage() : "network error", null);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readBoundedText(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = is.read(buf)) != -1) {
            total += n;
            if (total > MAX_JSON_BODY_BYTES) break;
            out.write(buf, 0, n);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    // -------------------------------------------------------------------------
    // App Label & Sanitization Helpers
    // -------------------------------------------------------------------------

    private static String resolveAppLabel(Context ctx, String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return "App";
        String cached = APP_LABEL_CACHE.get(packageName);
        if (cached != null) return cached;
        String resolved = packageName;
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm != null) {
                ApplicationInfo ai = getApplicationInfoCompat(pm, packageName);
                CharSequence label = pm.getApplicationLabel(ai);
                if (label != null && !label.toString().trim().isEmpty()) {
                    resolved = label.toString().trim();
                }
            }
        } catch (Throwable ignored) {}
        if (APP_LABEL_CACHE.size() > 256) {
            APP_LABEL_CACHE.clear();
        }
        APP_LABEL_CACHE.put(packageName, resolved);
        return resolved;
    }

    @SuppressWarnings("deprecation")
    private static ApplicationInfo getApplicationInfoCompat(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= 33) {
            return pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0));
        }
        return pm.getApplicationInfo(pkg, 0);
    }

    static boolean isValidDropDownloadPath(String path) {
        if (path == null || !path.startsWith(DROP_FILE_PREFIX)) return false;
        if (path.contains("://") || path.contains("..") || path.contains("\\")
                || path.contains("\r") || path.contains("\n") || path.contains("@")
                || path.contains("#")) {
            return false;
        }
        String id = path.substring(DROP_FILE_PREFIX.length());
        return SAFE_DROP_ID.matcher(id).matches();
    }

    static String sanitizeFilename(String raw) {
        if (raw == null) return "drop.bin";
        StringBuilder sb = new StringBuilder();
        String trimmed = raw.trim();
        for (int i = 0; i < trimmed.length() && sb.length() < 120; i++) {
            char c = trimmed.charAt(i);
            if (c == '/' || c == '\\' || c < 0x20 || c == 0x7f) {
                sb.append('_');
            } else {
                sb.append(c);
            }
        }
        String out = sb.toString();
        while (out.contains("..")) {
            out = out.replace("..", "");
        }
        out = out.trim();
        while (out.startsWith(".")) {
            out = out.substring(1).trim();
        }
        if (out.isEmpty() || out.replace("_", "").replace(".", "").isEmpty()) {
            return "drop.bin";
        }
        return out;
    }

    private static String normalizeHttpBase(String raw) {
        return BridgePrefs.normalizeLanFastUrl(raw);
    }

    private static String safeStr(String s) {
        return s != null ? s.trim() : "";
    }

    private static String clampStr(String s, int maxChars) {
        if (s == null) return "";
        String trimmed = s.trim();
        if (trimmed.length() <= maxChars) return trimmed;
        return trimmed.substring(0, maxChars);
    }

    private static String truncateUtf8(String s, int maxBytes) {
        if (s == null) return "";
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) return s;
        int end = maxBytes;
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    private static String singleLinePreview(String s, int maxChars) {
        String single = s.replace('\n', ' ').replace('\r', ' ').trim();
        if (single.length() <= maxChars) return single;
        return single.substring(0, Math.max(0, maxChars - 1)) + "…";
    }

    private static String optStr(JSONObject obj, String... keys) {
        if (obj == null) return "";
        for (String k : keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                String v = obj.optString(k, "").trim();
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    static boolean isLocalPhoneTarget(String target) {
        if (target == null) return false;
        String lower = target.trim().toLowerCase(Locale.US);
        return DEVICE_ID.equals(lower) || "pixel".equals(lower) || "android".equals(lower);
    }
}
