package app.larp.rpc;

import static app.larp.rpc.MusicReader.*;
import static app.larp.rpc.Rules.*;

import android.app.Notification;
import android.content.Context;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.SystemClock;

/**
 * Read the controls published by dev.wavelet.app.service.PlaybackService, only on explicit opt-in.
 */
final class WaveletControls {
  static final String OPT_IN = "wavelet.controls";
  static final int NOTICE = 7;

  private WaveletControls() {}

  static Reading inspect(Context context, String pkg, int id, Notification n) {
    if (!WAVELET.equals(pkg)
        || id != NOTICE
        || n == null
        || !"playback".equals(n.getChannelId())
        || n.extras == null) return new Reading(Signal.NO_CONTROLS);
    // Wavelet 0.5.0 uses a MediaStyle notification. Its middle action describes the
    // action the user could take now, so Play means the current track is paused.
    if (!"android.app.Notification$MediaStyle"
            .equals(n.extras.getString(Notification.EXTRA_TEMPLATE))
        && !n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION))
      return new Reading(Signal.NO_CONTROLS);
    boolean pause = false;
    if (n.actions != null) {
      for (Notification.Action action : n.actions) {
        if (action == null || action.title == null) continue;
        String label = action.title.toString().trim();
        if ("Play".equalsIgnoreCase(label)) return new Reading(Signal.PAUSED);
        if ("Pause".equalsIgnoreCase(label)) pause = true;
      }
    }
    String title = displayText(n.extras.getCharSequence(Notification.EXTRA_TITLE));
    if ("Advertisement".equals(title)) return new Reading(Signal.AD);
    boolean playing = false;
    try {
      MediaSession.Token token = n.extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
      if (token != null) {
        MediaController player = new MediaController(context, token);
        if (!WAVELET.equals(player.getPackageName())) return new Reading(Signal.NO_CONTROLS);
        PlaybackState state = player.getPlaybackState();
        if (state != null) {
          if (state.getState() == PlaybackState.STATE_PAUSED
              || state.getState() == PlaybackState.STATE_STOPPED) return new Reading(Signal.PAUSED);
          if (state.getState() != PlaybackState.STATE_PLAYING) return new Reading(Signal.WAITING);
          playing = true;
          Song complete =
              snapshot(
                  WAVELET,
                  player.getMetadata(),
                  state,
                  System.currentTimeMillis(),
                  SystemClock.elapsedRealtime());
          if (complete != null && (title.isEmpty() || complete.title.equals(clean(title, 120))))
            return new Reading(complete);
        }
      }
    } catch (RuntimeException unavailable) {
      // The exact player controls can still report playback when session access is restricted.
    }
    if (!playing && !pause) return new Reading(Signal.WAITING);
    String artist = displayText(n.extras.getCharSequence(Notification.EXTRA_TEXT));
    if (title.isEmpty() || ("Wavelet".equals(title) && artist.isEmpty()))
      return new Reading(Signal.TITLE_MISSING);
    // No reliable position is available from the notification text. Never invent a timer or URL.
    return new Reading(new Song(MusicApp.WAVELET, title, artist, "", 0, 0));
  }
}
