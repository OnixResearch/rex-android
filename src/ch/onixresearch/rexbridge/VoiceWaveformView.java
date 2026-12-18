package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;

/**
 * Teenage Engineering OP-1 / TP-7 vertical pill-bar level meter.
 *
 * Renders sleek matte #202020 inactive pill bars that illuminate cleanly to crisp warm
 * #F2F1ED ink with a single #FF4500 TE Vermilion peak indicator on the loudest column.
 */
public final class VoiceWaveformView extends View {
    private static final int BAR_COUNT = 18;
    private static final float MIN_RMS_DB = -2.0f;
    private static final float MAX_RMS_DB = 10.0f;
    private static final float MIN_BAR_FRACTION = 0.14f;
    private static final long AMPLITUDE_DECAY_DELAY_MS = 380L;
    private static final long PEAK_HOLD_MS = 280L;

    // Authentic OP-XY / TP-7 True Neutral Monochrome + TE Vermilion Peak
    private static final int OPXY_INACTIVE_PILL = 0xFF202020;
    private static final int OPXY_ACTIVE_INK = 0xFFF2F1ED;
    private static final int OPXY_IDLE_INK = 0xFF8A8A88;
    private static final int OPXY_VERMILION = 0xFFFF4500;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF pillRect = new RectF();

    private final float[] barWeights = new float[BAR_COUNT];
    private final float[] barPhases = new float[BAR_COUNT];
    private final float[] barHeights = new float[BAR_COUNT];
    private final float[] barPeaks = new float[BAR_COUNT];
    private final long[] barPeakHoldUntilMs = new long[BAR_COUNT];

    private float density = 2.75f;
    private float targetAmplitude = 0f;
    private float smoothedAmplitude = 0f;
    private float animPhase = 0f;
    private long lastFrameNanos = 0L;
    private long lastAmplitudeMs = 0L;
    private boolean active = false;
    private boolean frameScheduled = false;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (!active || !isAttachedToWindow() || getVisibility() != VISIBLE) {
                lastFrameNanos = 0L;
                return;
            }

            float dt;
            if (lastFrameNanos == 0L) {
                dt = 0.016f;
            } else {
                dt = (frameTimeNanos - lastFrameNanos) / 1_000_000_000.0f;
                if (dt < 0.004f) dt = 0.004f;
                else if (dt > 0.05f) dt = 0.05f;
            }
            lastFrameNanos = frameTimeNanos;

            long nowMs = SystemClock.uptimeMillis();
            if (nowMs - lastAmplitudeMs > AMPLITUDE_DECAY_DELAY_MS) {
                targetAmplitude = Math.max(0f, targetAmplitude - dt * 2.4f);
            }

            float ampRate = (targetAmplitude > smoothedAmplitude) ? 22.0f : 10.0f;
            smoothedAmplitude += (targetAmplitude - smoothedAmplitude) * Math.min(1.0f, ampRate * dt);
            animPhase += dt * (3.2f + smoothedAmplitude * 5.2f);

            for (int i = 0; i < BAR_COUNT; i++) {
                float p = barPhases[i];
                float idleWave = 0.5f + 0.5f * (float) Math.sin(animPhase * 0.72f + p);
                float activeWave = 0.5f + 0.5f * (float) Math.sin(animPhase * 1.90f + p * 1.65f);
                float harmonic = 0.5f + 0.5f * (float) Math.cos(animPhase * 1.20f - p * 1.25f);

                float idleLevel = MIN_BAR_FRACTION + 0.09f * idleWave * barWeights[i];
                float speechBoost = smoothedAmplitude * barWeights[i] * (0.56f + 0.30f * activeWave + 0.14f * harmonic);
                float desired = idleLevel + speechBoost;
                if (desired < MIN_BAR_FRACTION) desired = MIN_BAR_FRACTION;
                else if (desired > 1.0f) desired = 1.0f;

                float rate = (desired > barHeights[i]) ? 26.0f : 13.0f;
                barHeights[i] += (desired - barHeights[i]) * Math.min(1.0f, rate * dt);

                if (barHeights[i] >= barPeaks[i]) {
                    barPeaks[i] = barHeights[i];
                    barPeakHoldUntilMs[i] = nowMs + PEAK_HOLD_MS;
                } else if (nowMs >= barPeakHoldUntilMs[i]) {
                    barPeaks[i] = Math.max(barHeights[i], barPeaks[i] - dt * 1.10f);
                }
            }

            invalidate();
            scheduleNextFrame();
        }
    };

    public VoiceWaveformView(Context context) {
        super(context);
        init(context);
    }

    public VoiceWaveformView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public VoiceWaveformView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        barPaint.setStyle(Paint.Style.FILL);

        float center = (BAR_COUNT - 1) * 0.5f;
        for (int i = 0; i < BAR_COUNT; i++) {
            float dist = (i - center) / Math.max(1f, center); // -1..1
            float weight = 0.38f + 0.62f * (float) Math.exp(-2.0 * dist * dist);
            barWeights[i] = weight;
            barPhases[i] = i * 0.62f + (i % 3) * 0.39f;
            barHeights[i] = MIN_BAR_FRACTION;
            barPeaks[i] = MIN_BAR_FRACTION;
            barPeakHoldUntilMs[i] = 0L;
        }
    }

    /**
     * Feed live microphone RMS amplitude in dB (SpeechRecognizer.onRmsChanged typically -2..10 dB).
     */
    public void setAmplitude(float rmsDb) {
        float norm = (rmsDb - MIN_RMS_DB) / (MAX_RMS_DB - MIN_RMS_DB);
        if (norm < 0f) norm = 0f;
        else if (norm > 1f) norm = 1f;
        targetAmplitude = (float) Math.pow(norm, 0.80);
        lastAmplitudeMs = SystemClock.uptimeMillis();
        if (!active && getVisibility() == VISIBLE && isAttachedToWindow()) {
            setActive(true);
        }
    }

    /**
     * Explicitly enable/disable the 60/120Hz Choreographer animation loop.
     */
    public void setActive(boolean running) {
        if (this.active == running) return;
        this.active = running;
        if (running) {
            lastFrameNanos = 0L;
            if (isAttachedToWindow() && getVisibility() == VISIBLE) {
                scheduleNextFrame();
            }
        } else {
            cancelFrame();
            targetAmplitude = 0f;
            smoothedAmplitude = 0f;
            for (int i = 0; i < BAR_COUNT; i++) {
                barHeights[i] = MIN_BAR_FRACTION;
                barPeaks[i] = MIN_BAR_FRACTION;
                barPeakHoldUntilMs[i] = 0L;
            }
            invalidate();
        }
    }

    private void scheduleNextFrame() {
        if (frameScheduled) return;
        frameScheduled = true;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void cancelFrame() {
        if (!frameScheduled) return;
        frameScheduled = false;
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        lastFrameNanos = 0L;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (active && getVisibility() == VISIBLE) {
            scheduleNextFrame();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelFrame();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && active && isAttachedToWindow()) {
            scheduleNextFrame();
        } else if (visibility != VISIBLE) {
            cancelFrame();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int padL = getPaddingLeft();
        int padR = getPaddingRight();
        int padT = getPaddingTop();
        int padB = getPaddingBottom();

        int availW = getWidth() - padL - padR;
        int availH = getHeight() - padT - padB;
        if (availW <= 0 || availH <= 0) return;

        float centerY = padT + availH * 0.5f;
        float trackH = Math.max(4f * density, availH * 0.86f);
        float trackTop = centerY - trackH * 0.5f;
        float trackBot = centerY + trackH * 0.5f;

        float slotW = availW / (float) BAR_COUNT;
        float barGap = Math.max(2f * density * 0.65f, slotW * 0.42f);
        float barW = Math.max(2.2f * density * 0.55f, slotW - barGap);
        float radius = barW * 0.5f;

        // Identify the single loudest column for the iconic TE Vermilion peak indicator
        int peakBarIdx = BAR_COUNT / 2;
        float highestPeak = -1f;
        if (active) {
            for (int i = 0; i < BAR_COUNT; i++) {
                float p = Math.max(barHeights[i], barPeaks[i]);
                if (p > highestPeak) {
                    highestPeak = p;
                    peakBarIdx = i;
                }
            }
        }

        for (int i = 0; i < BAR_COUNT; i++) {
            float cx = padL + slotW * (i + 0.5f);
            float left = cx - barW * 0.5f;
            float right = cx + barW * 0.5f;

            // 1. Sleek #202020 full-height inactive vertical pill track
            barPaint.setColor(OPXY_INACTIVE_PILL);
            pillRect.set(left, trackTop, right, trackBot);
            canvas.drawRoundRect(pillRect, radius, radius, barPaint);

            // 2. Clean illuminated pill bar centered vertically in warm #F2F1ED ink
            float level = barHeights[i];
            float litH = Math.max(barW, trackH * level);
            float litTop = centerY - litH * 0.5f;
            float litBot = centerY + litH * 0.5f;

            if (active && i == peakBarIdx) {
                // Single TE Vermilion (#FF4500) peak indicator bar & dot on the loudest column
                barPaint.setColor(OPXY_ACTIVE_INK);
                pillRect.set(left, litTop, right, litBot);
                canvas.drawRoundRect(pillRect, radius, radius, barPaint);

                float peakH = Math.max(litH, trackH * Math.max(level, barPeaks[i]));
                float peakTop = Math.max(trackTop, centerY - peakH * 0.5f);
                float dotR = Math.max(radius, 1.5f * density);
                barPaint.setColor(OPXY_VERMILION);
                canvas.drawCircle(cx, peakTop + dotR, dotR, barPaint);
            } else {
                barPaint.setColor(active ? OPXY_ACTIVE_INK : OPXY_IDLE_INK);
                pillRect.set(left, litTop, right, litBot);
                canvas.drawRoundRect(pillRect, radius, radius, barPaint);
            }
        }
    }
}
