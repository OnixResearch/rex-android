package ch.onixresearch.rexbridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Unified Teenage Engineering OP-XY matte black share & process-text sheet.
 * Pre-selects the top active/blocked Rex session and exposes 1-tap drop,
 * desktop Continuity beam/file-drop, and Fleet Clipboard Ring actions.
 */
public final class ProcessTextActivity extends Activity {
    private static final int MAX_UPLOAD_BYTES = 8 * 1024 * 1024;
    private static final int MAX_DROP_BYTES = 16 * 1024 * 1024;
    private static final int MAX_DOWNSCALE_EDGE = 2048;

    // Authentic OP-XY True Neutral Monochrome + Single TE Vermilion Trigger
    private static final int OPXY_BLACK = 0xFF000000;
    private static final int OPXY_SHEET = 0xFF0F0F0F;
    private static final int OPXY_SURFACE = 0xFF161616;
    private static final int OPXY_RAISED = 0xFF1E1E1E;
    private static final int OPXY_HAIRLINE = 0xFF242424;
    private static final int OPXY_BORDER_ACTIVE = 0xFF333333;
    private static final int OPXY_VERMILION = 0xFFFF4500;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_SECONDARY = 0xFF8A8A88;
    private static final int OPXY_MUTED = 0xFF555553;
    private static final int OPXY_RIPPLE = 0x22FFFFFF;
    private static final int OPXY_LIVE_GREEN = 0xFF2EBD6E;
    private static final int OPXY_OCHRE = 0xFFE5A93C;
    private static final int OPXY_ERROR_RED = 0xFFE53935;

    private EditText etSharedText;
    private TextView tvStatus;
    private LinearLayout sessionsContainer;
    private TextView btnPrimaryDrop;
    private TextView btnBeamDesktop;
    private TextView btnClipRingOrAspen;
    private TextView btnSpawnOmp;
    private TextView btnSpawnClaude;
    private TextView btnCancel;

    private Uri sharedImageUri;
    private String sharedImageName = "drop.bin";
    private String sharedMimeType = "application/octet-stream";
    private long sharedFileSizeBytes = -1L;
    private String sharedSubject = "";
    private String activeBaseUrl = "";
    private FleetModels.SessionInfo defaultTargetSession;
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent incomingIntent = getIntent();
        sharedImageUri = extractIncomingStreamUri(incomingIntent);
        String incomingText = extractIncomingText(incomingIntent);
        sharedSubject = extractIncomingSubject(incomingIntent);
        if (isImageShare()) {
            sharedMimeType = resolveMimeType(incomingIntent, sharedImageUri);
            sharedImageName = resolveDisplayName(sharedImageUri, sharedMimeType);
            sharedFileSizeBytes = resolveFileSizeBytes(sharedImageUri);
        }

        LinearLayout root = buildOpXySheet(incomingText);
        setContentView(root);
        configureDialogWindow();
        OpFonts.applyTree(this, root);

        wireActions();

        FleetModels.FleetSnapshot cached = FleetClient.getCachedSnapshot(this);
        if (cached != null) {
            renderSessions(cached, false);
        } else {
            updatePrimaryActionLabel();
        }

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.FleetSnapshot live = FleetClient.fetchStatus(ProcessTextActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (live != null) {
                            renderSessions(live, true);
                        } else if (FleetClient.getCachedSnapshot(ProcessTextActivity.this) == null) {
                            tvStatus.setText("Fleet offline · check Tailscale");
                            updatePrimaryActionLabel();
                        }
                    }
                });
            }
        });
    }

    private void configureDialogWindow() {
        Window w = getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(0x00000000));
        WindowManager.LayoutParams lp = w.getAttributes();
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int maxSheetW = dp(520);
        int targetW = Math.min(Math.max(dp(320), screenW - dp(24)), maxSheetW);
        lp.width = targetW;
        lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(12);
        w.setAttributes(lp);
    }

    private LinearLayout buildOpXySheet(String incomingText) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(createRoundedBox(OPXY_SHEET, OPXY_HAIRLINE, 20f));
        root.setPadding(dp(18), dp(14), dp(18), dp(16));

        // Subtle sheet handle
        View handle = new View(this);
        handle.setBackground(createRoundedBox(OPXY_BORDER_ACTIVE, 0, 999f));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(36), dp(3));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(12);
        root.addView(handle, handleLp);

        // Header row: Vermilion indicator dot + title + share kind badge
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        View dot = new View(this);
        dot.setBackground(createCircle(OPXY_VERMILION));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.setMarginEnd(dp(9));
        headerRow.addView(dot, dotLp);

        TextView titleTv = new TextView(this);
        titleTv.setText("Send to Rex");
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        titleTv.setTypeface(OpFonts.semiBold(this));
        titleTv.setLetterSpacing(-0.015f);
        headerRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView kindBadge = new TextView(this);
        kindBadge.setText(resolveKindBadgeLabel(incomingText));
        kindBadge.setTextColor(OPXY_SECONDARY);
        kindBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        kindBadge.setTypeface(OpFonts.medium(this));
        kindBadge.setBackground(createRoundedBox(OPXY_SURFACE, OPXY_HAIRLINE, 999f));
        kindBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        headerRow.addView(kindBadge);

        root.addView(headerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // File / Image attachment pill when sharing media
        if (isImageShare()) {
            LinearLayout mediaPill = new LinearLayout(this);
            mediaPill.setOrientation(LinearLayout.HORIZONTAL);
            mediaPill.setGravity(Gravity.CENTER_VERTICAL);
            mediaPill.setBackground(createRoundedBox(OPXY_BLACK, OPXY_HAIRLINE, 10f));
            mediaPill.setPadding(dp(12), dp(8), dp(12), dp(8));

            TextView fileNameTv = new TextView(this);
            fileNameTv.setText(sharedImageName);
            fileNameTv.setTextColor(OPXY_INK);
            fileNameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            fileNameTv.setTypeface(OpFonts.mono(this));
            fileNameTv.setSingleLine(true);
            fileNameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mediaPill.addView(fileNameTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView mimeTv = new TextView(this);
            String sizeLabel = formatByteSize(sharedFileSizeBytes);
            mimeTv.setText(sizeLabel.isEmpty() ? sharedMimeType : (sizeLabel + " · " + sharedMimeType));
            mimeTv.setTextColor(OPXY_SECONDARY);
            mimeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            mimeTv.setTypeface(OpFonts.regular(this));
            mimeTv.setSingleLine(true);
            mimeTv.setEllipsize(TextUtils.TruncateAt.END);
            mimeTv.setPadding(dp(8), 0, 0, 0);
            mediaPill.addView(mimeTv);

            LinearLayout.LayoutParams mediaLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mediaLp.topMargin = dp(10);
            root.addView(mediaPill, mediaLp);
        }

        // Editable text / URL / note well
        etSharedText = new EditText(this);
        etSharedText.setText(incomingText);
        etSharedText.setHint(isImageShare()
                ? ("Optional note with " + sharedImageName)
                : "Text or URL to send");
        etSharedText.setTextColor(OPXY_INK);
        etSharedText.setHintTextColor(OPXY_MUTED);
        etSharedText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        etSharedText.setTypeface(OpFonts.regular(this));
        etSharedText.setMinLines(2);
        etSharedText.setMaxLines(4);
        etSharedText.setGravity(Gravity.TOP | Gravity.START);
        etSharedText.setBackground(createRoundedBox(OPXY_SURFACE, OPXY_HAIRLINE, 12f));
        etSharedText.setPadding(dp(13), dp(10), dp(13), dp(10));
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        etLp.topMargin = dp(10);
        root.addView(etSharedText, etLp);

        // Single Vermilion Primary Trigger: Drop into active session
        btnPrimaryDrop = new TextView(this);
        btnPrimaryDrop.setGravity(Gravity.CENTER);
        btnPrimaryDrop.setSingleLine(true);
        btnPrimaryDrop.setEllipsize(TextUtils.TruncateAt.END);
        btnPrimaryDrop.setTextColor(OPXY_BLACK);
        btnPrimaryDrop.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        btnPrimaryDrop.setTypeface(OpFonts.semiBold(this));
        btnPrimaryDrop.setBackground(createRippleBox(OPXY_VERMILION, 0, 12f));
        btnPrimaryDrop.setPadding(dp(14), dp(11), dp(14), dp(11));
        btnPrimaryDrop.setClickable(true);
        btnPrimaryDrop.setFocusable(true);
        SpringAnimator.attachPressSpring(btnPrimaryDrop, 0.96f);
        LinearLayout.LayoutParams primaryLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        primaryLp.topMargin = dp(12);
        root.addView(btnPrimaryDrop, primaryLp);

        // Crisp 1-tap Continuity actions row
        LinearLayout continuityCol = new LinearLayout(this);
        continuityCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams contLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        contLp.topMargin = dp(8);
        root.addView(continuityCol, contLp);

        String sizeHint = formatByteSize(sharedFileSizeBytes);
        String dropHint = !sizeHint.isEmpty() ? ("File drop · " + sizeHint) : "File drop";
        String beamHint = isImageShare()
                ? dropHint
                : (isUrlText(incomingText) ? "URL handoff" : "Clipboard");
        btnBeamDesktop = buildSecondaryActionRow(
                isImageShare() ? "AirDrop → workstation" : "Beam to workstation",
                beamHint);
        continuityCol.addView(btnBeamDesktop);

        if (isImageShare()) {
            btnClipRingOrAspen = buildSecondaryActionRow("AirDrop → node3", dropHint);
        } else {
            btnClipRingOrAspen = buildSecondaryActionRow("Save to Fleet Clipboard Ring", "Sync");
        }
        LinearLayout.LayoutParams secondActionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        secondActionLp.topMargin = dp(6);
        continuityCol.addView(btnClipRingOrAspen, secondActionLp);

        // Sessions status header
        tvStatus = new TextView(this);
        tvStatus.setText("Loading active sessions…");
        tvStatus.setTextColor(OPXY_SECONDARY);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvStatus.setTypeface(OpFonts.medium(this));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(12);
        root.addView(tvStatus, stLp);

        // Pitch-black recessed session list well
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(createRoundedBox(OPXY_BLACK, OPXY_HAIRLINE, 12f));
        scroll.setPadding(dp(6), dp(6), dp(6), dp(6));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        sessionsContainer = new LinearLayout(this);
        sessionsContainer.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(sessionsContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(164));
        scrollLp.topMargin = dp(6);
        root.addView(scroll, scrollLp);

        // Quiet footer keycaps (+ OMP, + Claude for text, and Cancel)
        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footerLp.topMargin = dp(10);
        root.addView(footerRow, footerLp);

        btnSpawnOmp = buildFooterKeycap("+ OMP", OPXY_INK, OPXY_SURFACE, false);
        btnSpawnClaude = buildFooterKeycap("+ Claude", OPXY_INK, OPXY_SURFACE, false);
        btnCancel = buildFooterKeycap("Cancel", OPXY_SECONDARY, OPXY_SHEET, true);

        if (!isImageShare()) {
            footerRow.addView(btnSpawnOmp, weightedFooterLp(true));
            footerRow.addView(btnSpawnClaude, weightedFooterLp(true));
            LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
            footerRow.addView(btnCancel, cancelLp);
        } else {
            footerRow.addView(btnCancel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        }

        return root;
    }

    private LinearLayout.LayoutParams weightedFooterLp(boolean marginEnd) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        if (marginEnd) {
            lp.setMarginEnd(dp(6));
        }
        return lp;
    }

    private TextView buildSecondaryActionRow(String title, String trailingHint) {
        TextView btn = new TextView(this);
        btn.setText(formatActionLabel(title, trailingHint));
        btn.setTextColor(OPXY_INK);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(OpFonts.medium(this));
        btn.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setBackground(createRippleBox(OPXY_SURFACE, OPXY_HAIRLINE, 10f));
        btn.setPadding(dp(13), dp(8), dp(13), dp(8));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        SpringAnimator.attachPressSpring(btn, 0.96f);
        return btn;
    }

    private CharSequence formatActionLabel(String label, String hint) {
        if (hint == null || hint.isEmpty()) return label;
        android.text.SpannableStringBuilder ssb = new android.text.SpannableStringBuilder(label);
        int start = ssb.length();
        ssb.append(" · ").append(hint);
        ssb.setSpan(
                new android.text.style.ForegroundColorSpan(OPXY_SECONDARY),
                start, ssb.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ssb;
    }

    private TextView buildFooterKeycap(String label, int textColor, int fillColor, boolean quiet) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(OpFonts.medium(this));
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setBackground(createRippleBox(fillColor, OPXY_HAIRLINE, 10f));
        btn.setPadding(dp(14), dp(8), dp(14), dp(8));
        btn.setClickable(true);
        btn.setFocusable(true);
        if (quiet) {
            btn.setMinWidth(dp(76));
        }
        SpringAnimator.attachPressSpring(btn, 0.95f);
        return btn;
    }

    private void wireActions() {
        btnPrimaryDrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                if (defaultTargetSession != null) {
                    if (isImageShare()) {
                        uploadImageToSession(defaultTargetSession);
                    } else {
                        sendToSession(defaultTargetSession);
                    }
                } else if (!isImageShare()) {
                    spawnWithText("omp");
                } else {
                    Haptics.error(ProcessTextActivity.this);
                    Toast.makeText(ProcessTextActivity.this,
                            "No active Rex session available", Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnBeamDesktop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                if (isImageShare()) {
                    dropSharedFileToHost("workstation");
                } else {
                    beamSharedTextToDesktop("workstation");
                }
            }
        });

        btnClipRingOrAspen.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                if (isImageShare()) {
                    dropSharedFileToHost("node3");
                } else {
                    saveToFleetClipboardRing();
                }
            }
        });

        btnSpawnOmp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                spawnWithText("omp");
            }
        });

        btnSpawnClaude.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                spawnWithText("claude");
            }
        });

        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                finish();
            }
        });
    }

    private void updatePrimaryActionLabel() {
        if (btnPrimaryDrop == null) return;
        if (defaultTargetSession != null) {
            String hostShort = shortHostName(defaultTargetSession.resolvedHostName(activeBaseUrl),
                    defaultTargetSession.hostSlug(activeBaseUrl));
            btnPrimaryDrop.setText("Drop into " + defaultTargetSession.cleanTitle() + " · " + hostShort);
            btnPrimaryDrop.setEnabled(!busy);
            btnPrimaryDrop.setAlpha(busy ? 0.55f : 1f);
        } else if (isImageShare()) {
            btnPrimaryDrop.setText("No active session");
            btnPrimaryDrop.setEnabled(false);
            btnPrimaryDrop.setAlpha(0.45f);
        } else {
            btnPrimaryDrop.setText("Spawn OMP session");
            btnPrimaryDrop.setEnabled(!busy);
            btnPrimaryDrop.setAlpha(busy ? 0.55f : 1f);
        }
    }

    private void setActionControlsBusy(boolean isBusy) {
        busy = isBusy;
        updatePrimaryActionLabel();
        if (btnBeamDesktop != null) {
            btnBeamDesktop.setEnabled(!isBusy);
            btnBeamDesktop.setAlpha(isBusy ? 0.55f : 1f);
        }
        if (btnClipRingOrAspen != null) {
            btnClipRingOrAspen.setEnabled(!isBusy);
            btnClipRingOrAspen.setAlpha(isBusy ? 0.55f : 1f);
        }
        if (btnSpawnOmp != null) {
            btnSpawnOmp.setEnabled(!isBusy);
        }
        if (btnSpawnClaude != null) {
            btnSpawnClaude.setEnabled(!isBusy);
        }
    }

    private void dropSharedFileToHost(final String targetHost) {
        if (busy || sharedImageUri == null) return;
        setActionControlsBusy(true);
        tvStatus.setText("Dropping " + sharedImageName + " → " + targetHost + "…");

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] bytes;
                    String outName = sharedImageName;
                    String outMime = sharedMimeType;
                    try {
                        bytes = readUriBytesBounded(sharedImageUri, MAX_DROP_BYTES);
                    } catch (IllegalArgumentException tooBig) {
                        if (outMime != null && outMime.startsWith("image/")) {
                            bytes = downscaleImageBounded(sharedImageUri, MAX_DROP_BYTES);
                            if (bytes == null) {
                                finishActionError("Image exceeds 16 MB limit");
                                return;
                            }
                            outMime = "image/jpeg";
                            if (!outName.toLowerCase(Locale.US).endsWith(".jpg")
                                    && !outName.toLowerCase(Locale.US).endsWith(".jpeg")) {
                                int dot = outName.lastIndexOf('.');
                                outName = (dot > 0 ? outName.substring(0, dot) : outName) + ".jpg";
                            }
                        } else {
                            finishActionError("File exceeds 16 MB limit");
                            return;
                        }
                    } catch (OutOfMemoryError oom) {
                        finishActionError("File too large for device memory");
                        return;
                    } catch (Throwable e) {
                        finishActionError("Could not read shared file");
                        return;
                    }

                    if (bytes == null || bytes.length == 0) {
                        finishActionError("Shared file was empty");
                        return;
                    }

                    final String finalName = outName;
                    final FleetModels.ActionResult res = ContinuityClient.dropFileToHost(
                            ProcessTextActivity.this, targetHost, finalName, outMime, bytes);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setActionControlsBusy(false);
                            if (isFinishing() || isDestroyed()) return;
                            if (res != null && res.ok) {
                                Haptics.approve(ProcessTextActivity.this);
                                Toast.makeText(ProcessTextActivity.this,
                                        "Dropped " + finalName + " → " + targetHost,
                                        Toast.LENGTH_SHORT).show();
                                finish();
                            } else {
                                Haptics.error(ProcessTextActivity.this);
                                String err = (res != null && res.message != null && !res.message.isEmpty())
                                        ? res.message : "network error";
                                tvStatus.setText("Drop to " + targetHost + " failed: " + err);
                                Toast.makeText(ProcessTextActivity.this,
                                        "Drop to " + targetHost + " failed: " + err,
                                        Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                } catch (OutOfMemoryError oom) {
                    finishActionError("File too large for device memory");
                } catch (Throwable t) {
                    String msg = (t.getMessage() != null && !t.getMessage().isEmpty())
                            ? t.getMessage() : "unexpected error";
                    finishActionError("Drop failed: " + msg);
                }
            }
        });
    }

    private void beamSharedTextToDesktop(final String targetHost) {
        if (busy) return;
        final String text = etSharedText.getText().toString().trim();
        if (text.isEmpty()) {
            Haptics.error(this);
            Toast.makeText(this, "Text is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        final boolean isUrl = isUrlText(text);
        final String kind = isUrl ? "url" : "text";
        setActionControlsBusy(true);
        tvStatus.setText(isUrl
                ? ("Beaming URL → " + targetHost + "…")
                : ("Beaming clipboard → " + targetHost + "…"));

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = ContinuityClient.pushClipboardToHost(
                        ProcessTextActivity.this, targetHost, text, "text/plain", kind);
                if (isUrl && res != null && res.ok) {
                    String linkTitle = !sharedSubject.isEmpty() ? sharedSubject : text;
                    ContinuityClient.pushPresenceAsync(
                            ProcessTextActivity.this,
                            "url",
                            linkTitle,
                            targetHost,
                            text,
                            targetHost,
                            null,
                            null);
                }
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        setActionControlsBusy(false);
                        if (isFinishing() || isDestroyed()) return;
                        if (res != null && res.ok) {
                            Haptics.approve(ProcessTextActivity.this);
                            Toast.makeText(ProcessTextActivity.this,
                                    isUrl ? ("Beamed URL → " + targetHost)
                                            : ("Beamed to " + targetHost + " clipboard"),
                                    Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Haptics.error(ProcessTextActivity.this);
                            String err = (res != null && res.message != null && !res.message.isEmpty())
                                    ? res.message : "fleet offline";
                            tvStatus.setText("Beam to " + targetHost + " failed: " + err);
                            Toast.makeText(ProcessTextActivity.this,
                                    "Beam failed: " + err, Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void saveToFleetClipboardRing() {
        if (busy) return;
        final String text = etSharedText.getText().toString().trim();
        if (text.isEmpty()) {
            Haptics.error(this);
            Toast.makeText(this, "Text is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        final boolean isOtp = ContinuityClient.extractOtpCode(sharedSubject, text) != null;
        setActionControlsBusy(true);
        tvStatus.setText("Saving to Fleet Clipboard Ring…");

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final boolean ok = ContinuityClient.pushClipboard(ProcessTextActivity.this, text, isOtp);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        setActionControlsBusy(false);
                        if (isFinishing() || isDestroyed()) return;
                        if (ok) {
                            Haptics.approve(ProcessTextActivity.this);
                            Toast.makeText(ProcessTextActivity.this,
                                    "Saved to Fleet Clipboard Ring", Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Haptics.error(ProcessTextActivity.this);
                            tvStatus.setText("Clipboard ring sync failed · fleet offline");
                            Toast.makeText(ProcessTextActivity.this,
                                    "Clipboard ring sync failed", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private byte[] downscaleImageBounded(Uri uri, int maxBytes) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > MAX_DOWNSCALE_EDGE) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                bmp = BitmapFactory.decodeStream(is, null, opts);
            }
            if (bmp == null) return null;
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
                byte[] encoded = out.toByteArray();
                return (encoded.length > 0 && encoded.length <= maxBytes) ? encoded : null;
            } finally {
                bmp.recycle();
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean isImageShare() {
        return sharedImageUri != null;
    }

    private static boolean isUrlText(String text) {
        if (text == null) return false;
        String lower = text.trim().toLowerCase(Locale.US);
        return (lower.startsWith("http://") || lower.startsWith("https://"))
                && !lower.contains(" ") && !lower.contains("\n");
    }

    private String resolveKindBadgeLabel(String incomingText) {
        if (isImageShare()) {
            return classifyStreamBadgeLabel(sharedMimeType);
        }
        if (isUrlText(incomingText)) {
            return "Link";
        }
        return "Text";
    }

    public static String classifyStreamBadgeLabel(String mime) {
        if (mime == null) return "File";
        String lower = mime.trim().toLowerCase(Locale.US);
        if (lower.startsWith("image/")) return "Image";
        if (lower.startsWith("video/")) return "Video";
        if (lower.startsWith("audio/")) return "Audio";
        if ("application/pdf".equals(lower)) return "PDF";
        if (lower.contains("zip") || lower.contains("tar") || lower.contains("gzip")) return "Archive";
        return "File";
    }

    public static String formatByteSize(long bytes) {
        if (bytes < 0L) return "";
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private static String extractIncomingText(Intent intent) {
        if (intent == null) return "";
        CharSequence processText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        if (processText != null && processText.length() > 0) {
            return processText.toString().trim();
        }
        String sendText = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (sendText != null && !sendText.trim().isEmpty()) {
            return sendText.trim();
        }
        ClipData clip = intent.getClipData();
        if (clip != null && clip.getItemCount() > 0) {
            CharSequence clipText = clip.getItemAt(0).getText();
            if (clipText != null && !clipText.toString().trim().isEmpty()) {
                return clipText.toString().trim();
            }
        }
        return "";
    }

    private static String extractIncomingSubject(Intent intent) {
        if (intent == null) return "";
        String subj = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        return subj != null ? subj.trim() : "";
    }

    private static Uri extractIncomingStreamUri(Intent intent) {
        if (intent == null) return null;
        String action = intent.getAction();
        if (!Intent.ACTION_SEND.equals(action) && !Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            return null;
        }

        Uri streamUri = null;
        if (Intent.ACTION_SEND.equals(action)) {
            if (Build.VERSION.SDK_INT >= 33) {
                streamUri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                streamUri = getLegacyStreamUri(intent);
            }
        } else {
            ArrayList<Uri> list = getStreamUriList(intent);
            if (list != null && !list.isEmpty()) {
                streamUri = list.get(0);
            }
        }

        if (streamUri == null) {
            ClipData clip = intent.getClipData();
            if (clip != null && clip.getItemCount() > 0) {
                streamUri = clip.getItemAt(0).getUri();
            }
        }
        if (streamUri == null) {
            Uri dataUri = intent.getData();
            if (dataUri != null) {
                String scheme = dataUri.getScheme();
                if ("content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)) {
                    streamUri = dataUri;
                }
            }
        }
        return streamUri;
    }

    private static ArrayList<Uri> getStreamUriList(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri.class);
        }
        return getLegacyStreamUriList(intent);
    }

    @SuppressWarnings("deprecation")
    private static Uri getLegacyStreamUri(Intent intent) {
        return intent.getParcelableExtra(Intent.EXTRA_STREAM);
    }

    @SuppressWarnings("deprecation")
    private static ArrayList<Uri> getLegacyStreamUriList(Intent intent) {
        return intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
    }

    private String resolveMimeType(Intent intent, Uri uri) {
        String mime = null;
        if (uri != null) {
            try {
                mime = getContentResolver().getType(uri);
            } catch (Exception ignored) {}
        }
        if ((mime == null || mime.trim().isEmpty() || "*/*".equals(mime.trim())) && intent != null) {
            mime = intent.getType();
        }
        if (mime == null || mime.trim().isEmpty() || "*/*".equals(mime.trim())) {
            return "application/octet-stream";
        }
        return mime.trim();
    }

    private static FleetModels.SessionInfo pickDefaultTargetSession(FleetModels.FleetSnapshot snap) {
        if (snap == null || snap.sessions == null || snap.sessions.isEmpty()) return null;
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (s != null && ("blocked".equalsIgnoreCase(s.status) || "working".equalsIgnoreCase(s.status))) {
                return s;
            }
        }
        for (FleetModels.SessionInfo s : snap.sessions) {
            if (s != null && s.needsAttention()) {
                return s;
            }
        }
        return snap.sessions.get(0);
    }

    private void renderSessions(FleetModels.FleetSnapshot snap, boolean live) {
        sessionsContainer.removeAllViews();
        activeBaseUrl = snap != null && snap.activeBaseUrl != null ? snap.activeBaseUrl : "";
        defaultTargetSession = pickDefaultTargetSession(snap);
        updatePrimaryActionLabel();

        if (snap == null || snap.sessions.isEmpty()) {
            tvStatus.setText(isImageShare()
                    ? "No active sessions · beam to desktop above"
                    : "No active sessions · beam or spawn below");
            return;
        }

        tvStatus.setText("Active sessions · " + (live ? "Live" : "Cached")
                + " (" + snap.sessions.size() + ")");

        String defaultKey = defaultTargetSession != null ? defaultTargetSession.uniqueKey() : "";
        for (final FleetModels.SessionInfo s : snap.sessions) {
            if (s == null) continue;
            boolean isSelected = defaultKey.equals(s.uniqueKey());
            sessionsContainer.addView(buildSessionRow(s, isSelected));
        }
    }

    private View buildSessionRow(final FleetModels.SessionInfo s, boolean isSelected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(createRippleBox(
                isSelected ? OPXY_RAISED : OPXY_SURFACE,
                isSelected ? OPXY_BORDER_ACTIVE : OPXY_HAIRLINE,
                9f));
        row.setPadding(dp(11), dp(9), dp(11), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(5);
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setFocusable(true);

        View led = new View(this);
        led.setBackground(createCircle(statusLedColor(s.status)));
        LinearLayout.LayoutParams ledLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        ledLp.setMarginEnd(dp(9));
        row.addView(led, ledLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleTv = new TextView(this);
        titleTv.setText(s.cleanTitle());
        titleTv.setTextColor(OPXY_INK);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleTv.setTypeface(isSelected ? OpFonts.semiBold(this) : OpFonts.medium(this));
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleTv);

        String hostShort = shortHostName(s.resolvedHostName(activeBaseUrl), s.hostSlug(activeBaseUrl));
        TextView subTv = new TextView(this);
        subTv.setText(hostShort + " · " + (s.status != null ? s.status : "idle"));
        subTv.setTextColor(s.needsAttention() ? OPXY_OCHRE : OPXY_SECONDARY);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        subTv.setTypeface(OpFonts.regular(this));
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subTv);

        row.addView(textCol);

        if (isSelected) {
            TextView tag = new TextView(this);
            tag.setText("Active");
            tag.setTextColor(OPXY_VERMILION);
            tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            tag.setTypeface(OpFonts.medium(this));
            tag.setPadding(dp(8), dp(2), dp(2), dp(2));
            row.addView(tag);
        }

        SpringAnimator.attachPressSpring(row, 0.97f);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ProcessTextActivity.this);
                if (isImageShare()) {
                    uploadImageToSession(s);
                } else {
                    sendToSession(s);
                }
            }
        });
        return row;
    }

    private int statusLedColor(String status) {
        if (status == null) return OPXY_MUTED;
        switch (status.toLowerCase(Locale.US)) {
            case "blocked":
                return OPXY_OCHRE;
            case "error":
                return OPXY_ERROR_RED;
            case "working":
                return OPXY_LIVE_GREEN;
            default:
                return OPXY_MUTED;
        }
    }

    private static String shortHostName(String resolved, String slug) {
        String s = slug != null ? slug.trim().toLowerCase(Locale.US) : "";
        String r = resolved != null ? resolved.trim().toLowerCase(Locale.US) : "";
        int dot = r.indexOf('.');
        if (dot > 0) {
            r = r.substring(0, dot);
        }
        if ("bd".equals(s) || "workstation".equals(r) || "desktop".equals(r) || "local".equals(r)) {
            return "desktop";
        }
        if ("a3".equals(s) || r.startsWith("node3")) return "node3";
        if ("a1".equals(s) || r.startsWith("node1")) return "node1";
        if ("a2".equals(s) || r.startsWith("node2")) return "node2";
        if ("air".equals(s) || "britton-air".equals(r)) return "air";
        if ("if".equals(s) || "instantfill-vm".equals(r)) return "instantfill";
        if (!r.isEmpty()) return r;
        return !s.isEmpty() ? s : "desktop";
    }

    private void uploadImageToSession(final FleetModels.SessionInfo session) {
        if (busy || sharedImageUri == null) return;
        setActionControlsBusy(true);
        final String caption = etSharedText.getText().toString().trim();
        tvStatus.setText("Uploading " + sharedImageName + " → " + session.cleanTitle() + "…");

        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                byte[] bytes;
                String outName = sharedImageName;
                try {
                    bytes = readUriBytesBounded(sharedImageUri, MAX_UPLOAD_BYTES);
                } catch (IllegalArgumentException tooBig) {
                    if (sharedMimeType != null && sharedMimeType.startsWith("image/")) {
                        bytes = downscaleImageBounded(sharedImageUri, MAX_UPLOAD_BYTES);
                        if (bytes == null) {
                            finishActionError("Image exceeds 8 MB limit");
                            return;
                        }
                        if (!outName.toLowerCase(Locale.US).endsWith(".jpg")
                                && !outName.toLowerCase(Locale.US).endsWith(".jpeg")) {
                            int dot = outName.lastIndexOf('.');
                            outName = (dot > 0 ? outName.substring(0, dot) : outName) + ".jpg";
                        }
                    } else {
                        finishActionError("File exceeds 8 MB limit");
                        return;
                    }
                } catch (Exception e) {
                    finishActionError("Could not read shared file");
                    return;
                }

                if (bytes == null || bytes.length == 0) {
                    finishActionError("Shared file was empty");
                    return;
                }

                final String finalName = outName;
                final FleetModels.ActionResult res = FleetClient.uploadFile(
                        ProcessTextActivity.this, session.host, session.id, finalName, bytes);

                String injectedPath = "";
                if (res.ok && res.json != null) {
                    injectedPath = extractRemotePath(res.json);
                    boolean serverInjected = res.json.optBoolean("injected", false);
                    if (!injectedPath.isEmpty() && !serverInjected) {
                        if (!caption.isEmpty()) {
                            FleetClient.sendTextInput(
                                    ProcessTextActivity.this, session.host, session.id,
                                    caption + " " + injectedPath);
                        } else {
                            FleetClient.sendRawKeys(
                                    ProcessTextActivity.this, session.host, session.id,
                                    injectedPath + " ");
                        }
                    } else if (!caption.isEmpty()) {
                        FleetClient.sendTextInput(
                                ProcessTextActivity.this, session.host, session.id, caption);
                    }
                }

                final String finalPath = injectedPath;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        setActionControlsBusy(false);
                        if (isFinishing() || isDestroyed()) return;
                        if (res.ok) {
                            Haptics.approve(ProcessTextActivity.this);
                            String msg = !finalPath.isEmpty()
                                    ? ("Dropped into " + session.cleanTitle() + ": " + finalPath)
                                    : ("Uploaded " + finalName + " → " + session.cleanTitle());
                            Toast.makeText(ProcessTextActivity.this, msg, Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Haptics.error(ProcessTextActivity.this);
                            tvStatus.setText("Upload failed: " + res.message);
                        }
                    }
                });
            }
        });
    }

    private void finishActionError(final String message) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                setActionControlsBusy(false);
                if (isFinishing() || isDestroyed()) return;
                Haptics.error(ProcessTextActivity.this);
                tvStatus.setText(message);
                Toast.makeText(ProcessTextActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private long resolveFileSizeBytes(Uri uri) {
        if (uri == null) return -1L;
        try (Cursor c = getContentResolver().query(
                uri, new String[] { OpenableColumns.SIZE }, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !c.isNull(idx)) {
                    long sz = c.getLong(idx);
                    if (sz >= 0L) return sz;
                }
            }
        } catch (Exception ignored) {}
        try (android.content.res.AssetFileDescriptor afd =
                     getContentResolver().openAssetFileDescriptor(uri, "r")) {
            if (afd != null && afd.getLength() >= 0L) {
                return afd.getLength();
            }
        } catch (Exception ignored) {}
        return -1L;
    }

    private String resolveDisplayName(Uri uri, String fallbackMime) {
        if (uri == null) return "drop.bin";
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
        String lastSeg = uri.getLastPathSegment();
        if (lastSeg != null) {
            String trimmed = lastSeg.trim();
            int slash = trimmed.lastIndexOf('/');
            if (slash >= 0) {
                trimmed = trimmed.substring(slash + 1).trim();
            }
            if (!trimmed.isEmpty() && trimmed.contains(".") && !trimmed.contains(":")) {
                return trimmed;
            }
        }
        String mime = fallbackMime;
        if (mime == null || mime.isEmpty()) {
            try {
                mime = getContentResolver().getType(uri);
            } catch (Exception ignored) {}
        }
        if (mime != null) {
            String lower = mime.toLowerCase(Locale.US);
            if (lower.contains("jpeg") || lower.contains("jpg")) return "screenshot.jpg";
            if (lower.contains("webp")) return "screenshot.webp";
            if (lower.contains("gif")) return "screenshot.gif";
            if (lower.startsWith("image/")) return "screenshot.png";
            if (lower.contains("pdf")) return "document.pdf";
            if (lower.startsWith("video/")) return "video.mp4";
            if (lower.startsWith("audio/")) return "audio.mp3";
            if (lower.contains("zip")) return "archive.zip";
            if (lower.contains("json")) return "data.json";
            if (lower.startsWith("text/")) return "note.txt";
        }
        return "drop.bin";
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
        String[] keys = new String[] { "path", "remote_path", "file_path", "file" };
        for (String k : keys) {
            String v = json.optString(k, "").trim();
            if (!v.isEmpty()) return v;
        }
        return "";
    }

    private void sendToSession(final FleetModels.SessionInfo session) {
        if (busy) return;
        final String text = etSharedText.getText().toString().trim();
        if (text.isEmpty()) {
            Haptics.error(this);
            Toast.makeText(this, "Text is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        setActionControlsBusy(true);
        tvStatus.setText("Sending to " + session.cleanTitle() + "…");
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.sendTextInput(
                        ProcessTextActivity.this, session.host, session.id, text);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        setActionControlsBusy(false);
                        if (isFinishing() || isDestroyed()) return;
                        if (res.ok) {
                            Haptics.approve(ProcessTextActivity.this);
                            Toast.makeText(ProcessTextActivity.this,
                                    "Sent to " + session.cleanTitle(), Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Haptics.error(ProcessTextActivity.this);
                            tvStatus.setText("Send failed: " + res.message);
                        }
                    }
                });
            }
        });
    }

    private void spawnWithText(final String agent) {
        if (busy) return;
        final String prompt = etSharedText.getText().toString().trim();
        if (prompt.isEmpty()) {
            Haptics.error(this);
            Toast.makeText(this, "Text is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        setActionControlsBusy(true);
        tvStatus.setText("Spawning " + agent + "…");
        FleetClient.runAsync(new Runnable() {
            @Override
            public void run() {
                final FleetModels.ActionResult res = FleetClient.spawnSession(
                        ProcessTextActivity.this, "auto", agent, null, null, prompt);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        setActionControlsBusy(false);
                        if (isFinishing() || isDestroyed()) return;
                        if (res.ok) {
                            Haptics.approve(ProcessTextActivity.this);
                            Toast.makeText(ProcessTextActivity.this,
                                    "Spawned " + agent + " session", Toast.LENGTH_SHORT).show();
                            finish();
                        } else {
                            Haptics.error(ProcessTextActivity.this);
                            tvStatus.setText("Spawn failed: " + res.message);
                        }
                    }
                });
            }
        });
    }

    // -------------------------------------------------------------------------
    // OP-XY Surface & Geometry Helpers
    // -------------------------------------------------------------------------

    private GradientDrawable createRoundedBox(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fillColor);
        d.setCornerRadius(radiusDp * getResources().getDisplayMetrics().density);
        if (strokeColor != 0) {
            d.setStroke(Math.max(1, dp(1)), strokeColor);
        }
        return d;
    }

    private Drawable createRippleBox(int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable content = createRoundedBox(fillColor, strokeColor, radiusDp);
        GradientDrawable mask = createRoundedBox(0xFFFFFFFF, 0, radiusDp);
        return new RippleDrawable(ColorStateList.valueOf(OPXY_RIPPLE), content, mask);
    }

    private GradientDrawable createCircle(int fillColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fillColor);
        return d;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
