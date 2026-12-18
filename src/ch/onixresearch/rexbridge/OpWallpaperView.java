package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

/**
 * Lightweight, cached-bitmap hardware-accelerated procedural OP-XY / Dieter Rams
 * hardware surface view for Rex Launcher.
 *
 * Surface modes:
 * - "braun" (default): Micro-perforated Braun / OP-1 speaker-grille dot matrix on #000000 OLED.
 * - "carbon": Matte micro-anodized carbon finish on #020202 with subtle ambient gradient & grain.
 * - "grid": Minimal OP-XY 32dp crosshair coordinate field on #000000 with Vermilion registration dot.
 * - "system": Transparent passthrough showing the Android system wallpaper behind bg_launcher_scrim.
 */
public final class OpWallpaperView extends View {

    public static final String STYLE_BRAUN = "braun";
    public static final String STYLE_CARBON = "carbon";
    public static final String STYLE_GRID = "grid";
    public static final String STYLE_SYSTEM = "system";

    // Pure neutral OP-XY monochrome + single subtle Vermilion registration mark
    private static final int OLED_BLACK = 0xFF000000;
    private static final int CARBON_BASE = 0xFF020202;
    private static final int CARBON_TOP_LIGHT = 0xFF0C0C0C;
    private static final int CARBON_MID_LIGHT = 0xFF040404;
    private static final int BRAUN_DOT_COLOR = 0xFF161616;
    private static final int GRID_TICK_COLOR = 0xFF141414;
    private static final int VERMILION_REG_DOT = 0x26FF4500;

    private static final float BRAUN_PITCH_DP = 14f;
    private static final float BRAUN_DOT_RADIUS_DP = 1.35f;
    private static final float GRID_PITCH_DP = 32f;
    private static final float GRID_ARM_DP = 3.2f;
    private static final float GRID_STROKE_DP = 1.0f;
    private static final float REG_DOT_DIAMETER_DP = 4f;
    private static final int GRAIN_TILE_SIZE = 64;

    private final Paint bitmapPaint = new Paint(Paint.DITHER_FLAG);

    private String style = STYLE_BRAUN;
    private ThemePackRegistry.Pack themePack = ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
    private int topInsetPx = 0;

    private Bitmap cachedBitmap;
    private int cachedW = 0;
    private int cachedH = 0;
    private int cachedTopInset = -1;
    private String cachedStyle = null;
    private String cachedPackId = null;

    public OpWallpaperView(Context context) {
        super(context);
        init();
    }

    public OpWallpaperView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public OpWallpaperView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public static String normalizeStyle(String raw) {
        if (raw == null) return STYLE_BRAUN;
        String clean = raw.trim().toLowerCase(Locale.US);
        switch (clean) {
            case STYLE_BRAUN:
            case STYLE_CARBON:
            case STYLE_GRID:
            case STYLE_SYSTEM:
                return clean;
            default:
                return STYLE_BRAUN;
        }
    }

    public static String displayName(String raw) {
        String s = normalizeStyle(raw);
        switch (s) {
            case STYLE_CARBON:
                return "Matte carbon";
            case STYLE_GRID:
                return "OP-XY grid";
            case STYLE_SYSTEM:
                return "System wallpaper";
            case STYLE_BRAUN:
            default:
                return "Braun grille";
        }
    }

    public String getStyle() {
        return style;
    }

    public void setStyle(String newStyle) {
        String normalized = normalizeStyle(newStyle);
        if (normalized.equals(this.style)) {
            return;
        }
        this.style = normalized;
        if (STYLE_SYSTEM.equals(normalized)) {
            releaseCache();
        }
        invalidate();
    }

    public ThemePackRegistry.Pack getThemePack() {
        return themePack;
    }

    public void setThemePack(ThemePackRegistry.Pack pack) {
        ThemePackRegistry.Pack resolved = pack != null
                ? pack
                : ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
        if (this.themePack != null && this.themePack.id.equals(resolved.id)) {
            return;
        }
        this.themePack = resolved;
        releaseCache();
        invalidate();
    }

    public void setTopInsetPx(int insetPx) {
        int clamped = Math.max(0, insetPx);
        if (this.topInsetPx == clamped) {
            return;
        }
        this.topInsetPx = clamped;
        if (STYLE_GRID.equals(this.style) || (themePack != null && !themePack.isDefaultOpxy())) {
            invalidate();
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != cachedW || h != cachedH) {
            releaseCache();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseCache();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (STYLE_SYSTEM.equals(style)) {
            return;
        }
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        ensureCache(w, h);
        if (cachedBitmap != null && !cachedBitmap.isRecycled()) {
            canvas.drawBitmap(cachedBitmap, 0f, 0f, bitmapPaint);
        }
    }

    private void ensureCache(int w, int h) {
        ThemePackRegistry.Pack pack = themePack != null
                ? themePack
                : ThemePackRegistry.resolve(ThemePackRegistry.PACK_OP_XY);
        boolean usesTopInset = STYLE_GRID.equals(style) || !pack.isDefaultOpxy();
        boolean topInsetChanged = usesTopInset && cachedTopInset != topInsetPx;
        if (cachedBitmap != null
                && !cachedBitmap.isRecycled()
                && cachedW == w
                && cachedH == h
                && style.equals(cachedStyle)
                && pack.id.equals(cachedPackId)
                && !topInsetChanged) {
            return;
        }

        releaseCache();

        Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        } catch (OutOfMemoryError ignored) {
            return;
        }

        Canvas c = new Canvas(bmp);
        if (pack.isDefaultOpxy()) {
            switch (style) {
                case STYLE_CARBON:
                    renderCarbonSurface(c, w, h);
                    break;
                case STYLE_GRID:
                    renderGridSurface(c, w, h);
                    break;
                case STYLE_BRAUN:
                default:
                    renderBraunGrille(c, w, h);
                    break;
            }
        } else if (STYLE_CARBON.equals(style)) {
            renderThemedCarbonSurface(c, w, h, pack);
        } else if (STYLE_GRID.equals(style)) {
            renderMicroGrid(c, w, h, pack);
        } else {
            renderPackPattern(c, w, h, pack);
        }

        cachedBitmap = bmp;
        cachedW = w;
        cachedH = h;
        cachedTopInset = topInsetPx;
        cachedStyle = style;
        cachedPackId = pack.id;
    }

    private void renderPackPattern(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        String pattern = pack.wallpaperPattern != null
                ? pack.wallpaperPattern
                : ThemePackRegistry.PATTERN_BRAUN_GRILLE;
        switch (pattern) {
            case ThemePackRegistry.PATTERN_ETCHED_GRID:
                renderEtchedGrid(c, w, h, pack);
                break;
            case ThemePackRegistry.PATTERN_MICRO_GRID:
                renderMicroGrid(c, w, h, pack);
                break;
            case ThemePackRegistry.PATTERN_PAPER_FIDUCIALS:
                renderPaperFiducials(c, w, h, pack);
                break;
            case ThemePackRegistry.PATTERN_BRAUN_GRILLE:
            default:
                renderThemedBraunGrille(c, w, h, pack);
                break;
        }
    }

    private void renderThemedBraunGrille(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        c.drawColor(pack.surfaceCanvas);

        float pitch = dp(BRAUN_PITCH_DP);
        float radius = dp(BRAUN_DOT_RADIUS_DP);
        if (pitch < 4f) pitch = 4f;

        int dotColor = ThemePackRegistry.blendArgb(pack.surfaceCanvas, pack.hairline, 0.72f);
        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(dotColor);

        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float spanW = (cols - 1) * pitch;
        float spanH = (rows - 1) * pitch;
        float startX = (w - spanW) * 0.5f;
        float startY = (h - spanH) * 0.5f;

        for (int r = 0; r < rows; r++) {
            float cy = startY + (r * pitch);
            for (int col = 0; col < cols; col++) {
                float cx = startX + (col * pitch);
                c.drawCircle(cx, cy, radius, dotPaint);
            }
        }

        drawCanvasVignette(c, w, h, pack.surfaceCanvas, pack.isDark() ? 0xCC : 0x66);
        drawRegistrationMark(c, w, pack.accentPrimary, pack.isDark() ? 0x40 : 0x55);
    }

    private void renderEtchedGrid(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        c.drawColor(pack.surfaceCanvas);

        float pitch = dp(28f);
        if (pitch < 8f) pitch = 8f;
        float stroke = Math.max(1f, dp(0.75f));

        int lineColor = ThemePackRegistry.withAlpha(pack.hairline, pack.isLight() ? 0x99 : 0x66);
        Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(stroke);
        linePaint.setColor(lineColor);

        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float startX = (w - ((cols - 1) * pitch)) * 0.5f;
        float startY = (h - ((rows - 1) * pitch)) * 0.5f;

        for (int col = 0; col < cols; col++) {
            float x = Math.round(startX + (col * pitch)) + 0.5f;
            c.drawLine(x, 0f, x, h, linePaint);
        }
        for (int r = 0; r < rows; r++) {
            float y = Math.round(startY + (r * pitch)) + 0.5f;
            c.drawLine(0f, y, w, y, linePaint);
        }

        // Crisp intersection rivets
        Paint rivetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        rivetPaint.setStyle(Paint.Style.FILL);
        rivetPaint.setColor(ThemePackRegistry.withAlpha(pack.hairline, pack.isLight() ? 0xCC : 0x99));
        float rivetR = Math.max(1f, dp(1.0f));
        for (int r = 0; r < rows; r += 2) {
            float cy = Math.round(startY + (r * pitch)) + 0.5f;
            for (int col = 0; col < cols; col += 2) {
                float cx = Math.round(startX + (col * pitch)) + 0.5f;
                c.drawCircle(cx, cy, rivetR, rivetPaint);
            }
        }

        drawCanvasVignette(c, w, h, pack.surfaceCanvas, pack.isLight() ? 0x55 : 0x99);
        drawRegistrationMark(c, w, pack.accentPrimary, 0x77);
    }

    private void renderMicroGrid(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        c.drawColor(pack.surfaceCanvas);

        float pitch = dp(26f);
        float arm = dp(2.8f);
        float stroke = Math.max(1f, dp(1.0f));
        if (pitch < 8f) pitch = 8f;

        int tickColor = ThemePackRegistry.blendArgb(pack.surfaceCanvas, pack.hairline, 0.85f);
        Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeWidth(stroke);
        tickPaint.setStrokeCap(Paint.Cap.SQUARE);
        tickPaint.setColor(tickColor);

        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float startX = (w - ((cols - 1) * pitch)) * 0.5f;
        float startY = (h - ((rows - 1) * pitch)) * 0.5f;

        for (int r = 0; r < rows; r++) {
            float cy = Math.round(startY + (r * pitch)) + 0.5f;
            for (int col = 0; col < cols; col++) {
                float cx = Math.round(startX + (col * pitch)) + 0.5f;
                c.drawLine(cx - arm, cy, cx + arm, cy, tickPaint);
                c.drawLine(cx, cy - arm, cx, cy + arm, tickPaint);
            }
        }

        drawCanvasVignette(c, w, h, pack.surfaceCanvas, pack.isDark() ? 0xAA : 0x55);
        drawRegistrationMark(c, w, pack.accentPrimary, 0x55);
    }

    private void renderPaperFiducials(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        c.drawColor(pack.surfaceCanvas);

        // Sparse drafting-paper micro-dots at 44dp pitch
        float pitch = dp(44f);
        if (pitch < 12f) pitch = 12f;
        float dotR = Math.max(1f, dp(0.9f));

        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(ThemePackRegistry.withAlpha(pack.hairline, 0xBB));

        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float startX = (w - ((cols - 1) * pitch)) * 0.5f;
        float startY = (h - ((rows - 1) * pitch)) * 0.5f;

        for (int r = 0; r < rows; r++) {
            float cy = startY + (r * pitch);
            for (int col = 0; col < cols; col++) {
                float cx = startX + (col * pitch);
                c.drawCircle(cx, cy, dotR, dotPaint);
            }
        }

        // Four corner L-bracket print registration fiducials
        float marginX = dp(14f);
        float safeTop = (topInsetPx > 0 ? topInsetPx : dp(28f)) + dp(6f);
        float bottomY = h - dp(18f);
        float leg = dp(10f);

        Paint fidPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fidPaint.setStyle(Paint.Style.STROKE);
        fidPaint.setStrokeWidth(Math.max(1f, dp(1.0f)));
        fidPaint.setColor(ThemePackRegistry.withAlpha(pack.hairline, 0xDD));

        // Top-left
        c.drawLine(marginX, safeTop, marginX + leg, safeTop, fidPaint);
        c.drawLine(marginX, safeTop, marginX, safeTop + leg, fidPaint);
        // Top-right
        c.drawLine(w - marginX, safeTop, w - marginX - leg, safeTop, fidPaint);
        c.drawLine(w - marginX, safeTop, w - marginX, safeTop + leg, fidPaint);
        // Bottom-left
        c.drawLine(marginX, bottomY, marginX + leg, bottomY, fidPaint);
        c.drawLine(marginX, bottomY, marginX, bottomY - leg, fidPaint);
        // Bottom-right
        c.drawLine(w - marginX, bottomY, w - marginX - leg, bottomY, fidPaint);
        c.drawLine(w - marginX, bottomY, w - marginX, bottomY - leg, fidPaint);

        drawRegistrationMark(c, w, pack.accentPrimary, 0x66);
    }

    private void renderThemedCarbonSurface(Canvas c, int w, int h, ThemePackRegistry.Pack pack) {
        c.drawColor(pack.surfaceCanvas);
        int topTone = ThemePackRegistry.blendArgb(pack.surfaceCanvas, pack.surfaceElevated, 0.65f);
        int midTone = ThemePackRegistry.blendArgb(pack.surfaceCanvas, pack.surfacePanel, 0.50f);
        Paint gradPaint = new Paint(Paint.DITHER_FLAG);
        gradPaint.setShader(new LinearGradient(
                0f, 0f, 0f, h,
                new int[] { topTone, midTone, pack.surfaceCanvas },
                new float[] { 0.0f, 0.42f, 1.0f },
                Shader.TileMode.CLAMP));
        c.drawRect(0f, 0f, w, h, gradPaint);

        Bitmap grainTile = buildDeterministicGrainTile();
        if (grainTile != null) {
            try {
                Paint grainPaint = new Paint();
                grainPaint.setShader(new BitmapShader(
                        grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                c.drawRect(0f, 0f, w, h, grainPaint);
            } finally {
                grainTile.recycle();
            }
        }
        drawRegistrationMark(c, w, pack.accentPrimary, 0x44);
    }

    private void drawCanvasVignette(Canvas c, int w, int h, int canvasColor, int edgeAlpha) {
        float maxR = (float) Math.hypot(w * 0.52f, h * 0.54f);
        if (maxR <= 1f) return;
        Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);
        vignette.setShader(new RadialGradient(
                w * 0.5f,
                h * 0.48f,
                maxR,
                new int[] {
                        ThemePackRegistry.withAlpha(canvasColor, 0x00),
                        ThemePackRegistry.withAlpha(canvasColor, edgeAlpha / 4),
                        ThemePackRegistry.withAlpha(canvasColor, edgeAlpha)
                },
                new float[] { 0.0f, 0.58f, 1.0f },
                Shader.TileMode.CLAMP));
        c.drawRect(0f, 0f, w, h, vignette);
    }

    private void drawRegistrationMark(Canvas c, int w, int accentColor, int alpha) {
        float regRadius = dp(REG_DOT_DIAMETER_DP) * 0.5f;
        float safeTop = topInsetPx > 0 ? topInsetPx : dp(28f);
        float regX = w - dp(20f);
        float regY = safeTop + dp(14f);
        Paint regPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        regPaint.setStyle(Paint.Style.FILL);
        regPaint.setColor(ThemePackRegistry.withAlpha(accentColor, alpha));
        c.drawCircle(regX, regY, regRadius, regPaint);
    }

    private void renderBraunGrille(Canvas c, int w, int h) {
        c.drawColor(OLED_BLACK);

        float pitch = dp(BRAUN_PITCH_DP);
        float radius = dp(BRAUN_DOT_RADIUS_DP);
        if (pitch < 4f) pitch = 4f;

        Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(BRAUN_DOT_COLOR);

        // Center dot matrix symmetrically across width and height
        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float spanW = (cols - 1) * pitch;
        float spanH = (rows - 1) * pitch;
        float startX = (w - spanW) * 0.5f;
        float startY = (h - spanH) * 0.5f;

        for (int r = 0; r < rows; r++) {
            float cy = startY + (r * pitch);
            for (int col = 0; col < cols; col++) {
                float cx = startX + (col * pitch);
                c.drawCircle(cx, cy, radius, dotPaint);
            }
        }

        // Gentle radial OLED vignette so outer edges melt cleanly into pitch black
        float cx = w * 0.5f;
        float cy = h * 0.46f;
        float maxR = (float) Math.hypot(w * 0.52f, h * 0.54f);
        if (maxR > 1f) {
            Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);
            vignette.setShader(new RadialGradient(
                    cx,
                    cy,
                    maxR,
                    new int[] { 0x00000000, 0x26000000, 0xCC000000 },
                    new float[] { 0.0f, 0.56f, 1.0f },
                    Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, w, h, vignette);
        }
    }

    private void renderCarbonSurface(Canvas c, int w, int h) {
        c.drawColor(CARBON_BASE);

        // Subtle top-down brushed ambient light gradient (#0C0C0C -> #000000)
        Paint gradPaint = new Paint(Paint.DITHER_FLAG);
        gradPaint.setShader(new LinearGradient(
                0f,
                0f,
                0f,
                h,
                new int[] { CARBON_TOP_LIGHT, CARBON_MID_LIGHT, OLED_BLACK },
                new float[] { 0.0f, 0.42f, 1.0f },
                Shader.TileMode.CLAMP));
        c.drawRect(0f, 0f, w, h, gradPaint);

        // Fine deterministic anodized micro-grain tiled seamlessly
        Bitmap grainTile = buildDeterministicGrainTile();
        if (grainTile != null) {
            try {
                Paint grainPaint = new Paint();
                grainPaint.setShader(new BitmapShader(
                        grainTile,
                        Shader.TileMode.REPEAT,
                        Shader.TileMode.REPEAT));
                c.drawRect(0f, 0f, w, h, grainPaint);
            } finally {
                grainTile.recycle();
            }
        }

        // Whisper lower edge grounding into OLED black
        Paint bottomFade = new Paint(Paint.DITHER_FLAG);
        bottomFade.setShader(new LinearGradient(
                0f,
                h * 0.72f,
                0f,
                h,
                0x00000000,
                0xAA000000,
                Shader.TileMode.CLAMP));
        c.drawRect(0f, h * 0.72f, w, h, bottomFade);
    }

    private void renderGridSurface(Canvas c, int w, int h) {
        c.drawColor(OLED_BLACK);

        float pitch = dp(GRID_PITCH_DP);
        float arm = dp(GRID_ARM_DP);
        float stroke = Math.max(1f, dp(GRID_STROKE_DP));
        if (pitch < 8f) pitch = 8f;

        Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeWidth(stroke);
        tickPaint.setStrokeCap(Paint.Cap.SQUARE);
        tickPaint.setColor(GRID_TICK_COLOR);

        int cols = Math.max(1, (int) Math.floor(w / pitch));
        int rows = Math.max(1, (int) Math.floor(h / pitch));
        float spanW = (cols - 1) * pitch;
        float spanH = (rows - 1) * pitch;
        float startX = (w - spanW) * 0.5f;
        float startY = (h - spanH) * 0.5f;

        for (int r = 0; r < rows; r++) {
            float cy = Math.round(startY + (r * pitch)) + 0.5f;
            for (int col = 0; col < cols; col++) {
                float cx = Math.round(startX + (col * pitch)) + 0.5f;
                c.drawLine(cx - arm, cy, cx + arm, cy, tickPaint);
                c.drawLine(cx, cy - arm, cx, cy + arm, tickPaint);
            }
        }

        // Subtle outer vignette keeping crosshairs calm near bezels
        float maxR = (float) Math.hypot(w * 0.52f, h * 0.54f);
        if (maxR > 1f) {
            Paint vignette = new Paint(Paint.ANTI_ALIAS_FLAG);
            vignette.setShader(new RadialGradient(
                    w * 0.5f,
                    h * 0.5f,
                    maxR,
                    new int[] { 0x00000000, 0x22000000, 0xAA000000 },
                    new float[] { 0.0f, 0.62f, 1.0f },
                    Shader.TileMode.CLAMP));
            c.drawRect(0f, 0f, w, h, vignette);
        }

        // Single tiny 4dp #26FF4500 Vermilion registration dot in the upper-right margin
        float regRadius = dp(REG_DOT_DIAMETER_DP) * 0.5f;
        float safeTop = topInsetPx > 0 ? topInsetPx : dp(28f);
        float regX = w - dp(20f);
        float regY = safeTop + dp(14f);
        Paint regPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        regPaint.setStyle(Paint.Style.FILL);
        regPaint.setColor(VERMILION_REG_DOT);
        c.drawCircle(regX, regY, regRadius, regPaint);
    }

    private Bitmap buildDeterministicGrainTile() {
        try {
            int size = GRAIN_TILE_SIZE;
            int[] pixels = new int[size * size];
            int seed = 0x5F3759DF;
            for (int y = 0; y < size; y++) {
                // Subtle horizontal brushed anodized streak per scanline
                seed ^= (seed << 13);
                seed ^= (seed >>> 17);
                seed ^= (seed << 5);
                int rowBias = ((seed & 0x3) == 0) ? 2 : 0;

                for (int x = 0; x < size; x++) {
                    seed ^= (seed << 13);
                    seed ^= (seed >>> 17);
                    seed ^= (seed << 5);
                    int v = (seed >>> 24) & 0xFF;
                    if (v < 96) {
                        int alpha = (v & 0x07) + rowBias;
                        pixels[(y * size) + x] = (alpha << 24) | 0x00FFFFFF;
                    } else if (v > 180) {
                        int alpha = ((v - 180) & 0x07) + 2;
                        pixels[(y * size) + x] = (alpha << 24);
                    } else {
                        pixels[(y * size) + x] = 0x00000000;
                    }
                }
            }
            Bitmap tile = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            tile.setPixels(pixels, 0, size, 0, 0, size, size);
            return tile;
        } catch (OutOfMemoryError ignored) {
            return null;
        }
    }

    private void releaseCache() {
        if (cachedBitmap != null) {
            if (!cachedBitmap.isRecycled()) {
                cachedBitmap.recycle();
            }
            cachedBitmap = null;
        }
        cachedW = 0;
        cachedH = 0;
        cachedTopInset = -1;
        cachedStyle = null;
        cachedPackId = null;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
