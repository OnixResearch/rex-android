package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Generates tactile circular OP-1 physical round synth key icons and recessed
 * circular 2x2 folder dishes for Rex sessions on matte black OP-XY surfaces.
 */
public final class SessionIconFactory {
    static final int ICON_SIZE = 192;
    static final float SOCKET_INSET = 6f;
    static final float CAP_INSET = 13f;
    private static final int CACHE_MAX_KB = 4 * 1024;

    // Pure Neutral Monochrome OP-XY Palette (R=G=B grays, zero blue-slate mud)
    private static final int OPXY_BLACK = 0xFF000000;
    private static final int OPXY_SOCKET = 0xFF0A0A0A;
    private static final int OPXY_SOCKET_BEZEL = 0xFF1C1C1C;
    private static final int OPXY_DISH = 0xFF111111;
    private static final int OPXY_CAP_TOP = 0xFF232323;
    private static final int OPXY_CAP_BOTTOM = 0xFF151515;
    private static final int OPXY_KEYCAP = 0xFF181818;
    private static final int OPXY_RIM_TOP = 0xFF3A3A3A;
    private static final int OPXY_RIM_BOTTOM = 0xFF0A0A0A;
    private static final int OPXY_HAIRLINE = 0xFF242424;
    private static final int OPXY_FOLDER_RIM = 0xFF262626;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_SECONDARY = 0xFF8A8A88;
    private static final int OPXY_HOST_LABEL = 0xFF787874;
    private static final int OPXY_LED_IDLE = 0xFF4A4A48;

    // One Signature Accent + Subtle Hardware LEDs
    private static final int OPXY_ORANGE = 0xFFFF4500;
    private static final int OPXY_GREEN = 0xFF2EBD6E;
    private static final int OPXY_OCHRE = 0xFFE5A93C;
    private static final int OPXY_RED = 0xFFE53935;

    // Muted OP-1 4-Encoder Host Dots
    private static final int HOST_BD = 0xFFFF4500;
    private static final int HOST_A3 = 0xFF7890A8;
    private static final int HOST_A1 = 0xFF2EBD6E;
    private static final int HOST_A2 = 0xFFE5A93C;
    private static final int HOST_AIR = 0xFFA8A8A4;
    private static final int HOST_IF = 0xFF8E8E93;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_MAX_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            if (value == null) return 1;
            return Math.max(1, value.getAllocationByteCount() / 1024);
        }
    };

    private SessionIconFactory() {}

    public static void clearCache() {
        CACHE.evictAll();
    }

    public static int hostSpaceAccent(String hostOrSlug) {
        if (hostOrSlug == null) return OPXY_SECONDARY;
        String norm = hostOrSlug.trim().toLowerCase(Locale.US);
        if ("bd".equals(norm) || norm.contains("workstation")) return HOST_BD;
        if ("a3".equals(norm) || norm.startsWith("node3")) return HOST_A3;
        if ("a1".equals(norm) || norm.startsWith("node1")) return HOST_A1;
        if ("a2".equals(norm) || norm.startsWith("node2")) return HOST_A2;
        if ("air".equals(norm) || norm.contains("britton-air") || norm.contains("macbook-air")) return HOST_AIR;
        if ("if".equals(norm) || norm.contains("instantfill")) return HOST_IF;
        return HOST_A3;
    }

    /**
     * Draws the shared tactile circular OP-1 physical round synth button chassis:
     * recessed #0A0A0A socket at inset 6px, raised matte LinearGradient keycap (#232323 -> #151515),
     * razor-thin 1.5px top crescent specular rim (#3A3A3A -> transparent at equator),
     * and subtle 1.5px bottom rim (#0A0A0A).
     */
    static void drawOp1RoundKeycap(Canvas c, int size) {
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float socketR = (size * 0.5f) - SOCKET_INSET;
        float capR = (size * 0.5f) - CAP_INSET;

        // Recessed dark circular socket (#0A0A0A)
        Paint socketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        socketPaint.setStyle(Paint.Style.FILL);
        socketPaint.setColor(OPXY_SOCKET);
        c.drawCircle(cx, cy, socketR, socketPaint);

        // Whisper outer bezel defining the socket perimeter
        Paint outerBezel = new Paint(Paint.ANTI_ALIAS_FLAG);
        outerBezel.setStyle(Paint.Style.STROKE);
        outerBezel.setStrokeWidth(1.5f);
        outerBezel.setColor(OPXY_SOCKET_BEZEL);
        c.drawCircle(cx, cy, socketR - 0.75f, outerBezel);

        // Subtle recessed lower contact shadow inside socket
        Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(withAlpha(OPXY_BLACK, 0x99));
        c.drawCircle(cx, cy + 2.5f, capR, shadowPaint);

        // Raised matte circular keycap (#232323 top -> #151515 bottom)
        Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        capPaint.setStyle(Paint.Style.FILL);
        capPaint.setShader(new LinearGradient(
                cx, cy - capR,
                cx, cy + capR,
                OPXY_CAP_TOP, OPXY_CAP_BOTTOM,
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, capR, capPaint);

        // Razor-thin 1.5px top crescent specular rim highlight (#3A3A3A fading to transparent at equator)
        Paint topRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        topRim.setStyle(Paint.Style.STROKE);
        topRim.setStrokeWidth(1.5f);
        topRim.setShader(new LinearGradient(
                cx, cy - capR,
                cx, cy,
                OPXY_RIM_TOP, 0x003A3A3A,
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, capR - 0.75f, topRim);

        // Subtle 1.5px bottom rim (#0A0A0A fading from equator)
        Paint bottomRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        bottomRim.setStyle(Paint.Style.STROKE);
        bottomRim.setStrokeWidth(1.5f);
        bottomRim.setShader(new LinearGradient(
                cx, cy,
                cx, cy + capR,
                0x000A0A0A, OPXY_RIM_BOTTOM,
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, capR - 0.75f, bottomRim);
    }

    public static boolean isBlockedStatus(String status) {
        if (status == null) return false;
        String norm = status.trim().toLowerCase(Locale.US);
        return "blocked".equals(norm)
                || "needs_approval".equals(norm)
                || "needs-approval".equals(norm)
                || "approval".equals(norm)
                || "waiting_approval".equals(norm);
    }

    public static boolean isWorkingStatus(String status) {
        if (status == null) return false;
        String norm = status.trim().toLowerCase(Locale.US);
        return "working".equals(norm)
                || "running".equals(norm)
                || "active".equals(norm)
                || "busy".equals(norm)
                || "streaming".equals(norm);
    }

    public static Bitmap createIcon(Context ctx, String cleanTitle, String hostSlug, String status) {
        return createIcon(ctx, cleanTitle, hostSlug, status, false, false);
    }

    public static Bitmap createIcon(
            Context ctx,
            String cleanTitle,
            String hostSlug,
            String status,
            boolean warmLive) {
        return createIcon(ctx, cleanTitle, hostSlug, status, warmLive, false);
    }

    public static Bitmap createIcon(
            Context ctx,
            String cleanTitle,
            String hostSlug,
            String status,
            boolean warmLive,
            boolean externalBlockedLed) {
        String normTitle = cleanTitle != null ? cleanTitle.trim() : "RX";
        String normHost = hostSlug != null ? hostSlug.trim().toLowerCase(Locale.US) : "bd";
        String normStatus = status != null ? status.trim().toLowerCase(Locale.US) : "idle";
        boolean isBlocked = isBlockedStatus(normStatus);
        boolean omitDynamicLed = isBlocked && externalBlockedLed;

        String key = "opxy_key3|" + normTitle + "|" + normHost + "|" + normStatus
                + "|" + (warmLive ? "1" : "0") + "|" + (omitDynamicLed ? "e1" : "e0");
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // Tactile circular OP-1 physical round synth key
        drawOp1RoundKeycap(c, size);

        boolean isError = "error".equals(normStatus);
        boolean isWorking = isWorkingStatus(normStatus) || warmLive;

        int ledColor;
        boolean withHalo = false;
        if (isBlocked) {
            ledColor = OPXY_ORANGE;
            withHalo = true;
        } else if (isError) {
            ledColor = OPXY_RED;
            withHalo = true;
        } else if (isWorking) {
            ledColor = OPXY_GREEN;
        } else {
            ledColor = OPXY_LED_IDLE;
        }

        // 1. Recessed 8px precision LED pip at 12 o'clock
        float ledCy = cy - 52f;
        if (withHalo && !omitDynamicLed) {
            Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            haloPaint.setStyle(Paint.Style.FILL);
            haloPaint.setShader(new RadialGradient(
                    cx, ledCy, 15f,
                    withAlpha(ledColor, 0x55),
                    withAlpha(ledColor, 0x00),
                    Shader.TileMode.CLAMP));
            c.drawCircle(cx, ledCy, 15f, haloPaint);
        }

        Paint ledSocket = new Paint(Paint.ANTI_ALIAS_FLAG);
        ledSocket.setStyle(Paint.Style.FILL);
        ledSocket.setColor(OPXY_SOCKET);
        c.drawCircle(cx, ledCy, 6f, ledSocket);

        Paint ledPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ledPaint.setStyle(Paint.Style.FILL);
        ledPaint.setColor(omitDynamicLed ? withAlpha(ledColor, 0x26) : ledColor);
        c.drawCircle(cx, ledCy, 4f, ledPaint);

        // 2. Crisp centered Inter Medium 2-letter monogram (#F2F1ED, 54px, tight tracking)
        Typeface mediumTf = ctx != null
                ? OpFonts.medium(ctx)
                : Typeface.create("sans-serif-medium", Typeface.NORMAL);
        String mono = extractMonogram(normTitle);
        Paint monoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        monoPaint.setTypeface(mediumTf);
        monoPaint.setTextAlign(Paint.Align.CENTER);
        monoPaint.setTextSize(54f);
        monoPaint.setLetterSpacing(-0.02f);
        monoPaint.setColor(OPXY_INK);
        Paint.FontMetrics fm = monoPaint.getFontMetrics();
        float textY = cy - ((fm.ascent + fm.descent) * 0.5f);
        c.drawText(mono, cx, textY, monoPaint);

        // 3. Quiet lowercase host code at 6 o'clock (20px, #787874, Inter Medium)
        String shortHost = normHost.length() > 3 ? normHost.substring(0, 3) : normHost;
        Paint hostPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        hostPaint.setColor(OPXY_HOST_LABEL);
        hostPaint.setTypeface(mediumTf);
        hostPaint.setTextAlign(Paint.Align.CENTER);
        hostPaint.setTextSize(20f);
        hostPaint.setLetterSpacing(0.01f);
        Paint.FontMetrics hfm = hostPaint.getFontMetrics();
        float hostY = (cy + 52f) - ((hfm.ascent + hfm.descent) * 0.5f);
        c.drawText(shortHost, cx, hostY, hostPaint);

        CACHE.put(key, bmp);
        return bmp;
    }

    /**
     * Renders a crisp Vermilion hardware LED core + soft radial halo for smooth
     * alpha breathing on blocked session tiles in the Home grid.
     */
    public static Bitmap createBlockedLedBitmap() {
        String key = "opxy_blocked_led_v1";
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }
        int size = 36;
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        haloPaint.setStyle(Paint.Style.FILL);
        haloPaint.setShader(new RadialGradient(
                cx, cy, 17f,
                withAlpha(OPXY_ORANGE, 0x88),
                withAlpha(OPXY_ORANGE, 0x00),
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 17f, haloPaint);

        Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        corePaint.setStyle(Paint.Style.FILL);
        corePaint.setColor(OPXY_ORANGE);
        c.drawCircle(cx, cy, 5.2f, corePaint);

        CACHE.put(key, bmp);
        return bmp;
    }

    /**
     * Renders a vector glyph centered on the exact same tactile circular OP-1 physical
     * round synth key chassis used by app icons (e.g. for the 5th Dock "Apps" key).
     */
    public static Bitmap createVectorKeyIcon(Context ctx, int drawableRes, int tintColor) {
        String key = "opxy_vec_key1|" + drawableRes + "|" + tintColor;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        drawOp1RoundKeycap(c, size);

        if (ctx != null && drawableRes != 0) {
            try {
                Drawable raw = ctx.getDrawable(drawableRes);
                if (raw != null) {
                    Drawable d = raw.mutate();
                    d.setColorFilter(new PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN));
                    int glyphSize = Math.round(size * 0.39f);
                    int inset = (size - glyphSize) / 2;
                    d.setBounds(inset, inset, inset + glyphSize, inset + glyphSize);
                    d.draw(c);
                }
            } catch (Throwable ignored) {
                // Keep tactile OP-1 keycap even if drawable lookup fails
            }
        }

        CACHE.put(key, bmp);
        return bmp;
    }

    /**
     * Renders a recessed circular matte dish (#111111, 1.5px #262626 rim) containing
     * 4 crisp circular mini-keys in a balanced 2x2 grid.
     */
    public static Bitmap createFolderIcon(Context ctx, List<Bitmap> previews) {
        List<Bitmap> valid = new ArrayList<>(4);
        if (previews != null) {
            for (Bitmap b : previews) {
                if (b != null && !b.isRecycled()) {
                    valid.add(b);
                    if (valid.size() == 4) break;
                }
            }
        }

        StringBuilder keySb = new StringBuilder("opxy_folder2|");
        for (Bitmap b : valid) {
            keySb.append('|').append(System.identityHashCode(b)).append(':').append(b.getGenerationId());
        }
        String folderKey = keySb.toString();
        Bitmap cached = CACHE.get(folderKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float socketR = (size * 0.5f) - SOCKET_INSET;
        float dishR = socketR - 3f;

        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // Subtle outer socket recess
        Paint socketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        socketPaint.setStyle(Paint.Style.FILL);
        socketPaint.setColor(OPXY_SOCKET);
        c.drawCircle(cx, cy, socketR, socketPaint);

        // Recessed circular matte dish (#111111)
        Paint dishPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dishPaint.setStyle(Paint.Style.FILL);
        dishPaint.setColor(OPXY_DISH);
        c.drawCircle(cx, cy, dishR, dishPaint);

        // 1.5px #262626 circular dish rim
        Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(1.5f);
        rimPaint.setColor(OPXY_FOLDER_RIM);
        c.drawCircle(cx, cy, dishR - 0.75f, rimPaint);

        // Balanced 2x2 grid of 4 crisp circular mini-keys
        float miniR = 26f;
        float offset = 31f;
        Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint emptyFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        emptyFill.setStyle(Paint.Style.FILL);
        emptyFill.setColor(OPXY_KEYCAP);
        Paint emptyRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        emptyRim.setStyle(Paint.Style.STROKE);
        emptyRim.setStrokeWidth(1.25f);
        emptyRim.setColor(OPXY_HAIRLINE);

        int count = valid.size();
        for (int i = 0; i < 4; i++) {
            int row = i / 2;
            int col = i % 2;
            float mx = cx + (col == 0 ? -offset : offset);
            float my = cy + (row == 0 ? -offset : offset);

            if (i < count) {
                RectF dst = new RectF(mx - miniR, my - miniR, mx + miniR, my + miniR);
                Path clip = new Path();
                clip.addCircle(mx, my, miniR, Path.Direction.CW);
                c.save();
                c.clipPath(clip);
                c.drawBitmap(valid.get(i), null, dst, bmpPaint);
                c.restore();
            } else {
                c.drawCircle(mx, my, miniR - 2f, emptyFill);
                c.drawCircle(mx, my, miniR - 2f, emptyRim);
            }
        }

        CACHE.put(folderKey, bmp);
        return bmp;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    public static String extractMonogram(String title) {
        if (title == null) return "RX";
        String cleaned = title.trim();
        if (cleaned.isEmpty()) return "RX";
        String[] parts = cleaned.split("[-_/\\s.]+");
        StringBuilder out = new StringBuilder(2);
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if ("session".equalsIgnoreCase(p) && parts.length > 1) continue;
            char ch = p.charAt(0);
            if (Character.isLetterOrDigit(ch)) {
                out.append(Character.toUpperCase(ch));
                if (out.length() == 2) return out.toString();
            }
        }
        if (out.length() == 1 && cleaned.length() >= 2) {
            for (int i = 1; i < cleaned.length(); i++) {
                char ch = cleaned.charAt(i);
                if (Character.isLetterOrDigit(ch)) {
                    out.append(Character.toUpperCase(ch));
                    break;
                }
            }
        }
        return out.length() > 0 ? out.toString() : "RX";
    }
}
