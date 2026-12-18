package ch.onixresearch.rexbridge;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int REQ_PERMS = 101;

    // Authentic OP-XY True Neutral Monochrome + TE Vermilion Accent
    private static final int OPXY_OLED_BLACK = 0xFF000000;
    private static final int OPXY_BAR = 0xFF0A0A0A;
    private static final int OPXY_CARD = 0xFF111111;
    private static final int OPXY_KEYCAP = 0xFF171717;
    private static final int OPXY_HAIRLINE = 0xFF242424;
    private static final int OPXY_KEYCAP_RIM = 0xFF262626;
    private static final int OPXY_VERMILION = 0xFFFF4500;
    private static final int OPXY_OCHRE = 0xFFE5A93C;
    private static final int OPXY_STEEL_BLUE = 0xFF7890A8;
    private static final int OPXY_LIVE_GREEN = 0xFF2EBD6E;
    private static final int OPXY_ERROR_RED = 0xFFE53935;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_SECONDARY = 0xFF8A8A88;
    private static final int OPXY_MUTED = 0xFF555553;

    // Restrained Industrial Host Accents
    private static final int OPXY_HOST_BD = 0xFFFF4500;
    private static final int OPXY_HOST_A3 = 0xFF7890A8;
    private static final int OPXY_HOST_A1 = 0xFF2EBD6E;
    private static final int OPXY_HOST_A2 = 0xFF8A8A88;
    private static final int OPXY_HOST_AIR = 0xFFE5A93C;
    private static final int OPXY_HOST_IVM = 0xFFA0988A;

    private static final String[] SECTION_TITLES = new String[] {
            "Fleet",
            "Quick actions",
            "Active sessions",
            "Endpoints"
    };

    private TextView tvConnectionBadge;
    private TextView tvFleetSummary;
    private TextView tvHostsLine;
    private Button btnMonitorToggle;
    private LinearLayout sessionsContainer;
    private EditText etPrimaryUrl;
    private EditText etFallbackUrl;

    private final BroadcastReceiver updateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            renderSnapshot(FleetClient.getCachedSnapshot(MainActivity.this));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        NotificationHelper.ensureChannels(this);

        tvConnectionBadge = findViewById(R.id.tv_connection_badge);
        tvFleetSummary = findViewById(R.id.tv_fleet_summary);
        tvHostsLine = findViewById(R.id.tv_hosts_line);
        btnMonitorToggle = findViewById(R.id.btn_monitor_toggle);
        sessionsContainer = findViewById(R.id.sessions_container);
        etPrimaryUrl = findViewById(R.id.et_primary_url);
        etFallbackUrl = findViewById(R.id.et_fallback_url);

        styleOpxyChrome();

        etPrimaryUrl.setText(BridgePrefs.getPrimaryUrl(this));
        etFallbackUrl.setText(BridgePrefs.getFallbackUrl(this));

        findViewById(R.id.btn_refresh).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshLive();
            }
        });

        findViewById(R.id.btn_voice_overlay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AssistActivity.class));
            }
        });

        btnMonitorToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (FleetMonitorService.isRunning()) {
                    BridgePrefs.setMonitorEnabled(MainActivity.this, false);
                    FleetMonitorService.stop(MainActivity.this);
                    toast("Fleet monitor stopped");
                } else {
                    BridgePrefs.setMonitorEnabled(MainActivity.this, true);
                    FleetMonitorService.start(MainActivity.this);
                    toast("Fleet monitor started");
                }
                updateMonitorButton();
            }
        });

        findViewById(R.id.btn_open_chompy).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FleetClient.disownAllAsync(MainActivity.this);
                if (!ChompyLauncher.openPackage(MainActivity.this, ChompyLauncher.PKG_CHOMPY)) {
                    toast("Chompy not installed");
                }
            }
        });

        findViewById(R.id.btn_open_rhubarb).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!ChompyLauncher.openPackage(MainActivity.this, ChompyLauncher.PKG_RHUBARB)) {
                    toast("Rhubarb not installed");
                }
            }
        });

        findViewById(R.id.btn_clip_pull).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pullClipboard();
            }
        });

        findViewById(R.id.btn_clip_push).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushClipboard();
            }
        });

        findViewById(R.id.btn_set_home).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openHomeSettings();
            }
        });

        findViewById(R.id.btn_set_assistant).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openAssistantSettings();
            }
        });

        findViewById(R.id.btn_disown_desk).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                FleetClient.runAsync(new Runnable() {
                    @Override
                    public void run() {
                        final FleetModels.ActionResult res = FleetClient.disownAll(MainActivity.this);
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                toast(res.ok ? "Desktop tiles disowned" : ("Disown failed: " + res.message));
                            }
                        });
                    }
                });
            }
        });

        findViewById(R.id.btn_save_urls).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String p = etPrimaryUrl.getText().toString().trim();
                String f = etFallbackUrl.getText().toString().trim();
                BridgePrefs.setUrls(MainActivity.this, p, f);
                etPrimaryUrl.setText(BridgePrefs.getPrimaryUrl(MainActivity.this));
                etFallbackUrl.setText(BridgePrefs.getFallbackUrl(MainActivity.this));
                toast("Saved HTTPS endpoints");
                refreshLive();
            }
        });

        findViewById(R.id.btn_permissions).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestRuntimePermissions(true);
            }
        });

        requestRuntimePermissions(false);
        FleetMonitorService.startIfEnabled(this);
        renderSnapshot(FleetClient.getCachedSnapshot(this));
    }

    private void styleOpxyChrome() {
        Typeface sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface sansRegular = Typeface.create("sans-serif", Typeface.NORMAL);

        View content = findViewById(android.R.id.content);
        if (content instanceof ViewGroup && ((ViewGroup) content).getChildCount() > 0) {
            View scrollRoot = ((ViewGroup) content).getChildAt(0);
            scrollRoot.setBackgroundColor(OPXY_OLED_BLACK);
            if (scrollRoot instanceof ViewGroup && ((ViewGroup) scrollRoot).getChildCount() > 0) {
                View inner = ((ViewGroup) scrollRoot).getChildAt(0);
                if (inner instanceof LinearLayout) {
                    LinearLayout rootCol = (LinearLayout) inner;
                    int panelIndex = 0;
                    for (int i = 0; i < rootCol.getChildCount(); i++) {
                        View child = rootCol.getChildAt(i);
                        if (i == 0 && child instanceof ViewGroup) {
                            // Calm Swiss sans top header on pure #000000 OLED black
                            child.setBackground(createBottomHairlineSurface(OPXY_OLED_BLACK, OPXY_HAIRLINE));
                            ViewGroup header = (ViewGroup) child;
                            for (int j = 0; j < header.getChildCount(); j++) {
                                View hv = header.getChildAt(j);
                                if (hv instanceof TextView && hv != tvConnectionBadge) {
                                    TextView tv = (TextView) hv;
                                    tv.setText("Rex Bridge");
                                    tv.setTextColor(OPXY_INK);
                                    tv.setTypeface(sansMedium);
                                    tv.setTextSize(18f);
                                    tv.setLetterSpacing(0f);
                                }
                            }
                        } else if (child instanceof LinearLayout) {
                            // Matte #111111 OP-XY module cards with 1dp #242424 hairline
                            child.setBackground(createSurfaceBox(OPXY_CARD, OPXY_HAIRLINE, 12f));
                            ViewGroup panel = (ViewGroup) child;
                            boolean styledHeader = false;
                            for (int j = 0; j < panel.getChildCount(); j++) {
                                View pv = panel.getChildAt(j);
                                if (pv instanceof TextView
                                        && !(pv instanceof Button)
                                        && !(pv instanceof EditText)
                                        && pv != tvFleetSummary
                                        && pv != tvHostsLine) {
                                    TextView hdr = (TextView) pv;
                                    if (!styledHeader && panelIndex < SECTION_TITLES.length) {
                                        hdr.setText(SECTION_TITLES[panelIndex]);
                                        styledHeader = true;
                                    }
                                    hdr.setTextColor(OPXY_SECONDARY);
                                    hdr.setTypeface(sansMedium);
                                    hdr.setTextSize(13f);
                                    hdr.setLetterSpacing(0f);
                                }
                            }
                            panelIndex++;
                        }
                    }
                }
            }
        }

        if (tvFleetSummary != null) {
            tvFleetSummary.setTextColor(OPXY_INK);
            tvFleetSummary.setTypeface(sansRegular);
            tvFleetSummary.setTextSize(13.5f);
            tvFleetSummary.setLetterSpacing(0f);
            tvFleetSummary.setFontFeatureSettings("tnum");
        }
        if (tvHostsLine != null) {
            tvHostsLine.setTextColor(OPXY_SECONDARY);
            tvHostsLine.setTypeface(sansRegular);
            tvHostsLine.setTextSize(12f);
            tvHostsLine.setLetterSpacing(0f);
            tvHostsLine.setFontFeatureSettings("tnum");
        }

        // Matte #0A0A0A address input wells with 1dp #242424 hairline
        styleAddressInput(etPrimaryUrl);
        styleAddressInput(etFallbackUrl);

        // Low-profile matte OP-XY keycaps (8dp corners, #171717 fill, 1dp #262626 rim)
        styleKeycapButton(R.id.btn_refresh, "Sync", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_voice_overlay, "Voice", OPXY_OLED_BLACK, OPXY_VERMILION, OPXY_VERMILION);
        styleKeycapButton(R.id.btn_open_chompy, "Chompy", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_open_rhubarb, "Rhubarb", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_clip_pull, "Pull clip", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_clip_push, "Push clip", OPXY_INK, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_set_home, "Set home", OPXY_LIVE_GREEN, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_set_assistant, "Assistant", OPXY_STEEL_BLUE, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_disown_desk, "Disown", OPXY_ERROR_RED, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        styleKeycapButton(R.id.btn_save_urls, "Save endpoints", OPXY_OLED_BLACK, OPXY_VERMILION, OPXY_VERMILION);
        styleKeycapButton(R.id.btn_permissions, "Permissions", OPXY_SECONDARY, OPXY_KEYCAP, OPXY_KEYCAP_RIM);
        updateConnectionBadge("Offline", OPXY_ERROR_RED);
    }

    private void styleAddressInput(EditText et) {
        if (et == null) return;
        et.setBackground(createSurfaceBox(OPXY_BAR, OPXY_HAIRLINE, 8f));
        et.setTextColor(OPXY_INK);
        et.setHintTextColor(OPXY_MUTED);
        et.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        et.setTextSize(13f);
        et.setFontFeatureSettings("tnum");
    }

    private void styleKeycapButton(int id, String label, int textColor, int fillColor, int strokeColor) {
        View v = findViewById(id);
        if (!(v instanceof Button)) return;
        Button b = (Button) v;
        b.setAllCaps(false);
        if (label != null) {
            b.setText(label);
        }
        b.setTextColor(textColor);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextSize(12.5f);
        b.setLetterSpacing(0f);
        b.setBackground(createSurfaceBox(fillColor, strokeColor, 8f));
    }

    private void updateConnectionBadge(String text, int accentColor) {
        if (tvConnectionBadge == null) return;
        tvConnectionBadge.setText(text);
        tvConnectionBadge.setTextColor(accentColor);
        tvConnectionBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tvConnectionBadge.setTextSize(11.5f);
        tvConnectionBadge.setLetterSpacing(0f);
        tvConnectionBadge.setFontFeatureSettings("tnum");
        tvConnectionBadge.setBackground(createSurfaceBox(OPXY_KEYCAP, OPXY_KEYCAP_RIM, 8f));
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(FleetMonitorService.ACTION_BROADCAST_UPDATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(updateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(updateReceiver, filter);
        }
        updateMonitorButton();
        refreshLive();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try {
            unregisterReceiver(updateReceiver);
        } catch (Exception ignored) {}
    }

    private void updateMonitorButton() {
        boolean running = FleetMonitorService.isRunning();
        btnMonitorToggle.setAllCaps(false);
        btnMonitorToggle.setText(running ? "Stop monitor" : "Start monitor");
        int col = running ? OPXY_ERROR_RED : OPXY_LIVE_GREEN;
        btnMonitorToggle.setTextColor(col);
        btnMonitorToggle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnMonitorToggle.setTextSize(12.5f);
        btnMonitorToggle.setLetterSpacing(0f);
        btnMonitorToggle.setBackground(createSurfaceBox(OPXY_KEYCAP, OPXY_KEYCAP_RIM, 8f));
    }

    private void refreshLive() {
        updateConnectionBadge("Syncing…", OPXY_STEEL_BLUE);
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.FleetSnapshot snap = FleetClient.fetchStatus(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        renderSnapshot(snap != null ? snap : FleetClient.getCachedSnapshot(MainActivity.this), snap != null);
                        if (snap != null) {
                            FleetWidgetProvider.updateAllWidgets(MainActivity.this, snap);
                            FleetTileService.requestRefresh(MainActivity.this);
                        }
                    }
                });
            }
        });
    }

    private void renderSnapshot(FleetModels.FleetSnapshot snap) {
        renderSnapshot(snap, snap != null);
    }

    private void renderSnapshot(FleetModels.FleetSnapshot snap, boolean online) {
        updateMonitorButton();
        if (snap == null) {
            updateConnectionBadge("Offline", OPXY_ERROR_RED);
            tvFleetSummary.setText("Unable to reach Port Mesh over Tailscale HTTPS.");
            tvHostsLine.setText("○ bd · ○ a3 · ○ a1 · ○ a2 · ○ air");
            sessionsContainer.removeAllViews();
            return;
        }

        updateConnectionBadge(online ? "Online" : "Cached", online ? OPXY_LIVE_GREEN : OPXY_OCHRE);

        int blocked = snap.blockedCount();
        int active = snap.activeCount();
        int kiln = snap.kilnDecisions.size();
        tvFleetSummary.setText(blocked + " blocked · " + active + " active · " + snap.sessions.size()
                + " sessions" + (kiln > 0 ? " · " + kiln + " kiln" : "")
                + "\n" + snap.activeBaseUrl);
        tvHostsLine.setText(snap.formatHostDots());

        sessionsContainer.removeAllViews();
        if (snap.sessions.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No active Rex sessions across reachable hosts.");
            empty.setTextColor(OPXY_SECONDARY);
            empty.setTextSize(12.5f);
            empty.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            sessionsContainer.addView(empty);
            return;
        }

        int maxShow = Math.min(12, snap.sessions.size());
        Typeface rowTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        for (int i = 0; i < maxShow; i++) {
            final FleetModels.SessionInfo s = snap.sessions.get(i);
            TextView row = new TextView(this);
            String hostTag = (s.host != null ? s.host : "local").toLowerCase(Locale.US);
            String title = FleetModels.statusGlyph(s.status) + " "
                    + s.displayTitle() + " · " + hostTag;
            if (s.attentionMessage != null && !s.attentionMessage.isEmpty()) {
                title += "\n   " + s.attentionMessage;
            }
            row.setText(title);
            row.setTextColor(s.needsAttention() ? OPXY_OCHRE : OPXY_INK);
            row.setTextSize(13f);
            row.setTypeface(rowTypeface);
            row.setFontFeatureSettings("tnum");
            int barColor = s.needsAttention() ? OPXY_OCHRE : resolveHostSpaceAccent(s.host);
            row.setBackground(createSignalStripDrawable(barColor));
            int padV = dp(10);
            row.setPadding(dp(14), padV, dp(12), padV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            row.setLayoutParams(lp);
            final String baseUrl = snap.activeBaseUrl;
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    SessionWindowActivity.launch(MainActivity.this, s, baseUrl);
                }
            });
            sessionsContainer.addView(row);
        }
    }

    private static int resolveHostSpaceAccent(String hostName) {
        String r = hostName != null ? hostName.trim().toLowerCase(Locale.US) : "";
        if (r.contains("workstation") || "bd".equals(r)) return OPXY_HOST_BD;
        if (r.contains("node3") || "a3".equals(r)) return OPXY_HOST_A3;
        if (r.contains("node1") || "a1".equals(r)) return OPXY_HOST_A1;
        if (r.contains("node2") || "a2".equals(r)) return OPXY_HOST_A2;
        if (r.contains("britton-air") || "air".equals(r)) return OPXY_HOST_AIR;
        if (r.contains("instantfill") || "ivm".equals(r)) return OPXY_HOST_IVM;
        return OPXY_VERMILION;
    }

    private GradientDrawable createSurfaceBox(int fillColor, int strokeColor, float radiusDp) {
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
        base.setColor(OPXY_KEYCAP);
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

    private void pullClipboard() {
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.pullClipboard(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (res.ok && res.json != null) {
                            String text = res.json.optString("text", "");
                            if (!text.isEmpty()) {
                                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                                if (cm != null) {
                                    cm.setPrimaryClip(ClipData.newPlainText("Rex Fleet", text));
                                }
                                toast("Pulled " + text.length() + " chars to Pixel clipboard");
                            } else {
                                toast("Fleet clipboard is empty");
                            }
                        } else {
                            toast("Pull failed: " + res.message);
                        }
                    }
                });
            }
        });
    }

    private void pushClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip()) {
            toast("Pixel clipboard is empty");
            return;
        }
        ClipData clip = cm.getPrimaryClip();
        if (clip == null || clip.getItemCount() == 0) {
            toast("Pixel clipboard is empty");
            return;
        }
        CharSequence seq = clip.getItemAt(0).coerceToText(this);
        final String text = seq != null ? seq.toString() : "";
        if (text.isEmpty()) {
            toast("Pixel clipboard is empty");
            return;
        }
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.pushClipboard(MainActivity.this, text);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        toast(res.ok ? ("Pushed " + text.length() + " chars to fleet") : ("Push failed: " + res.message));
                    }
                });
            }
        });
    }

    private void openHomeSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            return;
        } catch (Exception ignored) {}
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception e) {
            toast("Open Settings → Apps → Default apps → Home app");
        }
    }

    private void openAssistantSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
            return;
        } catch (Exception ignored) {}
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception e) {
            toast("Open Settings → Apps → Default apps → Digital assistant");
        }
    }

    private void requestRuntimePermissions(boolean includeBattery) {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO);
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
        }
        if (includeBattery) {
            PowerManager pm = getSystemService(PowerManager.class);
            if (pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName())) {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                    i.setData(Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception ignored) {}
            } else if (needed.isEmpty()) {
                toast("All permissions & battery exemption granted");
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
