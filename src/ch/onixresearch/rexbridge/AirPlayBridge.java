package ch.onixresearch.rexbridge;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * AirPlay audio, screen, receiver, and cross-device fleet bridge for Rex Launcher.
 *
 * Connects the 3 verified open-source AirPlay APKs on Pixel 9 Pro Fold with fleet
 * UxPlay receivers and Doubletake Wayland senders:
 * - CastBridge (com.castbridge)               — Audio sender
 * - Kite (com.henry.kite)                     — Screen and audio sender
 * - AirPlay Server (io.github.jqssun.airplay) — AirPlay 2 receiver
 */
public final class AirPlayBridge {

    public static final String PKG_CASTBRIDGE = "com.castbridge";
    public static final String PKG_KITE = "com.henry.kite";
    public static final String PKG_AIRPLAY_SERVER = "io.github.jqssun.airplay";

    private static final long CHOREOGRAPHY_LAUNCH_DELAY_MS = 550L;

    public static final class Endpoint {
        public final String id;
        public final String packageName;
        public final String displayName;
        public final String teTag;
        public final String description;
        public final int iconRes;

        public Endpoint(
                String id,
                String packageName,
                String displayName,
                String teTag,
                String description,
                int iconRes) {
            this.id = id;
            this.packageName = packageName;
            this.displayName = displayName;
            this.teTag = teTag;
            this.description = description;
            this.iconRes = iconRes;
        }
    }

    public static final Endpoint TX_AUDIO = new Endpoint(
            "tx_audio",
            PKG_CASTBRIDGE,
            "CastBridge",
            "Audio",
            "Stream audio to HomePod, Sonos, and Apple TV",
            R.drawable.ic_beam);

    public static final Endpoint TX_SCREEN = new Endpoint(
            "tx_screen",
            PKG_KITE,
            "Kite",
            "Screen",
            "Send screen and audio to Mac, Apple TV, and UxPlay",
            R.drawable.ic_split);

    public static final Endpoint RX_DISPLAY = new Endpoint(
            "rx_display",
            PKG_AIRPLAY_SERVER,
            "AirPlay Server",
            "Receive",
            "Receive AirPlay 2 mirroring, video, and audio",
            R.drawable.ic_globe);

    public static final Endpoint[] ALL_ENDPOINTS = new Endpoint[] {
            TX_AUDIO,
            TX_SCREEN,
            RX_DISPLAY
    };

    private AirPlayBridge() {}

    public static boolean isInstalled(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return false;
        try {
            PackageManager pm = ctx.getApplicationContext().getPackageManager();
            ApplicationInfo info = getApplicationInfoCompat(pm, pkg);
            return info != null && info.enabled;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static ApplicationInfo getApplicationInfoCompat(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= 33) {
            return pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0));
        }
        return pm.getApplicationInfo(pkg, 0);
    }

    /**
     * Checks whether an AirPlay sender/receiver package currently has an active notification
     * or active media session reported via {@link BadgeNotificationListener}.
     * Falls back safely to false when notification access is not granted.
     */
    public static boolean isActive(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        try {
            if (!BadgeNotificationListener.isConnected()) {
                return false;
            }
            if (BadgeNotificationListener.hasOngoingNotification(pkg)
                    || BadgeNotificationListener.getBadgeCount(pkg) > 0) {
                return true;
            }
            BadgeNotificationListener.MediaState media = BadgeNotificationListener.getActiveMediaState();
            if (media != null && pkg.equals(media.packageName)) {
                return true;
            }
        } catch (Throwable ignored) {
            // Safe fallback without requiring privileged permissions
        }
        return false;
    }

    /**
     * Returns true when any cached fleet session is actively running an AirPlay
     * receiver or sender ({@code airplay-rx}, {@code uxplay}, or {@code doubletake}).
     */
    public static boolean isFleetAirPlayActive(Context ctx) {
        return findActiveFleetAirPlaySession(safeCachedSnapshot(ctx)) != null;
    }

    /**
     * Returns the canonical fleet host currently running an AirPlay session
     * (preferring {@code workstation} then {@code node3}), or {@code null} if none.
     */
    public static String activeFleetHost(Context ctx) {
        FleetModels.FleetSnapshot snap = safeCachedSnapshot(ctx);
        FleetModels.SessionInfo session = findActiveFleetAirPlaySession(snap);
        if (session == null) return null;
        String host = resolveSessionHost(session, snap);
        return host.isEmpty() ? null : host;
    }

    public static boolean anyActive(Context ctx) {
        for (Endpoint ep : ALL_ENDPOINTS) {
            if (isActive(ctx, ep.packageName)) {
                return true;
            }
        }
        return isFleetAirPlayActive(ctx);
    }

    public static int installedCount(Context ctx) {
        int count = 0;
        for (Endpoint ep : ALL_ENDPOINTS) {
            if (isInstalled(ctx, ep.packageName)) {
                count++;
            }
        }
        return count;
    }

    public static String activeSummary(Context ctx) {
        StringBuilder sb = new StringBuilder();
        for (Endpoint ep : ALL_ENDPOINTS) {
            if (isActive(ctx, ep.packageName)) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(ep.displayName);
            }
        }
        FleetModels.FleetSnapshot snap = safeCachedSnapshot(ctx);
        FleetModels.SessionInfo fleetSession = findActiveFleetAirPlaySession(snap);
        if (fleetSession != null) {
            String host = resolveSessionHost(fleetSession, snap);
            String role = isDoubletakeSession(fleetSession) ? "Doubletake" : "UxPlay";
            if (sb.length() > 0) sb.append(", ");
            if (!host.isEmpty()) {
                sb.append(role).append(" on ").append(host);
            } else {
                sb.append(role);
            }
        }
        return sb.toString();
    }

    public static boolean launch(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return false;
        String label = displayNameForPackage(pkg);
        try {
            PackageManager pm = ctx.getApplicationContext().getPackageManager();
            Intent launchIntent = pm.getLaunchIntentForPackage(pkg);
            if (launchIntent == null) {
                Toast.makeText(ctx, label + " is not installed", Toast.LENGTH_SHORT).show();
                return false;
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(launchIntent);
            return true;
        } catch (Throwable ignored) {
            Toast.makeText(ctx, "Unable to launch " + label, Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    public static boolean openCastSettings(Context ctx) {
        if (ctx == null) return false;
        try {
            Intent intent = new Intent(Settings.ACTION_CAST_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fallback);
                return true;
            } catch (Throwable ignored2) {
                Toast.makeText(ctx, "Cast settings unavailable", Toast.LENGTH_SHORT).show();
                return false;
            }
        }
    }

    public static void showSheet(final Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        final int installed = installedCount(activity);
        final String activeNames = activeSummary(activity);
        final List<String> fleetHosts = resolveFleetHosts(activity);
        final String primaryHost = fleetHosts.get(0);
        final String liveFleetHost = activeFleetHost(activity);

        final String sheetSubtitle = !activeNames.isEmpty()
                ? ("Live · " + activeNames)
                : (installed + " of " + ALL_ENDPOINTS.length + " apps ready · " + primaryHost);

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();

        // 1. Choreographed Pixel -> Primary desktop host mirroring
        items.add(new M3BottomSheet.ActionItem(
                "Mirror Pixel → " + primaryHost,
                "Starts UxPlay on " + primaryHost + ", then opens Kite",
                R.drawable.ic_split,
                R.color.m3_primary,
                new Runnable() {
                    @Override
                    public void run() {
                        choreographPixelToHost(activity, primaryHost);
                    }
                }));

        // 2. Choreographed Primary desktop host -> Pixel mirroring
        items.add(new M3BottomSheet.ActionItem(
                "Mirror " + primaryHost + " → Pixel",
                "Opens AirPlay Server here and starts Doubletake on " + primaryHost,
                R.drawable.ic_globe,
                R.color.m3_tertiary,
                new Runnable() {
                    @Override
                    public void run() {
                        choreographHostToPixel(activity, primaryHost);
                    }
                }));

        // 3. Audio -> AirPlay speakers (CastBridge)
        items.add(buildLocalEndpointItem(
                activity,
                TX_AUDIO,
                "Audio → AirPlay speakers"));

        // 4. Mirror screen (Kite)
        items.add(buildLocalEndpointItem(
                activity,
                TX_SCREEN,
                "Mirror screen"));

        // 5. Receive on Pixel (AirPlay Server)
        items.add(buildLocalEndpointItem(
                activity,
                RX_DISPLAY,
                "Receive on Pixel"));

        // 6. Secondary desktop host remote if available
        for (int i = 1; i < fleetHosts.size(); i++) {
            final String secondaryHost = fleetHosts.get(i);
            final boolean secondaryLive = secondaryHost.equals(liveFleetHost);
            final String secondarySub = secondaryLive
                    ? ("Live · UxPlay active on " + secondaryHost)
                    : ("Start AirPlay screen mirroring on " + secondaryHost);
            final int secondaryTint = secondaryLive ? R.color.status_ok : R.color.m3_tertiary;

            items.add(new M3BottomSheet.ActionItem(
                    "UxPlay receiver · " + secondaryHost,
                    secondarySub,
                    R.drawable.ic_globe,
                    secondaryTint,
                    new Runnable() {
                        @Override
                        public void run() {
                            startFleetAirPlaySession(
                                    activity,
                                    secondaryHost,
                                    "airplay-rx",
                                    "AirPlay receiver",
                                    "uxplay",
                                    "Starting AirPlay receiver on " + secondaryHost,
                                    "AirPlay receiver ready on " + secondaryHost);
                        }
                    }));
        }

        // Cast settings at the bottom
        items.add(new M3BottomSheet.ActionItem(
                "Cast settings",
                "Wireless display and cast output",
                R.drawable.ic_tune,
                0,
                new Runnable() {
                    @Override
                    public void run() {
                        openCastSettings(activity);
                    }
                }));

        M3BottomSheet.showActions(
                activity,
                "AirPlay",
                sheetSubtitle,
                items);
    }

    private static M3BottomSheet.ActionItem buildLocalEndpointItem(
            final Activity activity,
            final Endpoint ep,
            final String taskTitle) {
        final boolean epInstalled = isInstalled(activity, ep.packageName);
        final boolean epActive = epInstalled && isActive(activity, ep.packageName);

        final String subtitle;
        final int tintColorRes;
        if (epActive) {
            subtitle = "Live · Tap to open";
            tintColorRes = R.color.status_ok;
        } else if (epInstalled) {
            subtitle = ep.displayName + " · " + ep.description;
            tintColorRes = 0;
        } else {
            subtitle = "Not installed · " + ep.packageName;
            tintColorRes = R.color.m3_on_surface_variant;
        }

        return new M3BottomSheet.ActionItem(
                taskTitle,
                subtitle,
                ep.iconRes,
                tintColorRes,
                new Runnable() {
                    @Override
                    public void run() {
                        launch(activity, ep.packageName);
                    }
                });
    }

    public static List<String> resolveFleetHosts(Context ctx) {
        boolean hasDesktop = false;
        boolean hasNode3 = false;
        Set<String> others = new LinkedHashSet<>();
        FleetModels.FleetSnapshot snap = safeCachedSnapshot(ctx);
        if (snap != null && snap.hosts != null) {
            for (FleetModels.HostInfo h : snap.hosts) {
                if (h == null || !h.reachable) continue;
                String canonical = canonicalHostName(h, snap.activeBaseUrl);
                if (canonical.isEmpty()) continue;
                if ("workstation".equals(canonical)) {
                    hasDesktop = true;
                } else if ("node3".equals(canonical)) {
                    hasNode3 = true;
                } else {
                    others.add(canonical);
                }
            }
        }

        List<String> out = new ArrayList<>();
        if (hasDesktop) out.add("workstation");
        if (hasNode3) out.add("node3");
        for (String h : others) {
            if (out.size() >= 3) break;
            out.add(h);
        }
        if (out.isEmpty()) {
            out.add("workstation");
            out.add("node3");
        }
        return out;
    }

    private static FleetModels.FleetSnapshot safeCachedSnapshot(Context ctx) {
        if (ctx == null) return null;
        try {
            return FleetClient.getCachedSnapshot(ctx);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static FleetModels.SessionInfo findActiveFleetAirPlaySession(FleetModels.FleetSnapshot snap) {
        if (snap == null || snap.sessions == null || snap.sessions.isEmpty()) return null;
        FleetModels.SessionInfo desktopMatch = null;
        FleetModels.SessionInfo node3Match = null;
        FleetModels.SessionInfo firstMatch = null;
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (!isFleetAirPlaySession(s)) continue;
            if (firstMatch == null) firstMatch = s;
            String host = resolveSessionHost(s, snap);
            if ("workstation".equals(host) && desktopMatch == null) {
                desktopMatch = s;
            } else if ("node3".equals(host) && node3Match == null) {
                node3Match = s;
            }
        }
        if (desktopMatch != null) return desktopMatch;
        if (node3Match != null) return node3Match;
        return firstMatch;
    }

    private static boolean isFleetAirPlaySession(FleetModels.SessionInfo s) {
        if (s == null) return false;
        String st = s.status == null ? "" : s.status.trim().toLowerCase(Locale.US);
        if ("done".equals(st)
                || "error".equals(st)
                || "stopped".equals(st)
                || "exited".equals(st)
                || "closed".equals(st)
                || "dead".equals(st)
                || "failed".equals(st)) {
            return false;
        }
        String hay = ((s.id != null ? s.id : "") + " " + (s.label != null ? s.label : ""))
                .toLowerCase(Locale.US);
        return hay.contains("airplay-rx")
                || hay.contains("uxplay")
                || hay.contains("doubletake")
                || hay.contains("airplay receiver");
    }

    private static boolean isDoubletakeSession(FleetModels.SessionInfo s) {
        if (s == null) return false;
        String hay = ((s.id != null ? s.id : "") + " " + (s.label != null ? s.label : ""))
                .toLowerCase(Locale.US);
        return hay.contains("doubletake");
    }

    private static String resolveSessionHost(FleetModels.SessionInfo s, FleetModels.FleetSnapshot snap) {
        if (s == null) return "";
        String baseUrl = snap != null ? snap.activeBaseUrl : null;
        String resolved = s.resolvedHostName(baseUrl);
        return resolved != null ? resolved.trim() : "";
    }

    private static String canonicalHostName(FleetModels.HostInfo h, String activeBaseUrl) {
        String slug = FleetModels.canonicalHostSlug(h.name, h.local, activeBaseUrl);
        if (slug != null) {
            switch (slug) {
                case "bd": return "workstation";
                case "a3": return "node3";
                case "a1": return "node1";
                case "a2": return "node2";
                case "air": return "britton-air";
                case "if": return "instantfill-vm";
                default: break;
            }
        }
        return h.name != null ? h.name.trim() : "";
    }

    private static void choreographPixelToHost(final Activity activity, final String host) {
        if (activity == null || host == null || host.trim().isEmpty()) return;
        final Context appCtx = activity.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final AirPlaySheetActivity sheetHost =
                (activity instanceof AirPlaySheetActivity) ? (AirPlaySheetActivity) activity : null;

        if (sheetHost != null) {
            sheetHost.beginChoreography();
        }

        Haptics.beam(appCtx);
        Toast.makeText(appCtx, "Starting UxPlay on " + host + "…", Toast.LENGTH_SHORT).show();

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.spawnSession(
                        appCtx, host, "airplay-rx", "~", "AirPlay receiver", "uxplay");
                if (res != null && res.ok) {
                    try {
                        Thread.sleep(CHOREOGRAPHY_LAUNCH_DELAY_MS);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (res != null && res.ok) {
                            Haptics.click(appCtx);
                            Context launchCtx = (!activity.isFinishing() && !activity.isDestroyed())
                                    ? activity
                                    : appCtx;
                            boolean launched = launch(launchCtx, PKG_KITE);
                            if (launched) {
                                Toast.makeText(
                                        appCtx,
                                        "UxPlay ready on " + host + " · Opening Kite",
                                        Toast.LENGTH_SHORT).show();
                            }
                            AirPlayTileService.requestRefresh(appCtx);
                        } else {
                            Haptics.error(appCtx);
                            String err = (res != null && res.message != null && !res.message.trim().isEmpty())
                                    ? res.message.trim()
                                    : "host unreachable";
                            Toast.makeText(
                                    appCtx,
                                    "UxPlay on " + host + " failed: " + err,
                                    Toast.LENGTH_SHORT).show();
                        }
                        if (sheetHost != null) {
                            sheetHost.endChoreographyAndFinish();
                        }
                    }
                });
            }
        });
    }

    private static void choreographHostToPixel(final Activity activity, final String host) {
        if (activity == null || host == null || host.trim().isEmpty()) return;
        final Context appCtx = activity.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());

        Haptics.beam(appCtx);
        Toast.makeText(
                appCtx,
                "Opening AirPlay Server and starting Doubletake on " + host,
                Toast.LENGTH_SHORT).show();

        launch(activity, PKG_AIRPLAY_SERVER);

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.spawnSession(
                        appCtx, host, "doubletake", "~", "Doubletake mirror", "doubletake");
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (res != null && res.ok) {
                            Haptics.approve(appCtx);
                            Toast.makeText(
                                    appCtx,
                                    "Doubletake started on " + host,
                                    Toast.LENGTH_SHORT).show();
                            AirPlayTileService.requestRefresh(appCtx);
                        } else {
                            Haptics.error(appCtx);
                            String err = (res != null && res.message != null && !res.message.trim().isEmpty())
                                    ? res.message.trim()
                                    : "host unreachable";
                            Toast.makeText(
                                    appCtx,
                                    "Doubletake on " + host + " failed: " + err,
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private static void startFleetAirPlaySession(
            final Context ctx,
            final String host,
            final String agent,
            final String label,
            final String prompt,
            final String startingToast,
            final String readyToast) {
        if (ctx == null || host == null || host.trim().isEmpty()) return;
        final Context appCtx = ctx.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        Haptics.beam(appCtx);
        Toast.makeText(appCtx, startingToast, Toast.LENGTH_SHORT).show();

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.spawnSession(
                        appCtx, host, agent, "~", label, prompt);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (res != null && res.ok) {
                            Haptics.approve(appCtx);
                            Toast.makeText(appCtx, readyToast, Toast.LENGTH_SHORT).show();
                            AirPlayTileService.requestRefresh(appCtx);
                        } else {
                            Haptics.error(appCtx);
                            String err = (res != null && res.message != null && !res.message.trim().isEmpty())
                                    ? res.message.trim()
                                    : "host unreachable";
                            Toast.makeText(
                                    appCtx,
                                    "AirPlay on " + host + " failed: " + err,
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private static String displayNameForPackage(String pkg) {
        for (Endpoint ep : ALL_ENDPOINTS) {
            if (ep.packageName.equals(pkg)) {
                return ep.displayName;
            }
        }
        return pkg;
    }
}
