package ch.onixresearch.rexbridge;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;

/**
 * Minimalist OP-XY vertical letter rail (★, A..Z, #) in Swiss sans-serif-medium
 * with a clean circular vermilion active badge and detent haptics.
 */
public final class AlphaScrubberView extends View {

    public interface Listener {
        void onLetterSelected(char letter, float centerY);
        void onScrubEnd();
    }

    private static final char[] LETTERS = new char[] {
            '★',
            'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M',
            'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z',
            '#'
    };

    private static final int OPXY_BLACK = 0xFF000000;
    private static final int OPXY_ORANGE = 0xFFFF4500;
    private static final int OPXY_INK = 0xFFF2F1ED;
    private static final int OPXY_RAIL_TEXT = 0xFF6E6E6C;

    private static final float TEXT_SIZE_SP = 9.5f;
    private static final float DEFAULT_WIDTH_DP = 24f;

    private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint endpointLetterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeLetterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activeBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Listener listener;
    private int activeIndex = -1;
    private boolean scrubbing = false;
    private float density = 1f;

    public AlphaScrubberView(Context ctx) {
        super(ctx);
        init(ctx);
    }

    public AlphaScrubberView(Context ctx, AttributeSet attrs) {
        super(ctx, attrs);
        init(ctx);
    }

    public AlphaScrubberView(Context ctx, AttributeSet attrs, int defStyleAttr) {
        super(ctx, attrs, defStyleAttr);
        init(ctx);
    }

    private void init(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        density = dm.density;
        float textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SIZE_SP, dm);
        Typeface sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        Typeface sansBold = Typeface.create("sans-serif", Typeface.BOLD);

        letterPaint.setTextSize(textPx);
        letterPaint.setTypeface(sansMedium);
        letterPaint.setTextAlign(Paint.Align.CENTER);
        letterPaint.setColor(OPXY_RAIL_TEXT);

        endpointLetterPaint.setTextSize(textPx);
        endpointLetterPaint.setTypeface(sansMedium);
        endpointLetterPaint.setTextAlign(Paint.Align.CENTER);
        endpointLetterPaint.setColor(OPXY_INK);

        activeLetterPaint.setTextSize(textPx);
        activeLetterPaint.setTypeface(sansBold);
        activeLetterPaint.setTextAlign(Paint.Align.CENTER);
        activeLetterPaint.setColor(OPXY_BLACK);

        activeBadgePaint.setStyle(Paint.Style.FILL);
        activeBadgePaint.setColor(OPXY_ORANGE);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desiredW = Math.round(DEFAULT_WIDTH_DP * density) + getPaddingLeft() + getPaddingRight();
        int desiredH = Math.round(LETTERS.length * 14f * density) + getPaddingTop() + getPaddingBottom();
        int width = resolveSize(desiredW, widthMeasureSpec);
        int height = resolveSize(desiredH, heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int availH = getHeight() - getPaddingTop() - getPaddingBottom();
        int availW = getWidth() - getPaddingLeft() - getPaddingRight();
        if (availH <= 0 || availW <= 0) return;

        float slotH = (float) availH / LETTERS.length;
        float centerX = getPaddingLeft() + availW * 0.5f;
        float badgeRadius = Math.min(availW * 0.44f, Math.max(7.5f * density, slotH * 0.52f));

        Paint.FontMetrics fm = letterPaint.getFontMetrics();
        float baselineOffset = -(fm.ascent + fm.descent) * 0.5f;

        for (int i = 0; i < LETTERS.length; i++) {
            float centerY = getPaddingTop() + (i + 0.5f) * slotH;
            boolean active = (i == activeIndex);
            boolean endpoint = (i == 0 || i == LETTERS.length - 1);

            if (active) {
                canvas.drawCircle(centerX, centerY, badgeRadius, activeBadgePaint);
            }

            Paint textPaint = active
                    ? activeLetterPaint
                    : (endpoint ? endpointLetterPaint : letterPaint);
            canvas.drawText(
                    LETTERS,
                    i,
                    1,
                    centerX,
                    centerY + baselineOffset,
                    textPaint
            );
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                scrubbing = true;
                requestParentDisallowIntercept(true);
                updateSelectionForY(event.getY());
                return true;

            case MotionEvent.ACTION_MOVE:
                if (scrubbing) {
                    requestParentDisallowIntercept(true);
                    updateSelectionForY(event.getY());
                    return true;
                }
                return false;

            case MotionEvent.ACTION_UP:
                if (scrubbing) {
                    finishScrub();
                    performClick();
                    return true;
                }
                return false;

            case MotionEvent.ACTION_CANCEL:
                if (scrubbing) {
                    finishScrub();
                    return true;
                }
                return false;

            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private void updateSelectionForY(float y) {
        int availH = getHeight() - getPaddingTop() - getPaddingBottom();
        if (availH <= 0) return;

        float rel = (y - getPaddingTop()) / (float) availH;
        int idx = (int) Math.floor(rel * LETTERS.length);
        if (idx < 0) idx = 0;
        if (idx >= LETTERS.length) idx = LETTERS.length - 1;

        if (idx != activeIndex) {
            activeIndex = idx;
            Haptics.tick(getContext());
            invalidate();
            if (listener != null) {
                float slotH = (float) availH / LETTERS.length;
                float centerY = getPaddingTop() + (idx + 0.5f) * slotH;
                listener.onLetterSelected(LETTERS[idx], centerY);
            }
        }
    }

    private void finishScrub() {
        scrubbing = false;
        requestParentDisallowIntercept(false);
        if (activeIndex != -1) {
            activeIndex = -1;
            invalidate();
        }
        if (listener != null) {
            listener.onScrubEnd();
        }
    }

    private void requestParentDisallowIntercept(boolean disallow) {
        ViewParent parent = getParent();
        if (parent != null) {
            parent.requestDisallowInterceptTouchEvent(disallow);
        }
    }
}
