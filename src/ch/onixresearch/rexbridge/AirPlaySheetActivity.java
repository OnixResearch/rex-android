package ch.onixresearch.rexbridge;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * Translucent no-dim host activity launched from {@link AirPlayTileService} to present
 * the AirPlay bottom sheet over any foreground app and finish cleanly on dismiss.
 */
public final class AirPlaySheetActivity extends Activity {

    private static final long INITIAL_FOCUS_GRACE_MS = 180L;
    private static final long FOCUS_RECHECK_DELAY_MS = 220L;
    private static final long CHOREOGRAPHY_TIMEOUT_MS = 10000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean sheetShown = false;
    private boolean sawFocusLoss = false;
    private boolean choreographyInFlight = false;
    private long sheetShownAtMs = 0L;

    private final Runnable choreographyTimeout = new Runnable() {
        @Override
        public void run() {
            choreographyInFlight = false;
            finishQuietly();
        }
    };

    private final Runnable focusRecheck = new Runnable() {
        @Override
        public void run() {
            if (sheetShown && !choreographyInFlight && hasWindowFocus()) {
                finishQuietly();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Window w = getWindow();
        if (w != null) {
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }

        View root = new View(this);
        root.setBackgroundColor(0x00000000);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!choreographyInFlight) {
                    finishQuietly();
                }
            }
        });
        setContentView(root);

        root.post(new Runnable() {
            @Override
            public void run() {
                if (isFinishing() || isDestroyed() || sheetShown) return;
                sheetShown = true;
                sheetShownAtMs = SystemClock.uptimeMillis();
                AirPlayBridge.showSheet(AirPlaySheetActivity.this);
            }
        });
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!sheetShown) return;

        if (!hasFocus) {
            sawFocusLoss = true;
            handler.removeCallbacks(focusRecheck);
            return;
        }

        if (choreographyInFlight) {
            return;
        }

        long elapsed = SystemClock.uptimeMillis() - sheetShownAtMs;
        if (sawFocusLoss || elapsed >= INITIAL_FOCUS_GRACE_MS) {
            finishQuietly();
        } else {
            handler.removeCallbacks(focusRecheck);
            handler.postDelayed(focusRecheck, FOCUS_RECHECK_DELAY_MS);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (sheetShown && !choreographyInFlight) {
            finishQuietly();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(choreographyTimeout);
        handler.removeCallbacks(focusRecheck);
        super.onDestroy();
    }

    void beginChoreography() {
        choreographyInFlight = true;
        handler.removeCallbacks(focusRecheck);
        handler.removeCallbacks(choreographyTimeout);
        handler.postDelayed(choreographyTimeout, CHOREOGRAPHY_TIMEOUT_MS);
    }

    void endChoreographyAndFinish() {
        choreographyInFlight = false;
        handler.removeCallbacks(choreographyTimeout);
        finishQuietly();
    }

    private void finishQuietly() {
        if (!isFinishing() && !isDestroyed()) {
            finish();
        }
    }
}
