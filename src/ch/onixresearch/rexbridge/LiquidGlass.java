package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Window;

/**
 * OP-XY matte neutral monochrome surface helper.
 *
 * Provides pure neutral matte surfaces (#111111 default card) with subtle 1dp
 * hairline strokes (#222222) — zero blur, zero glass shaders, zero gloss.
 */
public final class LiquidGlass {
    public static final float DEFAULT_SQUIRCLE_EXPONENT = 4.6f;
    private static final int SQUIRCLE_SEGMENTS = 128;

    private static final int OPXY_CARD = 0xFF111111;
    private static final int OPXY_HAIRLINE = 0xFF222222;

    private LiquidGlass() {}

    public static Path buildSquirclePath(float left, float top, float right, float bottom) {
        return buildSquirclePath(left, top, right, bottom, DEFAULT_SQUIRCLE_EXPONENT);
    }

    public static Path buildSquirclePath(
            float left,
            float top,
            float right,
            float bottom,
            float exponent) {
        Path path = new Path();
        float rx = (right - left) * 0.5f;
        float ry = (bottom - top) * 0.5f;
        if (rx <= 0f || ry <= 0f) {
            return path;
        }
        float n = (Float.isFinite(exponent) && exponent > 0.2f)
                ? exponent
                : DEFAULT_SQUIRCLE_EXPONENT;
        double power = 2.0 / n;
        float cx = left + rx;
        float cy = top + ry;

        for (int i = 0; i < SQUIRCLE_SEGMENTS; i++) {
            double theta = (2.0 * Math.PI * i) / SQUIRCLE_SEGMENTS;
            double cosT = Math.cos(theta);
            double sinT = Math.sin(theta);
            float x = cx + (float) (rx * Math.signum(cosT) * Math.pow(Math.abs(cosT), power));
            float y = cy + (float) (ry * Math.signum(sinT) * Math.pow(Math.abs(sinT), power));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        return path;
    }

    /**
     * Matte hardware dialogs/drawers use solid neutral surfaces and dim scrims, never window blur.
     */
    public static void applyWindowBlur(Window window, int radiusPx) {
        // Intentionally no-op: zero blur on matte surfaces.
    }

    /**
     * Clears any RenderEffect blur so surfaces remain flat matte neutral black.
     */
    public static void applyViewBlur(View v, float radiusPx) {
        if (v != null) {
            try {
                v.setRenderEffect(null);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Clears any RenderEffect shader so views render as flat matte neutral surfaces.
     */
    public static void applyRefractiveGlassEffect(View v, float cornerDp, float intensity) {
        if (v != null) {
            try {
                v.setRenderEffect(null);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Creates a matte neutral surface drawable (#111111 default fill + optional 1dp #222222
     * hairline stroke, zero blur/gloss).
     */
    public static Drawable createGlassDrawable(
            Context ctx,
            int fillColor,
            float cornerDp,
            boolean outlineBorder) {
        int solidFill = (fillColor == 0) ? OPXY_CARD : (fillColor | 0xFF000000);
        return createTeSurface(ctx, solidFill, outlineBorder ? OPXY_HAIRLINE : 0, cornerDp);
    }

    /**
     * Creates a matte neutral rounded-rectangle drawable with explicit fill, 1dp hairline stroke,
     * and corner radius.
     */
    public static GradientDrawable createTeSurface(
            Context ctx,
            int fillColor,
            int strokeColor,
            float cornerDp) {
        float density = ctx != null ? ctx.getResources().getDisplayMetrics().density : 2.75f;
        float cornerPx = Math.max(0f, cornerDp) * density;

        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(cornerPx);
        gd.setColor(fillColor);
        if (strokeColor != 0) {
            int strokePx = Math.max(1, Math.round(1.0f * density));
            gd.setStroke(strokePx, strokeColor);
        }
        return gd;
    }
}
