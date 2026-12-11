package org.aevora.pocket;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.util.UUID;

/** A fresh, one-use request to open the exported chat for a foreground voice prompt. */
final class TalkLaunch {
    static final String ACTION = "org.aevora.pocket.QUICK_TALK";
    private static final long WINDOW_MS = 10_000;
    private static String outstanding;
    private static long expiry;

    private TalkLaunch() {}

    static synchronized Intent issue(Context context, long now) {
        outstanding = "aevora-echo-talk:" + UUID.randomUUID();
        expiry = now + WINDOW_MS;
        return new Intent(context, Chat.class).setAction(ACTION).setData(Uri.parse(outstanding))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    static synchronized long consume(Intent intent, long now) {
        if (intent == null || !ACTION.equals(intent.getAction()) || outstanding == null
                || !outstanding.equals(intent.getDataString())) return 0;
        outstanding = null;
        return now < expiry ? expiry : 0;
    }
}
