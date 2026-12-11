package org.aevora.pocket;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.SystemClock;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** The Android-owned Quick Settings entry point for one foreground voice prompt. */
public final class TalkTile extends TileService {
    static final String LABEL = "ECHO Talk";

    @Override public void onStartListening() {
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setLabel(LABEL);
        tile.setSubtitle("One voice prompt");
        tile.setState(Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @Override public void onClick() {
        if (isLocked()) unlockAndRun(this::openTalk);
        else openTalk();
    }

    @SuppressWarnings("deprecation")
    private void openTalk() {
        Intent launch = TalkLaunch.issue(this, SystemClock.elapsedRealtime());
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pending = PendingIntent.getActivity(this, 0, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT);
            startActivityAndCollapse(pending);
        } else startActivityAndCollapse(launch);
    }

}
