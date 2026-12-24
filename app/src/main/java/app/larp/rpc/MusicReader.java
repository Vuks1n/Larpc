package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.*;
import android.os.*;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read only explicitly enabled players, on the sharing worker. */
final class MusicReader implements PresenceService.MusicSource {
  private static final Pattern PUBLIC_COVER =
      Pattern.compile(
          "(?:https://(?:i[.]scdn[.]co|image-cdn-(?:ak|fa)[.]spotifycdn[.]com)/image/|spotify:image:)([a-fA-F0-9]{40})(?:[?#].*)?");

  // Never send a local URI, bitmap, arbitrary host or query to Discord.
  private static String coverId(MediaMetadata data) {
    for (String key :
        new String[] {
          MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
          MediaMetadata.METADATA_KEY_ART_URI,
          MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI
        }) {
      String value = data.getString(key);
      if (value == null) continue;
      Matcher m = PUBLIC_COVER.matcher(value);
      if (m.matches()) return m.group(1);
    }
    return "";
  }

  static final String APP = "com.spotify.music",
      LITE = "com.spotify.lite",
      WAVELET = "dev.wavelet.app";
  private final Context context;
  private final Handler worker;
  private final MediaSessionManager manager;
  private final Runnable changed;
  private boolean observing, closed;
  private MediaController player;
  private final MediaSessionManager.OnActiveSessionsChangedListener sessions = list -> wake();
  private final MediaController.Callback callback =
      new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
          wake();
        }

        @Override
        public void onMetadataChanged(MediaMetadata data) {
          wake();
        }

        @Override
        public void onSessionDestroyed() {
          wake();
        }
      };

  MusicReader(Context context, Handler worker, Runnable changed) {
    this.context = context;
    this.worker = worker;
    this.changed = changed;
    manager = context.getSystemService(MediaSessionManager.class);
  }

  private void wake() {
    if (closed) return;
    // Players can update metadata and playback state in separate Binder calls.
    worker.removeCallbacks(changed);
    worker.postDelayed(changed, 180);
  }

  public boolean granted() {
    return !closed && SpotifyAccess.allowed(context);
  }

  static MusicApp sourceOf(String pkg) {
    if (APP.equals(pkg) || LITE.equals(pkg)) return MusicApp.SPOTIFY;
    return WAVELET.equals(pkg) ? MusicApp.WAVELET : null;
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

  enum Signal {
    DIRECT_OFF,
    DIRECT_IDLE,
    DIRECT_BLOCKED,
    NO_SESSION,
    DENIED,
    BLOCKED,
    PAUSED,
    WAITING,
    TITLE_MISSING,
    AD,
    RECONNECT,
    NO_CONTROLS,
    PLAYING
  }

  static final class Reading {
    final Signal signal;
    final Song song;
    MediaController controller;
    boolean fromControls, fromLink;

    Reading(Signal signal) {
      this.signal = signal;
      song = null;
    }

    Reading(Song song) {
      this.signal = Signal.PLAYING;
      this.song = song;
    }

    String message(MusicApp source, boolean fallback) {
      if (song != null)
        return song.title
            + (song.artist.isEmpty() ? "" : "  ·  " + song.artist)
            + (fromLink ? "\nDirect from Wavelet" : "")
            + (song.cover.isEmpty() ? "" : "\nAlbum cover available")
            + (fromControls ? "\nFrom Wavelet’s player notification" : "");
      String suggestion =
          source == MusicApp.WAVELET && !fallback
              ? " Turn on Use player notification below and check again."
              : " Try pausing and resuming playback.";
      switch (signal) {
        case DIRECT_OFF:
          return "In Wavelet, sign in and turn on Settings → Discord via LARP RPC.";
        case DIRECT_IDLE:
          return "Connected directly. Play a song in Wavelet on this phone.";
        case DIRECT_BLOCKED:
          return "Open Wavelet and try again. Use the official GitHub releases of both apps.";
        case DENIED:
          return "Allow Notification access for LARP RPC in Android settings.";
        case BLOCKED:
          return "Android blocked the playback check." + suggestion;
        case PAUSED:
          return source.title + " reports paused playback. Resume the song and check again.";
        case WAITING:
          return "Playback is loading. Try again when the song starts.";
        case AD:
          return "Wavelet is playing an ad. Sharing will resume with the next song.";
        case TITLE_MISSING:
          return source.title + " is playing without a readable title." + suggestion;
        case RECONNECT:
          return "Android disconnected the player controls. Retry in a few seconds or switch"
              + " Notification access off and on.";
        case NO_CONTROLS:
          return "No Wavelet player notification found. Allow Wavelet notifications, then pause and"
              + " resume the song.";
        default:
          return "Android hasn’t listed a " + source.title + " player." + suggestion;
      }
    }
  }

  // A WebView and its host can both be playing. A blank or stale session must not hide a real
  // track.
  static Reading prefer(Reading best, Reading next) {
    if (best.song == null) {
      if (next.song != null || next.signal.ordinal() > best.signal.ordinal()) return next;
      return best;
    }
    if (next.song == null || best.song.player != next.song.player) return best;
    return quality(next.song) > quality(best.song) ? next : best;
  }

  private static int quality(Song song) {
    return (song.artist.isEmpty() ? 0 : 2) + (song.end > song.start ? 1 : 0);
  }

  private static Reading sessions(
      Context context, MediaSessionManager manager, EnumSet<MusicApp> sources) {
    Reading best = new Reading(Signal.NO_SESSION);
    try {
      List<MediaController> active = manager.getActiveSessions(SpotifyAccess.component(context));
      for (MediaController control : active) {
        try {
          String pkg = control.getPackageName();
          MusicApp source = sourceOf(pkg);
          if (!sources.contains(source)) continue;
          PlaybackState state = control.getPlaybackState();
          Reading item;
          if (state == null) item = new Reading(Signal.NO_SESSION);
          else if (state.getState() == PlaybackState.STATE_BUFFERING
              || state.getState() == PlaybackState.STATE_CONNECTING)
            item = new Reading(Signal.WAITING);
          else if (state.getState() != PlaybackState.STATE_PLAYING)
            item = new Reading(Signal.PAUSED);
          else {
            MediaMetadata metadata = control.getMetadata();
            Song song =
                snapshot(
                    pkg,
                    metadata,
                    state,
                    System.currentTimeMillis(),
                    SystemClock.elapsedRealtime());
            if (song != null) item = new Reading(song);
            else if (source == MusicApp.WAVELET
                && metadata != null
                && "Advertisement".equals(field(metadata, MediaMetadata.METADATA_KEY_TITLE)))
              item = new Reading(Signal.AD);
            else item = new Reading(Signal.TITLE_MISSING);
          }
          item.controller = control;
          best = prefer(best, item);
        } catch (RuntimeException deadSession) {
          best = prefer(best, new Reading(Signal.BLOCKED));
        }
      }
    } catch (RuntimeException blocked) {
      return new Reading(Signal.BLOCKED);
    }
    return best;
  }

  private static Reading lookup(
      Context context, MediaSessionManager manager, EnumSet<MusicApp> sources) {
    if (sources.contains(MusicApp.WAVELET) && WaveletLink.supported(context)) {
      Reading link = WaveletLink.read(context);
      if (link.song != null
          || !sources.contains(MusicApp.SPOTIFY)
          || !SpotifyAccess.allowed(context)) return link;
      return sessions(context, manager, EnumSet.of(MusicApp.SPOTIFY));
    }
    Reading direct = sessions(context, manager, sources);
    if (direct.song != null
        || direct.signal == Signal.AD
        || !sources.contains(MusicApp.WAVELET)
        || !Data.prefs(context).getBoolean(WaveletControls.OPT_IN, false)) return direct;
    Reading controls = SpotifyAccess.waveletControls(context);
    if (controls.signal == Signal.NO_CONTROLS
        && (direct.signal == Signal.PAUSED || direct.signal == Signal.WAITING)) return direct;
    controls.controller = direct.controller;
    controls.fromControls = controls.song != null;
    return controls;
  }

  // Never publish descriptions or metadata URIs as display text.
  private static String field(MediaMetadata data, String... keys) {
    for (String key : keys) {
      String s = displayText(data.getText(key));
      if (!s.isEmpty()) return s;
    }
    return "";
  }

  static String displayText(CharSequence raw) {
    String value = clean(raw == null ? "" : raw.toString(), 160);
    return value.startsWith("/")
            || value.contains("://")
            || value.startsWith("spotify:")
            || value.startsWith("file:")
        ? ""
        : value;
  }

  static Song snapshot(
      String pkg, MediaMetadata data, PlaybackState state, long now, long elapsed) {
    MusicApp source = sourceOf(pkg);
    if (source == null
        || state == null
        || state.getState() != PlaybackState.STATE_PLAYING
        || data == null) return null;
    String title =
        field(data, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    // Wavelet labels an ad break explicitly in its media session.
    if (title.isEmpty()
        || (source == MusicApp.WAVELET
            && ("Advertisement".equals(title)
                || "Wavelet".equals(title)
                    && field(data, MediaMetadata.METADATA_KEY_ARTIST).isEmpty()))) return null;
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
    return new Song(source, title, artist, id, start, duration, coverId(data));
  }

  static Reading diagnose(Context context, MusicApp app) {
    if (!WaveletLink.available(context, app)) return new Reading(Signal.DENIED);
    return lookup(context, context.getSystemService(MediaSessionManager.class), EnumSet.of(app));
  }

  static Song check(Context context, MusicApp app) {
    return diagnose(context, app).song;
  }

  public Song read(EnumSet<MusicApp> sources) {
    if (closed || sources.isEmpty()) return null;
    boolean needsSessions = sources.contains(MusicApp.SPOTIFY) || !WaveletLink.supported(context);
    if (!observing && needsSessions && manager != null && granted()) {
      try {
        manager.addOnActiveSessionsChangedListener(
            sessions, SpotifyAccess.component(context), worker);
        observing = true;
      } catch (RuntimeException ignored) {
        // Some devices allow a one-shot query even when registration is not available.
      }
    }
    Reading active = lookup(context, manager, sources);
    try {
      watch(active.controller);
    } catch (RuntimeException ignored) {
      player = null;
    }
    return active.song;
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
