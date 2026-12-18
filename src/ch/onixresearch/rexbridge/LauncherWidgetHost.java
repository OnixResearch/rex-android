package ch.onixresearch.rexbridge;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Real Android AppWidgetHost manager for embedding live third-party and system widgets
 * inside calm OP-XY matte cards (#111111, 14dp corners, 1dp #222222 hairline) with a quiet
 * 28dp non-overlapping header bar, 1-tap removal, long-press options, and a Manage widgets sheet.
 */
public final class LauncherWidgetHost {
    public static final int REQ_BIND_WIDGET = 4101;
    public static final int REQ_CONFIGURE_WIDGET = 4102;

    private static final int APPWIDGET_HOST_ID = 0x52455801;
    private static final int HEIGHT_COMPACT_DP = 120;
    private static final int HEIGHT_MEDIUM_DP = 180;
    private static final int HEIGHT_TALL_DP = 260;
    private static final int CARD_CORNER_RADIUS_DP = 14;
    private static final int HEADER_HEIGHT_DP = 28;

    // Pure Neutral Monochrome OP-XY Palette
    private static final int OPXY_CARD = 0xFF111111;
    private static final int OPXY_HEADER = 0xFF141414;
    private static final int OPXY_BTN = 0xFF1E1E1E;
    private static final int OPXY_HAIRLINE = 0xFF222222;
    private static final int OPXY_ORANGE = 0xFFFF4500;
    private static final int OPXY_LABEL = 0xFF8A8A88;
    private static final int OPXY_RIPPLE = 0x22FFFFFF;
    private static final int OPXY_ORANGE_RIPPLE = 0x55FF4500;

    public interface Listener {
        void onWidgetsChanged();
    }

    private final Activity activity;
    private final Context appCtx;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AppWidgetManager appWidgetManager;
    private final AppWidgetHost appWidgetHost;
    private final Map<Integer, AppWidgetHostView> hostViewCache = new HashMap<>();

    private boolean listening = false;
    private int pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private AppWidgetProviderInfo pendingProviderInfo = null;
    private boolean pendingIsReconfigure = false;

    public LauncherWidgetHost(Activity activity, Listener listener) {
        this.activity = activity;
        this.appCtx = activity.getApplicationContext();
        this.listener = listener;
        this.appWidgetManager = AppWidgetManager.getInstance(appCtx);
        this.appWidgetHost = new AppWidgetHost(appCtx, APPWIDGET_HOST_ID);
    }

    public void startListening() {
        if (listening) return;
        try {
            appWidgetHost.startListening();
            listening = true;
        } catch (Throwable ignored) {
            listening = false;
        }
    }

    public void stopListening() {
        if (!listening) return;
        try {
            appWidgetHost.stopListening();
        } catch (Throwable ignored) {
        }
        listening = false;
    }

    public void showWidgetPickerSheet() {
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final Map<String, List<WidgetEntry>> grouped = loadGroupedProviders();
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing() || activity.isDestroyed()) return;
                        presentAppGroupsSheet(grouped);
                    }
                });
            }
        });
    }

    public boolean handleActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_BIND_WIDGET && requestCode != REQ_CONFIGURE_WIDGET) {
            return false;
        }

        int resolvedId = pendingWidgetId;
        if (data != null) {
            int fromData = data.getIntExtra(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
            if (fromData != AppWidgetManager.INVALID_APPWIDGET_ID) {
                resolvedId = fromData;
            }
        }

        AppWidgetProviderInfo savedInfo = pendingProviderInfo;
        int savedPendingId = pendingWidgetId;
        boolean wasReconfigure = pendingIsReconfigure;
        clearPendingState();

        if (requestCode == REQ_BIND_WIDGET) {
            if (resultCode == Activity.RESULT_OK && resolvedId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(resolvedId);
                if (info == null) {
                    info = savedInfo;
                }
                completeWidgetBind(resolvedId, info);
            } else {
                safeDeleteWidgetId(resolvedId);
                if (savedPendingId != resolvedId) {
                    safeDeleteWidgetId(savedPendingId);
                }
            }
            return true;
        }

        // REQ_CONFIGURE_WIDGET
        if (resultCode == Activity.RESULT_OK && resolvedId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            if (!wasReconfigure) {
                AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(resolvedId);
                if (info == null) {
                    info = savedInfo;
                }
                int heightDp = computeDefaultHeightDp(info);
                BridgePrefs.addPinnedWidget(appCtx, resolvedId, heightDp);
            }
            notifyWidgetsChanged();
        } else if (!wasReconfigure) {
            // Cancelled initial configuration: clean up orphan ID so it never leaks
            safeDeleteWidgetId(resolvedId);
            if (savedPendingId != resolvedId) {
                safeDeleteWidgetId(savedPendingId);
            }
        }
        return true;
    }

    public void populateWidgetsContainer(LinearLayout container, int availableWidthDp) {
        if (container == null) return;

        List<BridgePrefs.PinnedWidget> pinned = BridgePrefs.getPinnedWidgets(appCtx);
        container.removeAllViews();

        if (pinned == null || pinned.isEmpty()) {
            hostViewCache.clear();
            return;
        }

        int widthDp = availableWidthDp > 0
                ? availableWidthDp
                : Math.max(240, activity.getResources().getConfiguration().screenWidthDp - 32);

        Set<Integer> activeIds = new HashSet<>();
        PackageManager pm = appCtx.getPackageManager();

        for (BridgePrefs.PinnedWidget pw : pinned) {
            if (pw == null) continue;
            final int id = pw.appWidgetId;
            final AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(id);
            if (info == null) {
                // Prune stale widget IDs from uninstalled apps
                safeDeleteWidgetId(id);
                hostViewCache.remove(id);
                BridgePrefs.removePinnedWidget(appCtx, id);
                continue;
            }

            activeIds.add(id);
            final int heightDp = clampHeightDp(pw.heightDp);

            AppWidgetHostView hostView = hostViewCache.get(id);
            if (hostView == null) {
                try {
                    hostView = appWidgetHost.createView(appCtx, id, info);
                    hostView.setAppWidget(id, info);
                    hostViewCache.put(id, hostView);
                } catch (Throwable ignored) {
                    hostView = null;
                }
            } else if (hostView.getParent() instanceof ViewGroup) {
                ((ViewGroup) hostView.getParent()).removeView(hostView);
            }

            if (hostView != null) {
                try {
                    List<SizeF> sizes = Collections.singletonList(new SizeF((float) widthDp, (float) heightDp));
                    hostView.updateAppWidgetSize(new Bundle(), sizes);
                } catch (Throwable ignored) {
                }
            }

            LinearLayout card = buildWidgetCard(id, info, hostView, heightDp, pm);
            container.addView(card);
        }

        // Evict cached views for widgets no longer pinned
        Iterator<Map.Entry<Integer, AppWidgetHostView>> it = hostViewCache.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, AppWidgetHostView> entry = it.next();
            if (!activeIds.contains(entry.getKey())) {
                AppWidgetHostView stale = entry.getValue();
                if (stale != null && stale.getParent() instanceof ViewGroup) {
                    ((ViewGroup) stale.getParent()).removeView(stale);
                }
                it.remove();
            }
        }
    }

    public int getPinnedWidgetCount() {
        List<BridgePrefs.PinnedWidget> pinned = BridgePrefs.getPinnedWidgets(appCtx);
        return pinned != null ? pinned.size() : 0;
    }

    /**
     * Cleanly deletes a pinned widget, evicts and detaches its cached host view,
     * persists removal, notifies both unfolded and folded Home containers, and shows a toast.
     */
    public void removeWidget(int widgetId, String label) {
        safeDeleteWidgetId(widgetId);
        AppWidgetHostView cached = hostViewCache.remove(widgetId);
        if (cached != null && cached.getParent() instanceof ViewGroup) {
            ((ViewGroup) cached.getParent()).removeView(cached);
        }
        BridgePrefs.removePinnedWidget(appCtx, widgetId);
        notifyWidgetsChanged();

        String display = (label != null && !label.trim().isEmpty()) ? label.trim() : "widget";
        Toast.makeText(activity, "Removed " + display, Toast.LENGTH_SHORT).show();
    }

    /**
     * Removes every pinned widget from Home and releases all allocated AppWidget IDs.
     */
    public void removeAllWidgets() {
        List<BridgePrefs.PinnedWidget> pinned = BridgePrefs.getPinnedWidgets(appCtx);
        int count = pinned != null ? pinned.size() : 0;
        if (pinned != null) {
            for (BridgePrefs.PinnedWidget pw : pinned) {
                if (pw == null) continue;
                safeDeleteWidgetId(pw.appWidgetId);
                AppWidgetHostView cached = hostViewCache.remove(pw.appWidgetId);
                if (cached != null && cached.getParent() instanceof ViewGroup) {
                    ((ViewGroup) cached.getParent()).removeView(cached);
                }
                BridgePrefs.removePinnedWidget(appCtx, pw.appWidgetId);
            }
        }
        for (AppWidgetHostView leftover : hostViewCache.values()) {
            if (leftover != null && leftover.getParent() instanceof ViewGroup) {
                ((ViewGroup) leftover.getParent()).removeView(leftover);
            }
        }
        hostViewCache.clear();
        notifyWidgetsChanged();

        if (count > 0) {
            Toast.makeText(activity, "Removed all widgets", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Lists every pinned widget with 1-tap removal plus a destructive "Remove All Widgets" action,
     * ensuring even blank or broken widgets can always be cleared cleanly.
     */
    public void showManageWidgetsSheet() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        List<BridgePrefs.PinnedWidget> pinned = BridgePrefs.getPinnedWidgets(appCtx);
        if (pinned == null || pinned.isEmpty()) {
            Toast.makeText(activity, "No widgets pinned", Toast.LENGTH_SHORT).show();
            return;
        }

        PackageManager pm = appCtx.getPackageManager();
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (BridgePrefs.PinnedWidget pw : pinned) {
            if (pw == null) continue;
            final int id = pw.appWidgetId;
            final int heightDp = clampHeightDp(pw.heightDp);
            AppWidgetProviderInfo info = null;
            try {
                info = appWidgetManager.getAppWidgetInfo(id);
            } catch (Throwable ignored) {
            }

            final String displayLabel;
            final String subtitle;
            if (info != null) {
                String widgetTitle = resolveWidgetTitle(info, pm);
                String appLabel = info.provider != null
                        ? resolveAppLabel(pm, info.provider.getPackageName())
                        : "";
                if (!appLabel.isEmpty() && !appLabel.equalsIgnoreCase(widgetTitle)) {
                    displayLabel = appLabel + " · " + widgetTitle;
                } else {
                    displayLabel = widgetTitle;
                }
                subtitle = heightDp + "dp · Tap to remove";
            } else {
                displayLabel = "Unavailable widget #" + id;
                subtitle = "Broken or uninstalled · Tap to remove";
            }

            items.add(new M3BottomSheet.ActionItem(
                    displayLabel,
                    subtitle,
                    R.drawable.ic_close,
                    R.color.m3_error,
                    new Runnable() {
                        @Override
                        public void run() {
                            removeWidget(id, displayLabel);
                        }
                    }));
        }

        final int total = pinned.size();
        items.add(new M3BottomSheet.ActionItem(
                "Remove all widgets",
                "Delete all " + total + " pinned widget" + (total == 1 ? "" : "s") + " from Home",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        removeAllWidgets();
                    }
                }));

        M3BottomSheet.showActions(
                activity,
                "Manage widgets",
                total + " pinned · Tap any widget to remove",
                items);
    }

    private LinearLayout buildWidgetCard(
            final int widgetId,
            final AppWidgetProviderInfo info,
            AppWidgetHostView hostView,
            final int heightDp,
            PackageManager pm) {
        final float radiusPx = dp(CARD_CORNER_RADIUS_DP);
        final int strokePx = Math.max(1, dp(1));
        final String widgetLabel = resolveWidgetTitle(info, pm);

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(radiusPx);
        cardBg.setColor(OPXY_CARD);
        cardBg.setStroke(strokePx, OPXY_HAIRLINE);
        card.setBackground(cardBg);
        card.setPadding(strokePx, strokePx, strokePx, strokePx);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        card.setClipToOutline(true);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(12);
        card.setLayoutParams(cardLp);

        View.OnLongClickListener openOptionsLongClick = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                Haptics.tick(activity);
                showWidgetOptionsSheet(widgetId, info, widgetLabel, heightDp);
                return true;
            }
        };

        // 1. Dedicated quiet 28dp matte header bar ABOVE the AppWidgetHostView
        LinearLayout headerBar = new LinearLayout(activity);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(OPXY_HEADER);
        headerBar.setPadding(dp(12), 0, dp(6), 0);
        headerBar.setLongClickable(true);
        headerBar.setOnLongClickListener(openOptionsLongClick);

        TextView titleView = new TextView(activity);
        titleView.setText(widgetLabel);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleView.setTextColor(OPXY_LABEL);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f);
        titleLp.setMarginEnd(dp(6));
        headerBar.addView(titleView, titleLp);

        // Subtle circular 24dp options button (⋮)
        ImageButton optionsBtn = buildHeaderCircleButton(
                R.drawable.ic_more,
                OPXY_LABEL,
                OPXY_RIPPLE,
                "Widget options");
        optionsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(activity);
                showWidgetOptionsSheet(widgetId, info, widgetLabel, heightDp);
            }
        });
        LinearLayout.LayoutParams optLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        optLp.setMarginEnd(dp(6));
        headerBar.addView(optionsBtn, optLp);

        // Subtle circular 24dp 1-tap immediate Remove button (×) — calm #8A8A88, vermilion #FF4500 on tap
        ImageButton removeBtn = buildHeaderCircleButton(
                R.drawable.ic_close,
                OPXY_LABEL,
                OPXY_ORANGE_RIPPLE,
                "Remove widget");
        removeBtn.setImageTintList(new ColorStateList(
                new int[][] {
                        new int[] { android.R.attr.state_pressed },
                        new int[] {}
                },
                new int[] { OPXY_ORANGE, OPXY_LABEL }));
        removeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(activity);
                removeWidget(widgetId, widgetLabel);
            }
        });
        LinearLayout.LayoutParams remLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        headerBar.addView(removeBtn, remLp);

        card.addView(headerBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(HEADER_HEIGHT_DP)));

        // 2. Subtle 1dp #222222 horizontal seam separating header bar from live widget
        View headerSeam = new View(activity);
        headerSeam.setBackgroundColor(OPXY_HAIRLINE);
        card.addView(headerSeam, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                strokePx));

        // 3. Lightweight long-press-capable widget host body (never intercepts clicks/scrolls)
        FrameLayout bodyFrame = new FrameLayout(activity);
        bodyFrame.setLongClickable(true);
        bodyFrame.setOnLongClickListener(openOptionsLongClick);
        if (hostView != null) {
            bodyFrame.addView(hostView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            TextView errView = new TextView(activity);
            errView.setText("Widget unavailable · Tap × to remove");
            errView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            errView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            errView.setTextColor(OPXY_LABEL);
            errView.setGravity(Gravity.CENTER);
            errView.setPadding(dp(12), dp(12), dp(12), dp(12));
            bodyFrame.addView(errView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        card.addView(bodyFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(heightDp)));

        card.setLongClickable(true);
        card.setOnLongClickListener(openOptionsLongClick);

        return card;
    }

    private ImageButton buildHeaderCircleButton(
            int iconRes,
            int iconTint,
            int rippleColor,
            String contentDesc) {
        ImageButton btn = new ImageButton(activity);
        GradientDrawable circleBg = new GradientDrawable();
        circleBg.setShape(GradientDrawable.OVAL);
        circleBg.setColor(OPXY_BTN);
        btn.setBackground(new RippleDrawable(ColorStateList.valueOf(rippleColor), circleBg, null));
        btn.setImageResource(iconRes);
        btn.setImageTintList(ColorStateList.valueOf(iconTint));
        btn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        btn.setPadding(dp(5), dp(5), dp(5), dp(5));
        btn.setContentDescription(contentDesc);
        SpringAnimator.attachPressSpring(btn, 0.90f);
        return btn;
    }

    private void showWidgetOptionsSheet(
            final int widgetId,
            final AppWidgetProviderInfo info,
            final String widgetLabel,
            int currentHeightDp) {
        List<M3BottomSheet.ActionItem> actions = new ArrayList<>();

        actions.add(new M3BottomSheet.ActionItem(
                "Compact (120dp)",
                currentHeightDp == HEIGHT_COMPACT_DP ? "Current size" : "Single-band compact height",
                currentHeightDp == HEIGHT_COMPACT_DP ? R.drawable.ic_check : R.drawable.ic_tune,
                currentHeightDp == HEIGHT_COMPACT_DP ? R.color.m3_primary : 0,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.updatePinnedWidgetHeight(appCtx, widgetId, HEIGHT_COMPACT_DP);
                        notifyWidgetsChanged();
                    }
                }));

        actions.add(new M3BottomSheet.ActionItem(
                "Medium (180dp)",
                currentHeightDp == HEIGHT_MEDIUM_DP ? "Current size" : "Balanced standard height",
                currentHeightDp == HEIGHT_MEDIUM_DP ? R.drawable.ic_check : R.drawable.ic_tune,
                currentHeightDp == HEIGHT_MEDIUM_DP ? R.color.m3_primary : 0,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.updatePinnedWidgetHeight(appCtx, widgetId, HEIGHT_MEDIUM_DP);
                        notifyWidgetsChanged();
                    }
                }));

        actions.add(new M3BottomSheet.ActionItem(
                "Tall (260dp)",
                currentHeightDp == HEIGHT_TALL_DP ? "Current size" : "Expanded list or feed height",
                currentHeightDp == HEIGHT_TALL_DP ? R.drawable.ic_check : R.drawable.ic_tune,
                currentHeightDp == HEIGHT_TALL_DP ? R.color.m3_primary : 0,
                new Runnable() {
                    @Override
                    public void run() {
                        BridgePrefs.updatePinnedWidgetHeight(appCtx, widgetId, HEIGHT_TALL_DP);
                        notifyWidgetsChanged();
                    }
                }));

        if (info != null && info.configure != null
                && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE) != 0) {
            actions.add(new M3BottomSheet.ActionItem(
                    "Configure widget",
                    "Open widget settings",
                    R.drawable.ic_apps,
                    0,
                    new Runnable() {
                        @Override
                        public void run() {
                            launchConfigureActivity(widgetId, info, true);
                        }
                    }));
        }

        actions.add(new M3BottomSheet.ActionItem(
                "Remove widget",
                "Delete from Home",
                R.drawable.ic_close,
                R.color.m3_error,
                new Runnable() {
                    @Override
                    public void run() {
                        removeWidget(widgetId, widgetLabel);
                    }
                }));

        M3BottomSheet.showActions(
                activity,
                widgetLabel,
                "Current height: " + currentHeightDp + "dp",
                actions);
    }

    private Map<String, List<WidgetEntry>> loadGroupedProviders() {
        Map<String, List<WidgetEntry>> grouped = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        PackageManager pm = appCtx.getPackageManager();
        List<AppWidgetProviderInfo> providers;
        try {
            providers = appWidgetManager.getInstalledProviders();
        } catch (Throwable ignored) {
            return grouped;
        }
        if (providers == null) return grouped;

        for (AppWidgetProviderInfo info : providers) {
            if (info == null || info.provider == null) continue;
            if ((info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER) != 0) {
                continue;
            }
            String pkg = info.provider.getPackageName();
            String appLabel = resolveAppLabel(pm, pkg);
            String widgetLabel = resolveWidgetTitle(info, pm);
            String sizeHint = formatSizeHint(info);

            List<WidgetEntry> list = grouped.get(appLabel);
            if (list == null) {
                list = new ArrayList<>();
                grouped.put(appLabel, list);
            }
            list.add(new WidgetEntry(appLabel, widgetLabel, sizeHint, info));
        }

        Comparator<WidgetEntry> byLabel = new Comparator<WidgetEntry>() {
            @Override
            public int compare(WidgetEntry a, WidgetEntry b) {
                return a.widgetLabel.compareToIgnoreCase(b.widgetLabel);
            }
        };
        for (List<WidgetEntry> list : grouped.values()) {
            Collections.sort(list, byLabel);
        }
        return grouped;
    }

    private void presentAppGroupsSheet(Map<String, List<WidgetEntry>> grouped) {
        if (grouped.isEmpty()) {
            Toast.makeText(activity, "No Android widgets available", Toast.LENGTH_SHORT).show();
            return;
        }

        int totalWidgets = 0;
        for (List<WidgetEntry> list : grouped.values()) {
            totalWidgets += list.size();
        }

        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (Map.Entry<String, List<WidgetEntry>> entry : grouped.entrySet()) {
            final String appLabel = entry.getKey();
            final List<WidgetEntry> entries = entry.getValue();
            if (entries == null || entries.isEmpty()) continue;

            if (entries.size() == 1) {
                final WidgetEntry single = entries.get(0);
                String subtitle = single.widgetLabel.equalsIgnoreCase(appLabel)
                        ? single.sizeHint
                        : (single.widgetLabel + " · " + single.sizeHint);
                items.add(new M3BottomSheet.ActionItem(
                        appLabel,
                        subtitle,
                        R.drawable.ic_plus,
                        R.color.m3_primary,
                        new Runnable() {
                            @Override
                            public void run() {
                                beginAddWidget(single.info);
                            }
                        }));
            } else {
                StringBuilder preview = new StringBuilder();
                preview.append(entries.size()).append(" widgets");
                int maxNames = Math.min(2, entries.size());
                for (int i = 0; i < maxNames; i++) {
                    preview.append(i == 0 ? " · " : ", ").append(entries.get(i).widgetLabel);
                }
                items.add(new M3BottomSheet.ActionItem(
                        appLabel,
                        preview.toString(),
                        R.drawable.ic_apps,
                        0,
                        new Runnable() {
                            @Override
                            public void run() {
                                presentSingleAppWidgetsSheet(appLabel, entries);
                            }
                        }));
            }
        }

        M3BottomSheet.showActions(
                activity,
                "Add widget",
                grouped.size() + " apps · " + totalWidgets + " widgets",
                items);
    }

    private void presentSingleAppWidgetsSheet(String appLabel, List<WidgetEntry> entries) {
        List<M3BottomSheet.ActionItem> items = new ArrayList<>();
        for (final WidgetEntry entry : entries) {
            items.add(new M3BottomSheet.ActionItem(
                    entry.widgetLabel,
                    entry.sizeHint,
                    R.drawable.ic_plus,
                    R.color.m3_primary,
                    new Runnable() {
                        @Override
                        public void run() {
                            beginAddWidget(entry.info);
                        }
                    }));
        }
        M3BottomSheet.showActions(
                activity,
                appLabel,
                "Choose a widget to pin on Home",
                items);
    }

    private void beginAddWidget(AppWidgetProviderInfo info) {
        if (info == null || info.provider == null) return;

        // Clean up any abandoned pending ID before allocating a fresh one
        if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && !pendingIsReconfigure) {
            safeDeleteWidgetId(pendingWidgetId);
        }
        clearPendingState();

        int id;
        try {
            id = appWidgetHost.allocateAppWidgetId();
        } catch (Throwable t) {
            Toast.makeText(activity, "Unable to allocate widget", Toast.LENGTH_SHORT).show();
            return;
        }

        boolean allowed = false;
        try {
            UserHandle profile = info.getProfile();
            if (profile != null) {
                allowed = appWidgetManager.bindAppWidgetIdIfAllowed(id, profile, info.provider, null);
            } else {
                allowed = appWidgetManager.bindAppWidgetIdIfAllowed(id, info.provider);
            }
        } catch (Throwable ignored) {
            allowed = false;
        }

        if (allowed) {
            completeWidgetBind(id, info);
            return;
        }

        pendingWidgetId = id;
        pendingProviderInfo = info;
        pendingIsReconfigure = false;

        Intent bindIntent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
        bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
        UserHandle profile = info.getProfile();
        if (profile != null) {
            bindIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, profile);
        }

        try {
            activity.startActivityForResult(bindIntent, REQ_BIND_WIDGET);
        } catch (Exception e) {
            safeDeleteWidgetId(id);
            clearPendingState();
            Toast.makeText(activity, "Could not request widget permission", Toast.LENGTH_SHORT).show();
        }
    }

    private void completeWidgetBind(int id, AppWidgetProviderInfo info) {
        AppWidgetProviderInfo resolved = info != null ? info : appWidgetManager.getAppWidgetInfo(id);
        if (resolved != null && resolved.configure != null) {
            launchConfigureActivity(id, resolved, false);
            return;
        }

        int heightDp = computeDefaultHeightDp(resolved);
        BridgePrefs.addPinnedWidget(appCtx, id, heightDp);
        notifyWidgetsChanged();
    }

    private void launchConfigureActivity(int id, AppWidgetProviderInfo info, boolean isReconfigure) {
        pendingWidgetId = id;
        pendingProviderInfo = info;
        pendingIsReconfigure = isReconfigure;
        try {
            appWidgetHost.startAppWidgetConfigureActivityForResult(
                    activity,
                    id,
                    0,
                    REQ_CONFIGURE_WIDGET,
                    null);
        } catch (ActivityNotFoundException | SecurityException e) {
            clearPendingState();
            if (!isReconfigure) {
                boolean optional = info != null
                        && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
                if (optional) {
                    BridgePrefs.addPinnedWidget(appCtx, id, computeDefaultHeightDp(info));
                    notifyWidgetsChanged();
                } else {
                    safeDeleteWidgetId(id);
                    Toast.makeText(activity, "Widget configuration unavailable", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (Throwable e) {
            clearPendingState();
            if (!isReconfigure) {
                safeDeleteWidgetId(id);
            }
        }
    }

    private void clearPendingState() {
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        pendingProviderInfo = null;
        pendingIsReconfigure = false;
    }

    private void safeDeleteWidgetId(int id) {
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
        try {
            appWidgetHost.deleteAppWidgetId(id);
        } catch (Throwable ignored) {
        }
    }

    private void notifyWidgetsChanged() {
        if (listener != null) {
            listener.onWidgetsChanged();
        }
    }

    private String resolveAppLabel(PackageManager pm, String pkg) {
        if (pkg == null || pkg.isEmpty()) return "App";
        try {
            ApplicationInfo ai = getApplicationInfoCompat(pm, pkg);
            CharSequence label = pm.getApplicationLabel(ai);
            if (label != null && label.length() > 0) {
                return label.toString().trim();
            }
        } catch (Exception ignored) {
        }
        return pkg;
    }

    @SuppressWarnings("deprecation")
    private static ApplicationInfo getApplicationInfoCompat(PackageManager pm, String pkg)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= 33) {
            return pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0));
        }
        return pm.getApplicationInfo(pkg, 0);
    }

    private String resolveWidgetTitle(AppWidgetProviderInfo info, PackageManager pm) {
        if (info == null) return "Widget";
        try {
            String loaded = info.loadLabel(pm);
            if (loaded != null && !loaded.trim().isEmpty()) {
                return loaded.trim();
            }
        } catch (Throwable ignored) {
        }
        if (info.provider != null) {
            return resolveAppLabel(pm, info.provider.getPackageName());
        }
        return "Widget";
    }

    private static String formatSizeHint(AppWidgetProviderInfo info) {
        if (info == null) return "Widget";
        int cols = info.targetCellWidth;
        int rows = info.targetCellHeight;
        if (cols > 0 && rows > 0) {
            return String.format(Locale.US, "%d×%d", cols, rows);
        }
        int approxCols = Math.max(1, Math.min(5, (info.minWidth + 30) / 70));
        int approxRows = Math.max(1, Math.min(5, (info.minHeight + 30) / 70));
        return String.format(Locale.US, "%d×%d", approxCols, approxRows);
    }

    private static int computeDefaultHeightDp(AppWidgetProviderInfo info) {
        if (info == null) return HEIGHT_MEDIUM_DP;
        if (info.targetCellHeight >= 3) return HEIGHT_TALL_DP;
        if (info.targetCellHeight == 1) return HEIGHT_COMPACT_DP;
        if (info.targetCellHeight == 2) return HEIGHT_MEDIUM_DP;
        if (info.minHeight >= 220) return HEIGHT_TALL_DP;
        if (info.minHeight > 0 && info.minHeight <= 110) return HEIGHT_COMPACT_DP;
        return HEIGHT_MEDIUM_DP;
    }

    private static int clampHeightDp(int heightDp) {
        if (heightDp <= 0) return HEIGHT_MEDIUM_DP;
        return Math.max(96, Math.min(420, heightDp));
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static final class WidgetEntry {
        final String appLabel;
        final String widgetLabel;
        final String sizeHint;
        final AppWidgetProviderInfo info;

        WidgetEntry(String appLabel, String widgetLabel, String sizeHint, AppWidgetProviderInfo info) {
            this.appLabel = appLabel;
            this.widgetLabel = widgetLabel;
            this.sizeHint = sizeHint;
            this.info = info;
        }
    }
}
