// SPDX-License-Identifier: Apache-2.0
package ks.alarmo;

import android.content.Context;
import android.os.PowerManager;
import android.view.View;
import me.jxl.kiosk.plugins.KsTheme;
import me.jxl.kiosk.plugins.OverlayFactory;

/**
 * A see-through dot that keeps Android from turning the display off by itself, as Kiosk Satellite's own Keep screen on
 * does. Putting off the screensaver does not cover that. The lock ends with the dot, and by itself after [limit].
 */
final class StayAwake implements OverlayFactory {
    private final long limit;
    /** Main thread only. */
    private PowerManager.WakeLock lock;

    StayAwake(long limit) { this.limit = limit; }

    @SuppressWarnings("deprecation") // The window's flag belongs to Kiosk Satellite. A plugin has no other way.
    @Override public View create(Context context, KsTheme theme) {
        View dot = new View(context);
        dot.setKeepScreenOn(true);
        release();
        try {
            PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (power != null) {
                lock = power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "alarmo-panel:alarm");
                lock.setReferenceCounted(false);
                lock.acquire(limit);
            }
        } catch (RuntimeException refused) {
            // The display may then go off, and comes back on with the next event.
            lock = null;
        }
        return dot;
    }

    @Override public void onDestroy(View view) { release(); }

    private void release() {
        PowerManager.WakeLock held = lock;
        lock = null;
        try { if (held != null && held.isHeld()) held.release(); } catch (RuntimeException over) { /* It ran out just now. */ }
    }
}
