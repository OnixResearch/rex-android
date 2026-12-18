package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.util.LruCache;

import java.util.Locale;

/**
 * Renders tactile circular OP-1 physical round synth key icons for Android apps,
 * Web Apps, and Fold App Pairs.
 */
public final class ThemedIconFactory {
    private static final int ICON_SIZE = SessionIconFactory.ICON_SIZE;
    private static final int CACHE_MAX_KB = 4 * 1024;

    // Pure Neutral Monochrome OP-XY Palette
    private static final int OPXY_MONO_CAP = 0xFF1A1A1A;
    private static final int OPXY_SEAM = 0xFF2A2A2A;
    private static final int OPXY_WELL_EDGE = 0xFF0E0E0E;
    private static final int OPXY_PAIR_WELL = 0xFF141414;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_ORANGE = 0xFFFF4500;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_MAX_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            if (value == null) return 1;
            return Math.max(1, value.getAllocationByteCount() / 1024);
        }
    };

    private ThemedIconFactory() {}

    public static void clearCache() {
        CACHE.evictAll();
    }

    public static Bitmap createAppIcon(
            Context ctx,
            String packageName,
            Drawable rawIcon,
            boolean themed) {
        String normPkg = packageName != null ? packageName.trim() : "";
        boolean hasIcon = rawIcon != null;
        String pkgKey = !normPkg.isEmpty()
                ? normPkg
                : ("anon:" + (hasIcon ? System.identityHashCode(rawIcon) : 0));
        String cacheKey = "opxy_app2|" + pkgKey + "|" + (themed ? "t1" : "t0") + "|" + (hasIcon ? "i1" : "i0");

        Bitmap cached = CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float capR = (size * 0.5f) - SessionIconFactory.CAP_INSET;

        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // Tactile circular OP-1 physical round synth key base
        SessionIconFactory.drawOp1RoundKeycap(c, size);

        Drawable monochrome = null;
        if (themed && Build.VERSION.SDK_INT >= 33 && rawIcon instanceof AdaptiveIconDrawable) {
            try {
                monochrome = ((AdaptiveIconDrawable) rawIcon).getMonochrome();
            } catch (Throwable ignored) {
                monochrome = null;
            }
        }

        if (monochrome != null) {
            // Subtle matte #1A1A1A inner face for clean high-contrast monochrome glyph
            Paint monoFace = new Paint(Paint.ANTI_ALIAS_FLAG);
            monoFace.setStyle(Paint.Style.FILL);
            monoFace.setColor(OPXY_MONO_CAP);
            c.drawCircle(cx, cy, capR - 3f, monoFace);

            Drawable glyph = cloneDrawable(monochrome);
            boolean cloned = (glyph != monochrome);
            Rect prevBounds = cloned ? null : monochrome.copyBounds();
            try {
                glyph.setColorFilter(new PorterDuffColorFilter(OPXY_INK, PorterDuff.Mode.SRC_IN));
                float extraScale = 1f + 2f * AdaptiveIconDrawable.getExtraInsetFraction();
                float monoBox = (capR * 2f) * 0.64f * extraScale;
                int left = Math.round(cx - monoBox * 0.5f);
                int top = Math.round(cy - monoBox * 0.5f);
                int right = Math.round(cx + monoBox * 0.5f);
                int bottom = Math.round(cy + monoBox * 0.5f);

                Path clip = new Path();
                clip.addCircle(cx, cy, capR - 2f, Path.Direction.CW);
                c.save();
                c.clipPath(clip);
                glyph.setBounds(left, top, right, bottom);
                glyph.draw(c);
                c.restore();
            } finally {
                if (!cloned) {
                    monochrome.clearColorFilter();
                    if (prevBounds != null) {
                        monochrome.setBounds(prevBounds);
                    }
                }
            }
        } else if (rawIcon != null) {
            // Keep real app icons crisp, vibrant, and immediately recognizable cleanly masked
            // inside a generous ~62% circular inset centered on the tactile matte OP-1 keycap rim.
            float wellDiameter = size * 0.62f;
            float wellRadius = wellDiameter * 0.5f;

            Path wellClip = new Path();
            wellClip.addCircle(cx, cy, wellRadius, Path.Direction.CW);
            c.save();
            c.clipPath(wellClip);
            drawRawIconIntoBounds(c, rawIcon, cx, cy, wellDiameter);
            c.restore();

            // Subtle precision circular seam between the app medallion and matte keycap rim
            Paint seamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            seamPaint.setStyle(Paint.Style.STROKE);
            seamPaint.setStrokeWidth(1.5f);
            seamPaint.setColor(OPXY_WELL_EDGE);
            c.drawCircle(cx, cy, wellRadius, seamPaint);
        } else {
            String mono = extractMonogram(shortPackageName(normPkg), "AP");
            drawCenteredMonogram(c, mono, cx, cy, 52f, OPXY_INK);
        }

        CACHE.put(cacheKey, bmp);
        return bmp;
    }

    public static Bitmap createWebAppIcon(Context ctx, String title, String url) {
        String normTitle = title != null ? title.trim() : "";
        String normUrl = url != null ? url.trim() : "";
        String domain = extractDomain(normUrl);

        String cacheKey = "opxy_web2|" + normTitle + "|" + domain;
        Bitmap cached = CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        float cx = size * 0.5f;
        float cy = size * 0.5f;

        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // Tactile circular OP-1 physical round synth key
        SessionIconFactory.drawOp1RoundKeycap(c, size);

        // Centered crisp sans-serif-medium 1-2 letter mark
        String labelSource = !normTitle.isEmpty() ? normTitle : domain;
        String mono = extractMonogram(labelSource, "W");
        drawCenteredMonogram(c, mono, cx, cy, mono.length() == 1 ? 58f : 52f, OPXY_INK);

        // Single tiny 6px vermilion orange dot at 6 o'clock (no "WEB" stamp)
        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(OPXY_ORANGE);
        c.drawCircle(cx, cy + 54f, 3f, dotPaint);

        CACHE.put(cacheKey, bmp);
        return bmp;
    }

    public static Bitmap createAppPairIcon(
            Context ctx,
            String leftPkg,
            Bitmap leftIcon,
            String rightPkg,
            Bitmap rightIcon) {
        String normLeft = leftPkg != null ? leftPkg.trim() : "";
        String normRight = rightPkg != null ? rightPkg.trim() : "";

        boolean hasLeft = leftIcon != null && !leftIcon.isRecycled();
        boolean hasRight = rightIcon != null && !rightIcon.isRecycled();
        String cacheKey = "opxy_pair2|" + normLeft + "|" + normRight
                + "|" + (hasLeft ? (System.identityHashCode(leftIcon) + ":" + leftIcon.getGenerationId()) : "0")
                + "|" + (hasRight ? (System.identityHashCode(rightIcon) + ":" + rightIcon.getGenerationId()) : "0");

        Bitmap cached = CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            return cached;
        }

        int size = ICON_SIZE;
        float cx = size * 0.5f;
        float cy = size * 0.5f;
        float wellR = 64f;

        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);

        // Tactile circular OP-1 physical round synth key
        SessionIconFactory.drawOp1RoundKeycap(c, size);

        // Clean recessed circular split well
        Paint wellFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        wellFill.setStyle(Paint.Style.FILL);
        wellFill.setColor(OPXY_PAIR_WELL);
        c.drawCircle(cx, cy, wellR, wellFill);

        // Render both app icons cleanly side-by-side inside the circular keycap
        float miniSize = 52f;
        float miniR = miniSize * 0.5f;
        float offset = 31f;
        Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        Path wellClip = new Path();
        wellClip.addCircle(cx, cy, wellR - 1f, Path.Direction.CW);
        c.save();
        c.clipPath(wellClip);

        drawMiniCircleIcon(c, leftIcon, normLeft, cx - offset, cy, miniR, bmpPaint);
        drawMiniCircleIcon(c, rightIcon, normRight, cx + offset, cy, miniR, bmpPaint);

        // Subtle 1.5px #2A2A2A vertical seam splitting left and right
        Paint seamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        seamPaint.setColor(OPXY_SEAM);
        seamPaint.setStrokeWidth(1.5f);
        c.drawLine(cx, cy - wellR + 6f, cx, cy + wellR - 6f, seamPaint);
        c.restore();

        Paint wellEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
        wellEdge.setStyle(Paint.Style.STROKE);
        wellEdge.setStrokeWidth(1.5f);
        wellEdge.setColor(OPXY_WELL_EDGE);
        c.drawCircle(cx, cy, wellR, wellEdge);

        CACHE.put(cacheKey, bmp);
        return bmp;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void drawRawIconIntoBounds(Canvas c, Drawable rawIcon, float cx, float cy, float boxSpan) {
        if (rawIcon instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) rawIcon;
            float extraScale = 1f + 2f * AdaptiveIconDrawable.getExtraInsetFraction();
            float half = (boxSpan * 0.5f) * extraScale;
            int left = Math.round(cx - half);
            int top = Math.round(cy - half);
            int right = Math.round(cx + half);
            int bottom = Math.round(cy + half);
            drawLayerSafely(c, adaptive.getBackground(), left, top, right, bottom);
            drawLayerSafely(c, adaptive.getForeground(), left, top, right, bottom);
        } else {
            float maxBox = boxSpan * 0.90f;
            int iw = rawIcon.getIntrinsicWidth();
            int ih = rawIcon.getIntrinsicHeight();
            float drawW = maxBox;
            float drawH = maxBox;
            if (iw > 0 && ih > 0) {
                float aspect = (float) iw / (float) ih;
                if (aspect >= 1f) {
                    drawH = maxBox / aspect;
                } else {
                    drawW = maxBox * aspect;
                }
            }
            int left = Math.round(cx - drawW * 0.5f);
            int top = Math.round(cy - drawH * 0.5f);
            int right = Math.round(cx + drawW * 0.5f);
            int bottom = Math.round(cy + drawH * 0.5f);
            drawLayerSafely(c, rawIcon, left, top, right, bottom);
        }
    }

    private static void drawMiniCircleIcon(
            Canvas c,
            Bitmap icon,
            String fallbackPkg,
            float cx,
            float cy,
            float radius,
            Paint bmpPaint) {
        RectF dst = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
        if (icon != null && !icon.isRecycled()) {
            Path clip = new Path();
            clip.addCircle(cx, cy, radius, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            c.drawBitmap(icon, null, dst, bmpPaint);
            c.restore();
        } else {
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(OPXY_MONO_CAP);
            c.drawCircle(cx, cy, radius, fill);
            String mono = extractMonogram(shortPackageName(fallbackPkg), "AP");
            drawCenteredMonogram(c, mono, cx, cy, 22f, OPXY_INK);
        }
    }

    private static void drawLayerSafely(Canvas c, Drawable layer, int left, int top, int right, int bottom) {
        if (layer == null) return;
        Drawable target = cloneDrawable(layer);
        boolean cloned = (target != layer);
        Rect prev = cloned ? null : layer.copyBounds();
        try {
            target.setBounds(left, top, right, bottom);
            target.draw(c);
        } catch (Throwable ignored) {
        } finally {
            if (!cloned && prev != null) {
                layer.setBounds(prev);
            }
        }
    }

    private static Drawable cloneDrawable(Drawable source) {
        Drawable.ConstantState cs = source.getConstantState();
        if (cs != null) {
            try {
                return cs.newDrawable().mutate();
            } catch (Throwable ignored) {}
        }
        return source;
    }

    private static void drawCenteredMonogram(
            Canvas c,
            String text,
            float cx,
            float cy,
            float textSize,
            int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(textSize);
        paint.setLetterSpacing(-0.02f);
        paint.setColor(color);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = cy - ((fm.ascent + fm.descent) * 0.5f);
        c.drawText(text, cx, baseline, paint);
    }

    private static String extractDomain(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                uri = Uri.parse("https://" + url);
                host = uri.getHost();
            }
            if (host == null) return "";
            String lower = host.trim().toLowerCase(Locale.US);
            if (lower.startsWith("www.")) {
                lower = lower.substring(4);
            }
            return lower;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String shortPackageName(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "";
        int lastDot = pkg.lastIndexOf('.');
        return (lastDot >= 0 && lastDot + 1 < pkg.length()) ? pkg.substring(lastDot + 1) : pkg;
    }

    private static String extractMonogram(String raw, String fallback) {
        if (raw == null) return fallback;
        String cleaned = raw.trim();
        if (cleaned.isEmpty()) return fallback;
        String[] parts = cleaned.split("[-_/\\s.]+");
        StringBuilder out = new StringBuilder(2);
        for (String p : parts) {
            if (p.isEmpty()) continue;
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
        return out.length() > 0 ? out.toString() : fallback;
    }
}
