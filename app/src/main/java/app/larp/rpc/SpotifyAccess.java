package app.larp.rpc;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;

/**
 * Android grants media session access to an enabled listener. Intentionally no notification
 * callbacks, content reads, dismissal or posting. Only the user-started service looks up playback.
 */
public final class SpotifyAccess extends NotificationListenerService {
  // Keep the existing Android component name so upgrades retain the user's notification grant.
  static boolean enabled(android.content.SharedPreferences prefs, Rules.MusicApp app) {
    return app != null && prefs.getBoolean(app.sync, false) && prefs.getBoolean(app.enabled, false);
  }

  static ComponentName component(Context c) {
    return new ComponentName(c, SpotifyAccess.class);
  }

  static boolean allowed(Context c) {
    try {
      ComponentName name = component(c);
      if (Build.VERSION.SDK_INT >= 27)
        return c.getSystemService(NotificationManager.class)
            .isNotificationListenerAccessGranted(name);
      String list =
          Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
      if (list != null)
        for (String item : list.split(":"))
          if (name.equals(ComponentName.unflattenFromString(item))) return true;
    } catch (RuntimeException unavailable) {
      // Restricted profile or device without notification listener support.
    }
    return false;
  }
}
