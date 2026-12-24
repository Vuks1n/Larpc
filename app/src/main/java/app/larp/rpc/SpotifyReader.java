package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.*;
import java.util.List;

/** Only attach metadata callbacks to the Spotify player, on the sharing worker. */
final class SpotifyReader implements PresenceService.MusicSource {
  static final String APP = "com.spotify.music", LITE = "com.spotify.lite";
  private final Context context;
  private final Handler worker;
  private final MediaSessionManager manager;
  private final Runnable changed;
  private boolean observing, closed;
  private MediaController player;
  private long nextScan;
  private final MediaSessionManager.OnActiveSessionsChangedListener sessions = list -> wake(true);
  private final MediaController.Callback callback =
      new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
          wake(false);
        }

        @Override
        public void onMetadataChanged(MediaMetadata data) {
          wake(false);
        }

        @Override
        public void onSessionDestroyed() {
          wake(true);
        }
      };

  SpotifyReader(Context context, Handler worker, Runnable changed) {
    this.context = context;
    this.worker = worker;
    this.changed = changed;
    manager = context.getSystemService(MediaSessionManager.class);
  }

  private void wake(boolean scan) {
    if (closed) return;
    if (scan) nextScan = 0;
    // Spotify can update its metadata and playback state in separate Binder calls.
    worker.removeCallbacks(changed);
    worker.postDelayed(changed, 180);
  }

  public boolean granted() {
    return !closed && manager != null && SpotifyAccess.allowed(context);
  }

  static boolean supported(String pkg) {
    return APP.equals(pkg) || LITE.equals(pkg);
  }

  private void watch(MediaController next) {
    if (player == next
        || (player != null
            && next != null
            && player.getSessionToken().equals(next.getSessionToken()))) return;
    if (player != null) {
      try {
        player.unregisterCallback(callback);
      } catch (RuntimeException ignored) {
      }
    }
    player = next;
    if (player != null) player.registerCallback(callback, worker);
  }

  private static MediaController find(Context context, MediaSessionManager manager) {
    List<MediaController> active = manager.getActiveSessions(SpotifyAccess.component(context));
    MediaController candidate = null;
    for (MediaController control : active) {
      if (!supported(control.getPackageName())) continue;
      if (candidate == null) candidate = control;
      PlaybackState state = control.getPlaybackState();
      if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
        candidate = control;
        break;
      }
    }
    return candidate;
  }

  private void scan() {
    watch(find(context, manager));
    nextScan = SystemClock.elapsedRealtime() + (player == null ? 4000 : 15000);
  }

  // Never publish descriptions or metadata URIs as display text.
  private static String field(MediaMetadata data, String... keys) {
    for (String key : keys) {
      String s = clean(data.getString(key), 160);
      if (s.isEmpty()
          || s.startsWith("/")
          || s.contains("://")
          || s.startsWith("spotify:")
          || s.startsWith("file:")) continue;
      return s;
    }
    return "";
  }

  static Song snapshot(
      String pkg, MediaMetadata data, PlaybackState state, long now, long elapsed) {
    if (!supported(pkg)
        || state == null
        || state.getState() != PlaybackState.STATE_PLAYING
        || data == null) return null;
    String title =
        field(data, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    if (title.isEmpty()) return null;
    String artist =
        field(
            data,
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
    String id = data.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
    if (Song.publicTrack(id).isEmpty()) id = data.getString(MediaMetadata.METADATA_KEY_MEDIA_URI);
    long duration = data.getLong(MediaMetadata.METADATA_KEY_DURATION);
    long position = state.getPosition(), updated = state.getLastPositionUpdateTime();
    float speed = state.getPlaybackSpeed();
    long start = 0;
    if (position >= 0
        && position < 86400000L
        && speed > 0
        && speed <= 4
        && updated > 0
        && updated <= elapsed) {
      long advance = elapsed - updated;
      long offset = (long) (position / (double) speed) + advance;
      if (duration > 0 && duration <= 86400000L) {
        duration = (long) (duration / (double) speed);
        if (offset >= duration + 2000) return null;
      } else duration = 0;
      if (offset >= 0 && offset <= 86400000L) start = now - offset;
    }
    return new Song(title, artist, id, start, duration);
  }

  private static Song fromPlayer(MediaController player) {
    if (player == null) return null;
    PlaybackState state = player.getPlaybackState();
    if (state == null || state.getState() != PlaybackState.STATE_PLAYING) return null;
    return snapshot(
        player.getPackageName(),
        player.getMetadata(),
        state,
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime());
  }

  /** One local read at the user's request. This never registers callbacks or opens Discord. */
  static Song check(Context context) {
    try {
      if (!SpotifyAccess.allowed(context)) return null;
      return fromPlayer(find(context, context.getSystemService(MediaSessionManager.class)));
    } catch (RuntimeException unavailable) {
      return null;
    }
  }

  public Song read() {
    if (closed) return null;
    try {
      if (!observing) {
        manager.addOnActiveSessionsChangedListener(
            sessions, SpotifyAccess.component(context), worker);
        observing = true;
      }
      if (SystemClock.elapsedRealtime() >= nextScan) scan();
      return fromPlayer(player);
    } catch (RuntimeException unavailable) {
      watch(null);
      nextScan = 0;
      return null;
    }
  }

  public void close() {
    closed = true;
    worker.removeCallbacks(changed);
    watch(null);
    if (observing) {
      try {
        manager.removeOnActiveSessionsChangedListener(sessions);
      } catch (RuntimeException ignored) {
      }
    }
    observing = false;
  }
}
