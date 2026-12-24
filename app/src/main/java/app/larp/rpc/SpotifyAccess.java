package app.larp.rpc;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * Android media-session permission and on-demand lookup for the optional Wavelet player fallback.
 */
public final class SpotifyAccess extends NotificationListenerService {
  private static volatile SpotifyAccess listener;

  @Override
  public void onListenerConnected() {
    listener = this;
  }

  @Override
  public void onListenerDisconnected() {
    if (listener == this) listener = null;
  }

  @Override
  public void onDestroy() {
    if (listener == this) listener = null;
    super.onDestroy();
  }

  // No notification callbacks, history or cached song. Only called for an opted-in check or
  // session.
  static MusicReader.Reading waveletControls(Context context) {
    if (!Data.prefs(context).getBoolean(WaveletControls.OPT_IN, false)
        || !enabled(Data.prefs(context), Rules.MusicApp.WAVELET)
        || !allowed(context)) return new MusicReader.Reading(MusicReader.Signal.DENIED);
    SpotifyAccess service = listener;
    if (service == null) {
      try {
        requestRebind(component(context));
      } catch (RuntimeException ignored) {
      }
      return new MusicReader.Reading(MusicReader.Signal.RECONNECT);
    }
    try {
      StatusBarNotification[] active = service.getActiveNotifications();
      if (active == null) return new MusicReader.Reading(MusicReader.Signal.RECONNECT);
      for (StatusBarNotification item : active) {
        if (item == null
            || !MusicReader.WAVELET.equals(item.getPackageName())
            || item.getId() != WaveletControls.NOTICE
            || !android.os.Process.myUserHandle().equals(item.getUser())) continue;
        MusicReader.Reading reading =
            WaveletControls.inspect(
                context, item.getPackageName(), item.getId(), item.getNotification());
        if (reading.signal != MusicReader.Signal.NO_CONTROLS) return reading;
      }
    } catch (RuntimeException blocked) {
      return new MusicReader.Reading(MusicReader.Signal.RECONNECT);
    }
    return new MusicReader.Reading(MusicReader.Signal.NO_CONTROLS);
  }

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
