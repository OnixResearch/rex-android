package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * Minimalist Dieter Rams / OP-XY precision dot-matrix haptic trackpad:
 * matte #0B0B0B surface, subtle 1dp #222222 perimeter, whisper-faint 1.5dp #222222 grid dots,
 * and a single crisp #FF4500 TE Vermilion touch puck with soft concentric ring while dragging.
 */
public final class HapticTrackpadView extends View {
    public interface Listener {
        void onMove(int dxCols, int dyRows);
        void onTap();
        void onTwoFingerTap();
        void onDismiss();
    }

    // Authentic OP-XY True Neutral Monochrome + TE Vermilion Accent
    private static final int OPXY_SURFACE = 0xFF0B0B0B;
    private static final int OPXY_PERIMETER = 0xFF222222;
    private static final int OPXY_PERIMETER_ACTIVE = 0xFF333333;
    private static final int OPXY_DOT_GRID = 0xFF222222;
    private static final int OPXY_MUTED = 0xFF555553;
    private static final int OPXY_VERMILION = 0xFFFF4500;

    private static final float CELL_STEP_DP = 14f;
    private static final float TAP_SLOP_DP = 10f;
    private static final float TWO_FINGER_TAP_SLOP_DP = 14f;
    private static final float TWO_FINGER_DISMISS_DP = 48f;
    private static final long TAP_TIMEOUT_MS = 220L;
    private static final long TWO_FINGER_TAP_TIMEOUT_MS = 260L;
    private static final float CORNER_RADIUS_DP = 10f;
    private static final float DOT_SPACING_DP = 14f;
    private static final float DOT_DIAMETER_DP = 1.5f;
    private static final String IDLE_HINT = "drag to move · two-finger tap esc";

    private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint puckPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF surfaceRect = new RectF();
    private final RectF borderRect = new RectF();
    private final Path clipPath = new Path();

    private Listener listener;

    private float density = 2.75f;
    private float cellStepPx;
    private float tapSlopPx;
    private float twoFingerTapSlopPx;
    private float twoFingerDismissPx;
    private float cornerPx;
    private float borderStrokePx;
    private float dotSpacingPx;
    private float dotRadiusPx;
    private float puckRadiusPx;
    private float ringRadiusPx;

    // Gesture & pointer tracking state
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private float lastX;
    private float lastY;
    private float downX;
    private float downY;
    private float accumX;
    private float accumY;
    private long downTimeMs;
    private int maxPointerCount;
    private boolean didEmitMove;
    private boolean exceededTapSlop;

    private int secondPointerId = MotionEvent.INVALID_POINTER_ID;
    private float secondDownX;
    private float secondDownY;
    private boolean twoFingerCandidate;
    private boolean twoFingerDismissed;
    private float twoFingerStartMidY;

    // Smooth touch puck & concentric ring animation state
    private boolean touchActive;
    private float cursorX;
    private float cursorY;
    private float activeAlpha = 0f;
    private long lastAnimNanos = 0L;

    public HapticTrackpadView(Context ctx) {
        super(ctx);
        init(ctx);
    }

    public HapticTrackpadView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        init(ctx);
    }

    public HapticTrackpadView(Context ctx, AttributeSet attrs, int defStyleAttr) {
        super(ctx, attrs, defStyleAttr);
        init(ctx);
    }

    private void init(Context ctx) {
        density = ctx.getResources().getDisplayMetrics().density;
        cellStepPx = CELL_STEP_DP * density;
        tapSlopPx = TAP_SLOP_DP * density;
        twoFingerTapSlopPx = TWO_FINGER_TAP_SLOP_DP * density;
        twoFingerDismissPx = TWO_FINGER_DISMISS_DP * density;
        cornerPx = CORNER_RADIUS_DP * density;
        borderStrokePx = Math.max(1f, 1.0f * density);
        dotSpacingPx = DOT_SPACING_DP * density;
        dotRadiusPx = Math.max(0.75f, (DOT_DIAMETER_DP * 0.5f) * density);
        puckRadiusPx = 6.0f * density;
        ringRadiusPx = 19.0f * density;

        surfacePaint.setStyle(Paint.Style.FILL);
        surfacePaint.setColor(OPXY_SURFACE);

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(borderStrokePx);
        borderPaint.setColor(OPXY_PERIMETER);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(OPXY_DOT_GRID);

        puckPaint.setStyle(Paint.Style.FILL);
        puckPaint.setColor(OPXY_VERMILION);

        ringFillPaint.setStyle(Paint.Style.FILL);
        ringFillPaint.setColor(withAlpha(OPXY_VERMILION, 0x1A));

        ringStrokePaint.setStyle(Paint.Style.STROKE);
        ringStrokePaint.setStrokeWidth(Math.max(1f, 1.2f * density));
        ringStrokePaint.setColor(withAlpha(OPXY_VERMILION, 0x5C));

        hintPaint.setColor(OPXY_MUTED);
        hintPaint.setTextAlign(Paint.Align.CENTER);
        hintPaint.setTextSize(11.0f * density);
        hintPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));

        setClickable(true);
        setFocusable(false);
        setContentDescription("Virtual cursor trackpad");
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;

        surfaceRect.set(0f, 0f, w, h);
        float r = Math.min(cornerPx, Math.min(w, h) * 0.5f);
        clipPath.reset();
        clipPath.addRoundRect(surfaceRect, r, r, Path.Direction.CW);
        float inset = borderStrokePx * 0.5f;
        borderRect.set(inset, inset, w - inset, h - inset);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
                activePointerId = event.getPointerId(0);
                downX = event.getX(0);
                downY = event.getY(0);
                lastX = downX;
                lastY = downY;
                accumX = 0f;
                accumY = 0f;
                downTimeMs = SystemClock.uptimeMillis();
                maxPointerCount = 1;
                didEmitMove = false;
                exceededTapSlop = false;
                secondPointerId = MotionEvent.INVALID_POINTER_ID;
                twoFingerCandidate = false;
                twoFingerDismissed = false;

                touchActive = true;
                cursorX = clamp(downX, 0f, getWidth());
                cursorY = clamp(downY, 0f, getHeight());
                lastAnimNanos = 0L;
                postInvalidateOnAnimation();
                return true;
            }

            case MotionEvent.ACTION_POINTER_DOWN: {
                int pointerCount = event.getPointerCount();
                if (pointerCount > maxPointerCount) {
                    maxPointerCount = pointerCount;
                }
                int idx = event.getActionIndex();
                int pid = event.getPointerId(idx);
                if (pointerCount == 2 && secondPointerId == MotionEvent.INVALID_POINTER_ID) {
                    secondPointerId = pid;
                    secondDownX = event.getX(idx);
                    secondDownY = event.getY(idx);
                    int primaryIdx = event.findPointerIndex(activePointerId);
                    float p1Y = primaryIdx >= 0 ? event.getY(primaryIdx) : lastY;
                    twoFingerStartMidY = (p1Y + secondDownY) * 0.5f;
                    long elapsed = SystemClock.uptimeMillis() - downTimeMs;
                    twoFingerCandidate = !didEmitMove && !exceededTapSlop && elapsed < TWO_FINGER_TAP_TIMEOUT_MS;
                } else if (pointerCount > 2) {
                    twoFingerCandidate = false;
                }
                // Reset residual sub-cell accumulator so adding a second finger never jerks cursor
                accumX = 0f;
                accumY = 0f;
                return true;
            }

            case MotionEvent.ACTION_MOVE: {
                int primaryIdx = event.findPointerIndex(activePointerId);
                if (primaryIdx < 0) {
                    if (event.getPointerCount() > 0) {
                        activePointerId = event.getPointerId(0);
                        lastX = event.getX(0);
                        lastY = event.getY(0);
                    }
                    return true;
                }

                float curX = event.getX(primaryIdx);
                float curY = event.getY(primaryIdx);
                cursorX = clamp(curX, 0f, getWidth());
                cursorY = clamp(curY, 0f, getHeight());

                if (event.getPointerCount() >= 2) {
                    int secIdx = event.findPointerIndex(secondPointerId);
                    if (secIdx >= 0) {
                        float secX = event.getX(secIdx);
                        float secY = event.getY(secIdx);
                        cursorX = clamp((curX + secX) * 0.5f, 0f, getWidth());
                        cursorY = clamp((curY + secY) * 0.5f, 0f, getHeight());

                        if (twoFingerCandidate) {
                            float d1 = hypot(curX - downX, curY - downY);
                            float d2 = hypot(secX - secondDownX, secY - secondDownY);
                            if (d1 > twoFingerTapSlopPx || d2 > twoFingerTapSlopPx) {
                                twoFingerCandidate = false;
                            }
                        }
                        if (!twoFingerDismissed && !didEmitMove) {
                            float midY = (curY + secY) * 0.5f;
                            if (midY - twoFingerStartMidY >= twoFingerDismissPx) {
                                twoFingerDismissed = true;
                                twoFingerCandidate = false;
                                Haptics.tick(getContext());
                                if (listener != null) {
                                    listener.onDismiss();
                                }
                            }
                        }
                    }
                    lastX = curX;
                    lastY = curY;
                    invalidate();
                    return true;
                }

                if (maxPointerCount == 1) {
                    float totalDisp = hypot(curX - downX, curY - downY);
                    if (totalDisp >= tapSlopPx) {
                        exceededTapSlop = true;
                    }

                    float dx = curX - lastX;
                    float dy = curY - lastY;
                    accumX += dx;
                    accumY += dy;

                    int stepX = (int) (accumX / cellStepPx);
                    int stepY = (int) (accumY / cellStepPx);
                    if (stepX != 0 || stepY != 0) {
                        accumX -= stepX * cellStepPx;
                        accumY -= stepY * cellStepPx;
                        didEmitMove = true;
                        Haptics.tick(getContext());
                        if (listener != null) {
                            listener.onMove(stepX, stepY);
                        }
                    }
                }

                lastX = curX;
                lastY = curY;
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_POINTER_UP: {
                int upIdx = event.getActionIndex();
                int upId = event.getPointerId(upIdx);
                if (upId == activePointerId) {
                    int newIdx = -1;
                    for (int i = 0; i < event.getPointerCount(); i++) {
                        if (i != upIdx) {
                            newIdx = i;
                            break;
                        }
                    }
                    if (newIdx >= 0) {
                        activePointerId = event.getPointerId(newIdx);
                        lastX = event.getX(newIdx);
                        lastY = event.getY(newIdx);
                        cursorX = clamp(lastX, 0f, getWidth());
                        cursorY = clamp(lastY, 0f, getHeight());
                    } else {
                        activePointerId = MotionEvent.INVALID_POINTER_ID;
                    }
                }
                if (upId == secondPointerId) {
                    secondPointerId = MotionEvent.INVALID_POINTER_ID;
                }
                accumX = 0f;
                accumY = 0f;
                invalidate();
                return true;
            }

            case MotionEvent.ACTION_UP: {
                long elapsed = SystemClock.uptimeMillis() - downTimeMs;
                int idx = event.findPointerIndex(activePointerId);
                if (idx >= 0 && maxPointerCount == 1) {
                    float upX = event.getX(idx);
                    float upY = event.getY(idx);
                    if (hypot(upX - downX, upY - downY) >= tapSlopPx) {
                        exceededTapSlop = true;
                    }
                }

                if (maxPointerCount == 2 && twoFingerCandidate && !didEmitMove && !twoFingerDismissed
                        && elapsed < TWO_FINGER_TAP_TIMEOUT_MS) {
                    Haptics.tick(getContext());
                    if (listener != null) {
                        listener.onTwoFingerTap();
                    }
                } else if (maxPointerCount == 1 && !didEmitMove && !exceededTapSlop
                        && elapsed < TAP_TIMEOUT_MS) {
                    Haptics.click(getContext());
                    performClick();
                    if (listener != null) {
                        listener.onTap();
                    }
                }

                resetTouchState();
                return true;
            }

            case MotionEvent.ACTION_CANCEL: {
                resetTouchState();
                return true;
            }

            default:
                return super.onTouchEvent(event);
        }
    }

    private void resetTouchState() {
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        secondPointerId = MotionEvent.INVALID_POINTER_ID;
        accumX = 0f;
        accumY = 0f;
        touchActive = false;
        twoFingerCandidate = false;
        twoFingerDismissed = false;
        lastAnimNanos = 0L;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float r = Math.min(cornerPx, Math.min(w, h) * 0.5f);

        // Smooth puck fade-in/out at display refresh rate
        long nowNanos = System.nanoTime();
        float dt = lastAnimNanos == 0L ? 0.016f : (nowNanos - lastAnimNanos) / 1_000_000_000f;
        if (dt < 0.002f) dt = 0.002f;
        else if (dt > 0.05f) dt = 0.05f;
        lastAnimNanos = nowNanos;

        float targetAlpha = touchActive ? 1f : 0f;
        float rate = touchActive ? 26f : 14f;
        activeAlpha += (targetAlpha - activeAlpha) * Math.min(1f, rate * dt);
        if (Math.abs(targetAlpha - activeAlpha) < 0.01f) {
            activeAlpha = targetAlpha;
        }

        // 1. Matte #0B0B0B pad surface
        canvas.drawRoundRect(surfaceRect, r, r, surfacePaint);

        canvas.save();
        canvas.clipPath(clipPath);

        // 2. Evenly spaced whisper-faint 1.5dp #222222 precision dot matrix
        float marginX = 12f * density;
        float marginY = 12f * density;
        float usableW = w - marginX * 2f;
        float usableH = h - marginY * 2f;
        if (usableW > dotSpacingPx && usableH > dotSpacingPx) {
            int cols = Math.max(1, (int) Math.floor(usableW / dotSpacingPx));
            int rows = Math.max(1, (int) Math.floor(usableH / dotSpacingPx));
            float startX = (w - cols * dotSpacingPx) * 0.5f;
            float startY = (h - rows * dotSpacingPx) * 0.5f;

            dotPaint.setColor(OPXY_DOT_GRID);
            for (int row = 0; row <= rows; row++) {
                float py = startY + row * dotSpacingPx;
                for (int col = 0; col <= cols; col++) {
                    float px = startX + col * dotSpacingPx;
                    canvas.drawCircle(px, py, dotRadiusPx, dotPaint);
                }
            }
        }

        // 3. Quiet idle hint (fades out cleanly while touching)
        int hintAlpha = Math.round(0xB8 * (1f - activeAlpha));
        if (hintAlpha > 8) {
            hintPaint.setColor(withAlpha(OPXY_MUTED, hintAlpha));
            Paint.FontMetrics fm = hintPaint.getFontMetrics();
            float hintY = (h * 0.5f) - ((fm.ascent + fm.descent) * 0.5f);
            canvas.drawText(IDLE_HINT, w * 0.5f, hintY, hintPaint);
        }

        // 4. Single crisp #FF4500 circular touch puck + subtle soft concentric ring while dragging
        if (activeAlpha > 0.01f) {
            float ringR = ringRadiusPx * (0.72f + 0.28f * activeAlpha);
            ringFillPaint.setColor(withAlpha(OPXY_VERMILION, Math.round(0x1C * activeAlpha)));
            ringStrokePaint.setColor(withAlpha(OPXY_VERMILION, Math.round(0x66 * activeAlpha)));
            canvas.drawCircle(cursorX, cursorY, ringR, ringFillPaint);
            canvas.drawCircle(cursorX, cursorY, ringR, ringStrokePaint);

            float puckR = puckRadiusPx * (0.85f + 0.15f * activeAlpha);
            puckPaint.setColor(withAlpha(OPXY_VERMILION, Math.round(255f * activeAlpha)));
            canvas.drawCircle(cursorX, cursorY, puckR, puckPaint);
        }

        canvas.restore();

        // 5. Subtle 1dp #222222 perimeter
        borderPaint.setColor(touchActive ? OPXY_PERIMETER_ACTIVE : OPXY_PERIMETER);
        float borderCorner = Math.max(0f, r - borderStrokePx * 0.5f);
        canvas.drawRoundRect(borderRect, borderCorner, borderCorner, borderPaint);

        if (Math.abs(targetAlpha - activeAlpha) >= 0.01f) {
            postInvalidateOnAnimation();
        }
    }

    private static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float hypot(float dx, float dy) {
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
