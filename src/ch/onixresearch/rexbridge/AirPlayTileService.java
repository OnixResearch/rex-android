package ch.onixresearch.rexbridge;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Android Quick Settings tile for one-tap access to the unified AirPlay control deck.
 */
public final class AirPlayTileService extends TileService {

    private static final int REQUEST_CODE_AIRPLAY_SHEET = 702;

    public static void requestRefresh(Context ctx) {
        if (ctx == null) return;
        try {
            requestListeningState(ctx, new ComponentName(ctx, AirPlayTileService.class));
        } catch (Exception ignored) {}
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();

        long age = System.currentTimeMillis() - BridgePrefs.getLastUpdatedMs(this);
        if (age > 8000L) {
            FleetClient.runAsync(new Runnable() {
                @Override
                public void run() {
                    final FleetModels.FleetSnapshot live = FleetClient.fetchStatus(AirPlayTileService.this);
                    if (live != null) {
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            @Override
                            public void run() {
                                updateTile();
                            }
                        });
                    }
                }
            });
        }
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;

        tile.setLabel("AirPlay");
        if (AirPlayBridge.anyActive(this)) {
            tile.setState(Tile.STATE_ACTIVE);
            String summary = AirPlayBridge.activeSummary(this);
            tile.setSubtitle((summary != null && !summary.isEmpty()) ? ("Live · " + summary) : "Live");
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            int count = AirPlayBridge.installedCount(this);
            tile.setSubtitle("Ready · " + count + " apps");
        }
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Intent launchIntent = new Intent(this, AirPlaySheetActivity.class);
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pi = PendingIntent.getActivity(
                    this,
                    REQUEST_CODE_AIRPLAY_SHEET,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            startActivityAndCollapse(pi);
        } else {
            startActivity(launchIntent);
        }
    }
}
