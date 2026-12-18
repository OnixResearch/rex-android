package ch.onixresearch.rexbridge;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Calm OP-XY matte black bottom sheet (#101010, 20dp top corners, Swiss sans typography,
 * circular icon wells, and vermilion pill primary action).
 */
public final class M3BottomSheet {
    private static final float SHEET_ENTRY_STIFFNESS = 360f;
    private static final float SHEET_ENTRY_DAMPING = 0.80f;

    // Pure Neutral Monochrome OP-XY Palette
    private static final int OPXY_BLACK = 0xFF000000;
    private static final int OPXY_SHEET = 0xFF101010;
    private static final int OPXY_ROW = 0xFF151515;
    private static final int OPXY_WELL = 0xFF1A1A1A;
    private static final int OPXY_ACTIVE_PILL = 0xFF1E1E1E;
    private static final int OPXY_HAIRLINE = 0xFF242424;
    private static final int OPXY_HANDLE = 0xFF333333;
    private static final int OPXY_RIM = 0xFF383838;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_SECONDARY = 0xFF8A8A88;
    private static final int OPXY_MUTED = 0xFF555553;
    private static final int OPXY_RIPPLE = 0x22FFFFFF;

    // Signature Vermilion + Subtle Hardware LEDs
    private static final int OPXY_ORANGE = 0xFFFF4500;
    private static final int OPXY_GREEN = 0xFF2EBD6E;
    private static final int OPXY_OCHRE = 0xFFE5A93C;
    private static final int OPXY_RED = 0xFFE53935;
    private static final int OPXY_STEEL = 0xFF7890A8;

    private static final String[] SPAWN_HOSTS = new String[] {
            "workstation", "node3", "node1", "node2", "britton-air", "instantfill-vm"
    };
    private static final String[] SPAWN_AGENTS = new String[] {
            "omp", "claude", "codex", "agy"
    };
    private static final String DEFAULT_CWD = "~/git/onix-core";

    public static final class ActionItem {
        public final String title;
        public final String subtitle; // nullable
        public final int iconRes;     // 0 if none
        public final int tintColorRes; // 0 for default Ink
        public final Runnable onClick;

        public ActionItem(String title, String subtitle, int iconRes, int tintColorRes, Runnable onClick) {
            this.title = title;
            this.subtitle = subtitle;
            this.iconRes = iconRes;
            this.tintColorRes = tintColorRes;
            this.onClick = onClick;
        }
    }

    public interface SpawnCallback {
        void onSpawn(String host, String agent, String cwd);
    }

    private M3BottomSheet() {}

    public static void showActions(Context ctx, String title, String subtitle, List<ActionItem> items) {
        if (ctx == null) return;

        final Dialog dialog = createBottomDialog(ctx, false);
        LinearLayout sheet = createSheetContainer(ctx, title, subtitle);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        if (items != null) {
            for (final ActionItem item : items) {
                if (item == null) continue;
                list.addView(buildActionRow(ctx, dialog, item));
            }
        }

        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(ctx, 12);
        sheet.addView(scroll, scrollLp);

        presentSheet(ctx, dialog, sheet);
    }

    public static void showSpawnSheet(Context ctx, final SpawnCallback callback) {
        if (ctx == null) return;

        final Dialog dialog = createBottomDialog(ctx, true);
        LinearLayout sheet = createSheetContainer(
                ctx,
                "New session",
                "Start an agent session on a fleet host");

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        final int[] selectedHost = new int[] { 0 };
        final int[] selectedAgent = new int[] { 0 };

        // 1. Host strip
        body.addView(buildSectionLabel(ctx, "Host", dp(ctx, 14)));
        body.addView(buildChipStrip(ctx, SPAWN_HOSTS, selectedHost, true));

        // 2. Agent strip
        body.addView(buildSectionLabel(ctx, "Agent", dp(ctx, 16)));
        body.addView(buildChipStrip(ctx, SPAWN_AGENTS, selectedAgent, false));

        // 3. Working directory input
        body.addView(buildSectionLabel(ctx, "Working directory", dp(ctx, 16)));
        final EditText cwdInput = new EditText(ctx);
        cwdInput.setBackground(createRoundedDrawable(ctx, OPXY_ROW, OPXY_HAIRLINE, 12f));
        cwdInput.setText(DEFAULT_CWD);
        cwdInput.setHint("~/git/onix-core");
        cwdInput.setTextColor(OPXY_INK);
        cwdInput.setHintTextColor(OPXY_MUTED);
        cwdInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cwdInput.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        cwdInput.setSingleLine(true);
        cwdInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        cwdInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        cwdInput.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        cwdInput.setMinimumHeight(dp(ctx, 46));
        if (cwdInput.getText() != null) {
            cwdInput.setSelection(cwdInput.getText().length());
        }
        LinearLayout.LayoutParams cwdLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        body.addView(cwdInput, cwdLp);

        final Runnable submitAction = new Runnable() {
            @Override
            public void run() {
                Haptics.click(ctx);
                String host = SPAWN_HOSTS[selectedHost[0]];
                String agent = SPAWN_AGENTS[selectedAgent[0]];
                CharSequence raw = cwdInput.getText();
                String trimmed = raw != null ? raw.toString().trim() : "";
                String cwd = trimmed.isEmpty() ? "~" : trimmed;
                dialog.dismiss();
                if (callback != null) {
                    callback.onSpawn(host, agent, cwd);
                }
            }
        };

        cwdInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_UP)) {
                    submitAction.run();
                    return true;
                }
                return false;
            }
        });

        // 4. Clean vermilion rounded-pill primary button
        TextView spawnBtn = new TextView(ctx);
        spawnBtn.setText("Spawn session");
        spawnBtn.setGravity(Gravity.CENTER);
        spawnBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        spawnBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        spawnBtn.setTextColor(OPXY_BLACK);
        spawnBtn.setBackground(createPrimaryPillDrawable(ctx));
        spawnBtn.setClickable(true);
        spawnBtn.setFocusable(true);
        SpringAnimator.attachPressSpring(spawnBtn, 0.96f);
        spawnBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitAction.run();
            }
        });

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(ctx, 48));
        btnLp.topMargin = dp(ctx, 20);
        body.addView(spawnBtn, btnLp);

        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        sheet.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        presentSheet(ctx, dialog, sheet);
    }

    private static Dialog createBottomDialog(Context ctx, boolean withImeInput) {
        Dialog dialog = new Dialog(ctx, R.style.Theme_RexBridge_Dialog);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);

        Window w = dialog.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            w.setBackgroundDrawable(new ColorDrawable(0x00000000));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.BOTTOM;
            w.setAttributes(lp);
            if (withImeInput) {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                        | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN);
            } else {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
            }
        }
        return dialog;
    }

    private static LinearLayout createSheetContainer(Context ctx, String title, String subtitle) {
        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(createSheetBackground(ctx));
        sheet.setElevation(dp(ctx, 12));

        final int padH = dp(ctx, 18);
        final int padTop = dp(ctx, 10);
        final int padBottom = dp(ctx, 18);
        sheet.setPadding(padH, padTop, padH, padBottom);

        sheet.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int mask = WindowInsets.Type.navigationBars()
                        | WindowInsets.Type.ime()
                        | WindowInsets.Type.displayCutout();
                Insets bars = insets.getInsets(mask);
                v.setPadding(
                        padH + bars.left,
                        padTop,
                        padH + bars.right,
                        padBottom + bars.bottom);
                return insets;
            }
        });

        // Subtle neutral drag handle (#333333 — never orange)
        View handle = new View(ctx);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setShape(GradientDrawable.RECTANGLE);
        handleBg.setCornerRadius(dp(ctx, 2));
        handleBg.setColor(OPXY_HANDLE);
        handle.setBackground(handleBg);
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.bottomMargin = dp(ctx, 16);
        sheet.addView(handle, handleLp);

        // Calm 18sp sans-serif-medium sentence-case title
        if (title != null && !title.trim().isEmpty()) {
            TextView titleView = new TextView(ctx);
            titleView.setText(title.trim());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            titleView.setTextColor(OPXY_INK);
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            sheet.addView(titleView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Optional calm subtitle
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView subView = new TextView(ctx);
            subView.setText(subtitle.trim());
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            subView.setTextColor(OPXY_SECONDARY);
            subView.setMaxLines(2);
            subView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(ctx, 3);
            sheet.addView(subView, subLp);
        }

        // Subtle 1dp horizontal hairline below header
        View divider = new View(ctx);
        divider.setBackgroundColor(OPXY_HAIRLINE);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(ctx, 1)));
        divLp.topMargin = dp(ctx, 14);
        sheet.addView(divider, divLp);

        return sheet;
    }

    private static View buildActionRow(final Context ctx, final Dialog dialog, final ActionItem item) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, 56));
        row.setBackground(createRippleDrawable(ctx, OPXY_ROW, 0, 14f));
        row.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        row.setClickable(true);
        row.setFocusable(true);
        SpringAnimator.attachPressSpring(row, 0.97f);

        int resolvedTint = mapTintToOpxyColor(ctx, item.tintColorRes);

        if (item.iconRes != 0) {
            FrameLayout iconWell = new FrameLayout(ctx);
            GradientDrawable wellBg = new GradientDrawable();
            wellBg.setShape(GradientDrawable.OVAL);
            wellBg.setColor(OPXY_WELL);
            iconWell.setBackground(wellBg);
            LinearLayout.LayoutParams wellLp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38));
            wellLp.rightMargin = dp(ctx, 14);

            ImageView iv = new ImageView(ctx);
            iv.setImageResource(item.iconRes);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageTintList(ColorStateList.valueOf(resolvedTint));
            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18));
            ivLp.gravity = Gravity.CENTER;
            iconWell.addView(iv, ivLp);

            row.addView(iconWell, wellLp);
        }

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(ctx);
        titleView.setText(item.title != null ? item.title : "");
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        titleView.setTextColor(resolvedTint);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (item.subtitle != null && !item.subtitle.trim().isEmpty()) {
            TextView subView = new TextView(ctx);
            subView.setText(item.subtitle);
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subView.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            subView.setTextColor(OPXY_SECONDARY);
            subView.setMaxLines(2);
            subView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(ctx, 2);
            textCol.addView(subView, subLp);
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f);
        row.addView(textCol, colLp);

        TextView chevron = new TextView(ctx);
        chevron.setText("›");
        chevron.setTextColor(OPXY_MUTED);
        chevron.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        chevron.setPadding(dp(ctx, 8), 0, 0, 0);
        row.addView(chevron);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Haptics.click(ctx);
                dialog.dismiss();
                if (item.onClick != null) {
                    item.onClick.run();
                }
            }
        });

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(ctx, 8);
        row.setLayoutParams(rowLp);
        return row;
    }

    private static TextView buildSectionLabel(Context ctx, String label, int topMarginPx) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(OPXY_SECONDARY);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginPx;
        lp.bottomMargin = dp(ctx, 8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private static HorizontalScrollView buildChipStrip(
            final Context ctx,
            final String[] options,
            final int[] selectedIndex,
            final boolean withHostLed) {
        HorizontalScrollView hsv = new HorizontalScrollView(ctx);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        final LinearLayout[] chips = new LinearLayout[options.length];
        final TextView[] labels = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(ctx, 14), 0, dp(ctx, 14), 0);
            chip.setClickable(true);
            chip.setFocusable(true);

            if (withHostLed) {
                View led = new View(ctx);
                GradientDrawable ledBg = new GradientDrawable();
                ledBg.setShape(GradientDrawable.OVAL);
                ledBg.setColor(SessionIconFactory.hostSpaceAccent(options[i]));
                led.setBackground(ledBg);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(ctx, 6), dp(ctx, 6));
                llp.rightMargin = dp(ctx, 7);
                chip.addView(led, llp);
            }

            TextView lbl = new TextView(ctx);
            lbl.setText(options[i]);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            lbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            lbl.setSingleLine(true);
            chip.addView(lbl);

            applyChipStyle(ctx, chip, lbl, i == selectedIndex[0]);
            SpringAnimator.attachPressSpring(chip, 0.95f);

            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Haptics.tick(ctx);
                    selectedIndex[0] = idx;
                    for (int j = 0; j < chips.length; j++) {
                        applyChipStyle(ctx, chips[j], labels[j], j == idx);
                    }
                }
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(ctx, 36));
            if (i < options.length - 1) {
                lp.rightMargin = dp(ctx, 8);
            }
            chips[i] = chip;
            labels[i] = lbl;
            row.addView(chip, lp);
        }

        hsv.addView(row, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        hsv.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return hsv;
    }

    private static void applyChipStyle(
            Context ctx,
            LinearLayout chip,
            TextView lbl,
            boolean active) {
        if (active) {
            chip.setBackground(createRippleDrawable(ctx, OPXY_ACTIVE_PILL, OPXY_RIM, 18f));
            lbl.setTextColor(OPXY_INK);
        } else {
            chip.setBackground(createRippleDrawable(ctx, OPXY_ROW, 0, 18f));
            lbl.setTextColor(OPXY_SECONDARY);
        }
    }

    private static int mapTintToOpxyColor(Context ctx, int tintColorRes) {
        if (tintColorRes == 0) return OPXY_INK;
        if (tintColorRes == R.color.m3_primary || tintColorRes == R.color.accent_blue) return OPXY_ORANGE;
        if (tintColorRes == R.color.m3_tertiary) return OPXY_STEEL;
        if (tintColorRes == R.color.status_ok) return OPXY_GREEN;
        if (tintColorRes == R.color.status_blocked) return OPXY_OCHRE;
        if (tintColorRes == R.color.m3_error || tintColorRes == R.color.status_error) return OPXY_RED;
        if (tintColorRes == R.color.m3_on_surface_variant
                || tintColorRes == R.color.text_muted
                || tintColorRes == R.color.text_secondary) {
            return OPXY_SECONDARY;
        }
        if (tintColorRes == R.color.m3_on_surface || tintColorRes == R.color.text_primary) return OPXY_INK;
        try {
            return ctx.getColor(tintColorRes);
        } catch (Throwable ignored) {
            return OPXY_INK;
        }
    }

    private static LayerDrawable createSheetBackground(Context ctx) {
        float topR = dp(ctx, 20);
        float[] radii = new float[] { topR, topR, topR, topR, 0f, 0f, 0f, 0f };

        GradientDrawable borderLayer = new GradientDrawable();
        borderLayer.setShape(GradientDrawable.RECTANGLE);
        borderLayer.setCornerRadii(radii);
        borderLayer.setColor(OPXY_HAIRLINE);

        GradientDrawable fillLayer = new GradientDrawable();
        fillLayer.setShape(GradientDrawable.RECTANGLE);
        fillLayer.setCornerRadii(radii);
        fillLayer.setColor(OPXY_SHEET);

        LayerDrawable ld = new LayerDrawable(new android.graphics.drawable.Drawable[] { borderLayer, fillLayer });
        int strokePx = Math.max(1, dp(ctx, 1));
        ld.setLayerInset(1, 0, strokePx, 0, 0);
        return ld;
    }

    private static GradientDrawable createRoundedDrawable(
            Context ctx,
            int fillColor,
            int strokeColor,
            float cornerDp) {
        return LiquidGlass.createTeSurface(ctx, fillColor, strokeColor, cornerDp);
    }

    private static RippleDrawable createRippleDrawable(
            Context ctx,
            int fillColor,
            int strokeColor,
            float cornerDp) {
        GradientDrawable content = createRoundedDrawable(ctx, fillColor, strokeColor, cornerDp);
        return new RippleDrawable(ColorStateList.valueOf(OPXY_RIPPLE), content, null);
    }

    private static RippleDrawable createPrimaryPillDrawable(Context ctx) {
        GradientDrawable fill = createRoundedDrawable(ctx, OPXY_ORANGE, 0, 24f);
        return new RippleDrawable(ColorStateList.valueOf(0x33000000), fill, null);
    }

    private static void presentSheet(Context ctx, Dialog dialog, View sheet) {
        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if (w != null) {
            w.getDecorView().setPadding(0, 0, 0, 0);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.62f;
            w.setAttributes(lp);
        }

        sheet.setTranslationY(dp(ctx, 180));
        dialog.show();
        sheet.requestApplyInsets();
        SpringAnimator.animateTranslationY(
                sheet,
                0f,
                -dp(ctx, 260),
                SHEET_ENTRY_STIFFNESS,
                SHEET_ENTRY_DAMPING,
                null);
    }

    private static int dp(Context ctx, int value) {
        return Math.round(value * ctx.getResources().getDisplayMetrics().density);
    }
}
