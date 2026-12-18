package ch.onixresearch.rexbridge;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Thread-safe cached Swiss Neo-Grotesque (Inter 4.1 variable) and terminal monospace
 * Typeface loader for Teenage Engineering OP-XY surfaces.
 *
 * <p>Reads {@code assets/fonts/inter-var.ttf} via {@link Typeface.Builder} with explicit
 * variable weight and optical-size axes, falling back safely to system {@code sans-serif*}
 * families if assets are absent.
 */
public final class OpFonts {

    private static final String ASSET_INTER_VAR = "fonts/inter-var.ttf";
    private static final String ASSET_NERD_MONO = "fonts/nerd-regular.ttf";

    private static final String VAR_LIGHT = "'wght' 300, 'opsz' 32";
    private static final String VAR_REGULAR = "'wght' 400, 'opsz' 16";
    private static final String VAR_MEDIUM = "'wght' 500, 'opsz' 16";
    private static final String VAR_SEMIBOLD = "'wght' 600, 'opsz' 16";

    private static final Object LOCK = new Object();

    private static volatile Typeface sLight;
    private static volatile Typeface sRegular;
    private static volatile Typeface sMedium;
    private static volatile Typeface sSemiBold;
    private static volatile Typeface sMono;

    private static volatile Typeface sSysLight;
    private static volatile Typeface sSysMedium;
    private static volatile Typeface sMonoBold;
    private static volatile Typeface sMonoItalic;
    private static volatile Typeface sMonoBoldItalic;
    private static volatile Typeface sMonoFamily;
    private static volatile Typeface sMonoFamilyBold;
    private static volatile Typeface sMonoFamilyItalic;
    private static volatile Typeface sMonoFamilyBoldItalic;
    private static volatile boolean sRefsInitialized;

    private OpFonts() {}

    /** Inter 4.1 Light ({@code 'wght' 300, 'opsz' 32}) for large display dates and hero copy. */
    public static Typeface light(Context ctx) {
        Typeface cached = sLight;
        if (cached != null) return cached;
        if (ctx == null) return fallbackLight();
        synchronized (LOCK) {
            if (sLight == null) {
                sLight = loadInter(ctx, VAR_LIGHT, fallbackLight());
            }
            return sLight;
        }
    }

    /** Inter 4.1 Regular ({@code 'wght' 400, 'opsz' 16}) for body copy and subtitles. */
    public static Typeface regular(Context ctx) {
        Typeface cached = sRegular;
        if (cached != null) return cached;
        if (ctx == null) return fallbackRegular();
        synchronized (LOCK) {
            if (sRegular == null) {
                sRegular = loadInter(ctx, VAR_REGULAR, fallbackRegular());
            }
            return sRegular;
        }
    }

    /** Inter 4.1 Medium ({@code 'wght' 500, 'opsz' 16}) for labels, pills, and controls. */
    public static Typeface medium(Context ctx) {
        Typeface cached = sMedium;
        if (cached != null) return cached;
        if (ctx == null) return fallbackMedium();
        synchronized (LOCK) {
            if (sMedium == null) {
                sMedium = loadInter(ctx, VAR_MEDIUM, fallbackMedium());
            }
            return sMedium;
        }
    }

    /** Inter 4.1 SemiBold ({@code 'wght' 600, 'opsz' 16}) for headings and primary actions. */
    public static Typeface semiBold(Context ctx) {
        Typeface cached = sSemiBold;
        if (cached != null) return cached;
        if (ctx == null) return fallbackSemiBold();
        synchronized (LOCK) {
            if (sSemiBold == null) {
                sSemiBold = loadInter(ctx, VAR_SEMIBOLD, fallbackSemiBold());
            }
            return sSemiBold;
        }
    }

    /** Bundled CaskaydiaCove Nerd Font Mono ({@code fonts/nerd-regular.ttf}), fallback {@link Typeface#MONOSPACE}. */
    public static Typeface mono(Context ctx) {
        Typeface cached = sMono;
        if (cached != null) return cached;
        if (ctx == null) return Typeface.MONOSPACE;
        synchronized (LOCK) {
            if (sMono == null) {
                sMono = loadMono(ctx);
            }
            return sMono;
        }
    }

    /**
     * Recursively upgrades every non-monospace {@link TextView} descendant under {@code root}
     * to the weight-matched Inter 4.1 {@link Typeface}, preserving existing {@code tnum} and
     * other OpenType {@code fontFeatureSettings}.
     */
    public static void applyTree(Context ctx, View root) {
        if (ctx == null || root == null) return;
        ensureComparisonRefs();
        applyTreeRecursive(ctx, root);
    }

    private static void applyTreeRecursive(Context ctx, View node) {
        if (node == null) return;
        if (node instanceof TextView) {
            applyToTextView(ctx, (TextView) node);
        } else if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            int count = group.getChildCount();
            for (int i = 0; i < count; i++) {
                applyTreeRecursive(ctx, group.getChildAt(i));
            }
        }
    }

    private static void applyToTextView(Context ctx, TextView tv) {
        Typeface current = tv.getTypeface();
        if (isMonospace(current) || isAlreadyInter(current)) {
            return;
        }

        Typeface target = matchInterWeight(ctx, current);
        if (current != null && current.isItalic()) {
            target = Typeface.create(target, Typeface.ITALIC);
        }

        String existingFeatures = tv.getFontFeatureSettings();
        tv.setTypeface(target);
        if (existingFeatures != null && !existingFeatures.isEmpty()) {
            tv.setFontFeatureSettings(existingFeatures);
        }
    }

    private static Typeface matchInterWeight(Context ctx, Typeface current) {
        if (current == null) {
            return regular(ctx);
        }
        int weight = current.getWeight();
        if (weight <= 350 || current.equals(sSysLight)) {
            return light(ctx);
        }
        if (weight >= 575 || current.isBold()) {
            return semiBold(ctx);
        }
        if (weight >= 475 || current.equals(sSysMedium)) {
            return medium(ctx);
        }
        return regular(ctx);
    }

    private static boolean isMonospace(Typeface tf) {
        if (tf == null) return false;
        if (tf == Typeface.MONOSPACE || tf.equals(Typeface.MONOSPACE)) return true;
        Typeface loadedMono = sMono;
        if (loadedMono != null && (tf == loadedMono || tf.equals(loadedMono))) return true;
        return tf.equals(sMonoBold)
                || tf.equals(sMonoItalic)
                || tf.equals(sMonoBoldItalic)
                || tf.equals(sMonoFamily)
                || tf.equals(sMonoFamilyBold)
                || tf.equals(sMonoFamilyItalic)
                || tf.equals(sMonoFamilyBoldItalic);
    }

    private static boolean isAlreadyInter(Typeface tf) {
        if (tf == null) return false;
        Typeface l = sLight;
        Typeface r = sRegular;
        Typeface m = sMedium;
        Typeface sb = sSemiBold;
        return (l != null && tf.equals(l))
                || (r != null && tf.equals(r))
                || (m != null && tf.equals(m))
                || (sb != null && tf.equals(sb));
    }

    private static void ensureComparisonRefs() {
        if (sRefsInitialized) return;
        synchronized (LOCK) {
            if (sRefsInitialized) return;
            sSysLight = Typeface.create("sans-serif-light", Typeface.NORMAL);
            sSysMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            sMonoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
            sMonoItalic = Typeface.create(Typeface.MONOSPACE, Typeface.ITALIC);
            sMonoBoldItalic = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD_ITALIC);
            sMonoFamily = Typeface.create("monospace", Typeface.NORMAL);
            sMonoFamilyBold = Typeface.create("monospace", Typeface.BOLD);
            sMonoFamilyItalic = Typeface.create("monospace", Typeface.ITALIC);
            sMonoFamilyBoldItalic = Typeface.create("monospace", Typeface.BOLD_ITALIC);
            sRefsInitialized = true;
        }
    }

    private static Typeface loadInter(Context ctx, String variationSettings, Typeface fallback) {
        try {
            AssetManager am = resolveAssets(ctx);
            if (am == null) return fallback;
            Typeface tf = new Typeface.Builder(am, ASSET_INTER_VAR)
                    .setFontVariationSettings(variationSettings)
                    .build();
            return tf != null ? tf : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Typeface loadMono(Context ctx) {
        try {
            AssetManager am = resolveAssets(ctx);
            if (am == null) return Typeface.MONOSPACE;
            Typeface tf = new Typeface.Builder(am, ASSET_NERD_MONO).build();
            return tf != null ? tf : Typeface.MONOSPACE;
        } catch (Throwable ignored) {
            return Typeface.MONOSPACE;
        }
    }

    private static AssetManager resolveAssets(Context ctx) {
        if (ctx == null) return null;
        Context app = ctx.getApplicationContext();
        return app != null ? app.getAssets() : ctx.getAssets();
    }

    private static Typeface fallbackLight() {
        return Typeface.create("sans-serif-light", Typeface.NORMAL);
    }

    private static Typeface fallbackRegular() {
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    private static Typeface fallbackMedium() {
        return Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    private static Typeface fallbackSemiBold() {
        return Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false);
    }
}
