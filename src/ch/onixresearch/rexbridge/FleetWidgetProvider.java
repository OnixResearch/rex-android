package ch.onixresearch.rexbridge;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.RemoteViews;

import java.util.HashMap;
import java.util.Map;

/**
 * Dynamic hardware-themed Android Home widget for the Rex Fleet.
 * Styled live from the active ThemePackRegistry.Pack (default OP-XY matte black).
 */
public final class FleetWidgetProvider extends AppWidgetProvider {

    private static final int OLED_WELL_BG = 0xFF000000;
    private static final String[] CANONICAL_HOST_ORDER = new String[] { "bd", "a3", "a1", "a2", "air", "if" };

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && FleetClient.ACTION_THEME_CHANGED.equals(intent.getAction())) {
            updateAllWidgets(context, FleetClient.getCachedSnapshot(context));
        }
    }

    @Override
    public void onUpdate(final Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        FleetModels.FleetSnapshot cached = FleetClient.getCachedSnapshot(context);
        for (int id : appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildViews(context, cached));
        }

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                FleetModels.FleetSnapshot live = FleetClient.fetchStatus(context);
                if (live != null) {
                    updateAllWidgets(context, live);
                }
            }
        });
    }

    public static void updateAllWidgets(Context context, FleetModels.FleetSnapshot snapshot) {
        if (context == null) return;
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        if (mgr == null) return;
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, FleetWidgetProvider.class));
        if (ids == null || ids.length == 0) return;
        RemoteViews views = buildViews(context, snapshot);
        for (int id : ids) {
            mgr.updateAppWidget(id, views);
        }
    }

    private static RemoteViews buildViews(Context ctx, FleetModels.FleetSnapshot snap) {
        ThemePackRegistry.Pack pack = ThemePackRegistry.resolve(BridgePrefs.getThemePack(ctx));
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_fleet);

        // Apply active pack surfaces while preserving rounded drawables (minSdk 31+)
        rv.setColorStateList(R.id.widget_root, "setBackgroundTintList",
                ColorStateList.valueOf(pack.surfacePanel));
        rv.setColorStateList(R.id.widget_btn_next, "setBackgroundTintList",
                ColorStateList.valueOf(pack.surfaceElevated));
        rv.setColorStateList(R.id.widget_btn_voice, "setBackgroundTintList",
                ColorStateList.valueOf(pack.accentPrimary));
        rv.setColorStateList(R.id.widget_btn_clip, "setBackgroundTintList",
                ColorStateList.valueOf(pack.surfaceElevated));
        rv.setColorStateList(R.id.widget_btn_refresh, "setBackgroundTintList",
                ColorStateList.valueOf(pack.surfaceElevated));

        rv.setTextViewText(R.id.widget_title, "Fleet");
        rv.setTextColor(R.id.widget_title, pack.inkPrimary);

        Intent openMain = new Intent(ctx, MainActivity.class);
        openMain.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        rv.setOnClickPendingIntent(R.id.widget_title,
                PendingIntent.getActivity(ctx, 800, openMain,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        // Inside the recessed black OLED readout well, guarantee WCAG contrast on light packs too
        int wellPrimaryInk = pack.isLight() ? pack.inkInverse : pack.inkPrimary;
        int wellSecondaryInk = pack.isLight() ? 0xFFA8A8A4 : pack.inkMuted;

        boolean hasBlocked = false;
        if (snap == null) {
            rv.setTextViewText(R.id.widget_hosts, "○ bd · ○ a3 · ○ a1 · ○ a2");
            rv.setTextColor(R.id.widget_hosts, pack.inkSubtle);
            rv.setTextViewText(R.id.widget_attention, "Offline");
            rv.setTextColor(R.id.widget_attention, pack.inkSubtle);
            rv.setTextViewText(R.id.widget_row_0, "Fleet offline · Tap ↻ to sync");
            rv.setTextColor(R.id.widget_row_0, wellSecondaryInk);
            rv.setViewVisibility(R.id.widget_row_0, View.VISIBLE);
            rv.setViewVisibility(R.id.widget_row_1, View.GONE);
            rv.setViewVisibility(R.id.widget_row_2, View.GONE);
        } else {
            rv.setTextViewText(R.id.widget_hosts, formatThemedHostDots(snap, pack));
            rv.setTextColor(R.id.widget_hosts, pack.inkMuted);

            int blocked = snap.blockedCount();
            hasBlocked = blocked > 0;
            rv.setTextViewText(R.id.widget_attention, blocked > 0 ? (blocked + " attention") : "Connected");
            rv.setTextColor(R.id.widget_attention, blocked > 0 ? pack.accentPrimary : pack.ok);

            int[] rowIds = new int[] { R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2 };
            if (snap.sessions.isEmpty()) {
                rv.setTextViewText(R.id.widget_row_0, "No active sessions");
                rv.setTextColor(R.id.widget_row_0, wellSecondaryInk);
                rv.setViewVisibility(R.id.widget_row_0, View.VISIBLE);
                rv.setViewVisibility(R.id.widget_row_1, View.GONE);
                rv.setViewVisibility(R.id.widget_row_2, View.GONE);
            } else {
                String baseUrl = snap.activeBaseUrl != null ? snap.activeBaseUrl : "";
                for (int i = 0; i < rowIds.length; i++) {
                    if (i < snap.sessions.size()) {
                        FleetModels.SessionInfo s = snap.sessions.get(i);
                        String slug = s.hostSlug(baseUrl);
                        StringBuilder line = new StringBuilder();
                        line.append(statusDot(s.status))
                                .append(' ')
                                .append(s.cleanTitle())
                                .append(" · ")
                                .append(slug);
                        if (s.attentionMessage != null && !s.attentionMessage.trim().isEmpty()) {
                            line.append(" · ").append(s.attentionMessage.trim());
                        }
                        rv.setTextViewText(rowIds[i], line.toString());
                        rv.setTextColor(rowIds[i], colorForStatusOnWell(s.status, pack, wellPrimaryInk));
                        rv.setViewVisibility(rowIds[i], View.VISIBLE);

                        Intent openPane = new Intent(ctx, OpenPaneActivity.class);
                        openPane.putExtra(OpenPaneActivity.EXTRA_HOST_ID, s.hostId);
                        openPane.putExtra(OpenPaneActivity.EXTRA_SESSION_ID, s.id);
                        openPane.putExtra(OpenPaneActivity.EXTRA_BLOCK_ID, s.blockId);
                        openPane.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                        rv.setOnClickPendingIntent(rowIds[i],
                                PendingIntent.getActivity(ctx, 810 + i, openPane,
                                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
                    } else {
                        rv.setViewVisibility(rowIds[i], View.GONE);
                    }
                }
            }
        }

        // Calm sentence-case action button labels themed from active pack
        rv.setTextViewText(R.id.widget_btn_next, "Next");
        rv.setTextColor(R.id.widget_btn_next, hasBlocked ? pack.accentPrimary : pack.inkPrimary);
        rv.setTextViewText(R.id.widget_btn_voice, "Voice");
        rv.setTextColor(R.id.widget_btn_voice, pack.inkInverse);
        rv.setTextViewText(R.id.widget_btn_clip, "Clip");
        rv.setTextColor(R.id.widget_btn_clip, pack.inkPrimary);
        rv.setTextViewText(R.id.widget_btn_refresh, "↻");
        rv.setTextColor(R.id.widget_btn_refresh, pack.inkMuted);

        // Action buttons
        Intent nextIntent = new Intent(ctx, OpenPaneActivity.class);
        nextIntent.putExtra(OpenPaneActivity.EXTRA_OPEN_NEXT_BLOCKED, true);
        nextIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        rv.setOnClickPendingIntent(R.id.widget_btn_next,
                PendingIntent.getActivity(ctx, 820, nextIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent voiceIntent = new Intent(ctx, AssistActivity.class);
        voiceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        rv.setOnClickPendingIntent(R.id.widget_btn_voice,
                PendingIntent.getActivity(ctx, 821, voiceIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent clipIntent = new Intent(ctx, ActionReceiver.class);
        clipIntent.setAction(ActionReceiver.ACTION_WIDGET_CLIP);
        rv.setOnClickPendingIntent(R.id.widget_btn_clip,
                PendingIntent.getBroadcast(ctx, 822, clipIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent refreshIntent = new Intent(ctx, ActionReceiver.class);
        refreshIntent.setAction(ActionReceiver.ACTION_WIDGET_REFRESH);
        rv.setOnClickPendingIntent(R.id.widget_btn_refresh,
                PendingIntent.getBroadcast(ctx, 823, refreshIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        return rv;
    }

    private static CharSequence formatThemedHostDots(
            FleetModels.FleetSnapshot snap,
            ThemePackRegistry.Pack pack) {
        Map<String, Boolean> statusBySlug = new HashMap<>();
        for (FleetModels.HostInfo h : snap.hosts) {
            String slug = FleetModels.canonicalHostSlug(h.name, h.local, snap.activeBaseUrl);
            if (slug != null) {
                Boolean prev = statusBySlug.get(slug);
                statusBySlug.put(slug, Boolean.TRUE.equals(prev) || h.reachable);
            }
        }
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (String slug : CANONICAL_HOST_ORDER) {
            if (sb.length() > 0) sb.append(' ');
            boolean up = Boolean.TRUE.equals(statusBySlug.get(slug));
            int dotStart = sb.length();
            sb.append(up ? "●" : "○");
            int dotColor = up ? pack.hostColor(slug) : pack.inkSubtle;
            sb.setSpan(new ForegroundColorSpan(dotColor), dotStart, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            int slugStart = sb.length();
            sb.append(slug);
            sb.setSpan(new ForegroundColorSpan(up ? pack.inkMuted : pack.inkSubtle),
                    slugStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private static String statusDot(String status) {
        if ("blocked".equalsIgnoreCase(status)) return "●";
        if ("error".equalsIgnoreCase(status)) return "●";
        if ("working".equalsIgnoreCase(status)) return "●";
        if ("done".equalsIgnoreCase(status)) return "●";
        return "○";
    }

    private static int colorForStatusOnWell(String status, ThemePackRegistry.Pack pack, int defaultInk) {
        int candidate;
        if ("blocked".equalsIgnoreCase(status)) {
            candidate = pack.accentPrimary;
        } else if ("error".equalsIgnoreCase(status)) {
            candidate = pack.err;
        } else if ("working".equalsIgnoreCase(status)) {
            candidate = pack.ok;
        } else if ("warning".equalsIgnoreCase(status)) {
            candidate = pack.warn;
        } else {
            return defaultInk;
        }
        // Guarantee readability inside the dark recessed OLED readout well
        if (ThemePackRegistry.contrastRatio(candidate, OLED_WELL_BG) < 3.5) {
            return ThemePackRegistry.blendArgb(candidate, 0xFFF2F1ED, 0.55f);
        }
        return candidate;
    }
}
