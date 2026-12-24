package app.larp.rpc;

import static app.larp.rpc.PresenceService.*;

import android.app.*;
import android.content.*;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;

public class DeviceChecks extends Instrumentation {
  Context c;
  SharedPreferences p;
  StringBuilder result = new StringBuilder();
  MainActivity a;

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    start();
  }

  String trace() {
    try {
      BufferedReader r = new BufferedReader(new InputStreamReader(c.openFileInput("trace")));
      StringBuilder b = new StringBuilder();
      String line;
      while ((line = r.readLine()) != null) b.append(line).append("\n");
      r.close();
      return b.toString();
    } catch (Exception e) {
      return "";
    }
  }

  interface Condition {
    boolean ok();
  }

  void verify(String name, Condition condition, long limit) {
    long start = SystemClock.elapsedRealtime();
    while (!condition.ok()) {
      if (SystemClock.elapsedRealtime() - start > limit)
        throw new AssertionError(name + " failed, " + current.status + " " + current.issue);
      SystemClock.sleep(250);
    }
    result.append("PASS ").append(name).append("\n");
    android.util.Log.i("LarpCheck", name);
  }

  void launch(boolean pin) {
    Intent i = new Intent(c, PresenceService.class).setAction(RUN);
    if (pin) i.putExtra("pin", "tiktok").putExtra("seconds", 120);
    c.startForegroundService(i);
  }

  void end() {
    int n = trace().split("DISCONNECT", -1).length;
    c.stopService(new Intent(c, PresenceService.class));
    verify("released", () -> !current.running && trace().split("DISCONNECT", -1).length > n, 20000);
  }

  // Exercise an actual cross-process transition from a lobby caption to a game.
  private volatile Rules.Presence acknowledged;
  private volatile boolean textMode;

  private void checkGame() throws Exception {
    HandlerThread thread = new HandlerThread("TestGame");
    thread.start();
    Handler worker = new Handler(thread.getLooper());
    Discord transport =
        new Discord(
            c,
            worker,
            12345678901234568L,
            new Discord.Updates() {
              public void status(String state, Rules.Presence live, String note) {
                textMode = note.contains("text only");
                acknowledged = live;
              }

              public void fail(String reason) {
                result.append("Game transition error ").append(reason).append("\n");
              }
            });
    Rules.Entry roblox = Data.library(c).entries.get("roblox");
    Rules.Presence lobby =
        new Rules.Presence(roblox, 0, roblox.lines[0], "", System.currentTimeMillis(), true);
    Rules.Presence playing =
        lobby.playing(
            new Roblox.Game(10773907070L, 130878180532794L, "RoChess!", "1 Elo Chess", ""));
    try {
      worker.post(
          () -> {
            transport.open();
            transport.set(lobby);
          });
      verify("lobby acknowledged", () -> acknowledged == lobby, 25000);
      int offset = trace().length();
      worker.post(() -> transport.set(playing));
      verify("game acknowledged", () -> acknowledged == playing, 25000);
      String change = trace().substring(offset);
      verify("old activity cleared before new game", () -> change.startsWith("CLEAR\n{"), 500);
      org.json.JSONObject sent = new org.json.JSONObject(change.substring(change.indexOf('{')));
      verify(
          "game name and attribution in profile text",
          () ->
              sent.optInt("type", -1) == 0
                  && "RoChess!".equals(sent.optString("name"))
                  && "Roblox via LARP RPC".equals(sent.optString("details"))
                  && !sent.has("status_display_type")
                  && !sent.has("state")
                  && sent.optJSONObject("timestamps").optLong("start") == lobby.start,
          500);
      verify(
          "one project button with game link in details",
          () ->
              sent.optJSONArray("buttons").length() == 1
                  && "Get LARP RPC"
                      .equals(sent.optJSONArray("buttons").optJSONObject(0).optString("label"))
                  && Rules.PROJECT_URL.equals(
                      sent.optJSONArray("buttons").optJSONObject(0).optString("url"))
                  && playing.game.url().equals(sent.optString("details_url")),
          500);
      int next = trace().length();
      worker.post(() -> transport.resendGameAsText(playing));
      verify("text retry acknowledged", () -> acknowledged == playing && textMode, 25000);
      String attempt = trace().substring(next);
      org.json.JSONObject plain = new org.json.JSONObject(attempt.substring(attempt.indexOf('{')));
      verify(
          "retry sends one visible line without rich fields",
          () ->
              attempt.startsWith("CLEAR\n{")
                  && "Playing RoChess! via LARP RPC".equals(plain.optString("details"))
                  && !plain.has("assets")
                  && !plain.has("buttons")
                  && plain.optJSONObject("timestamps").optLong("start") == lobby.start,
          500);
    } finally {
      worker.post(
          () -> {
            transport.close();
            thread.quitSafely();
          });
      thread.join(5000);
    }
  }

  private void play(MediaSession session, String title, long position, boolean playing) {
    MediaMetadata.Builder metadata =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Example Artist")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 210000);
    if (MusicReader.sourceOf(c.getPackageName()) == Rules.MusicApp.SPOTIFY)
      metadata.putString(
          MediaMetadata.METADATA_KEY_MEDIA_ID, "spotify:track:0123456789ABCDEFGHIJKL");
    session.setMetadata(metadata.build());
    session.setPlaybackState(
        new PlaybackState.Builder()
            .setState(
                playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                position,
                playing ? 1f : 0f,
                SystemClock.elapsedRealtime())
            .build());
  }

  // The only notification this fixture posts is a silent, synthetic Wavelet-style player.
  private void controls(NotificationManager manager, String title, boolean playing) {
    controls(manager, title, playing, null);
  }

  private void controls(
      NotificationManager manager, String title, boolean playing, MediaSession.Token token) {
    Notification.MediaStyle style =
        new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
    if (token != null) style.setMediaSession(token);
    Notification.Builder n =
        new Notification.Builder(c, "playback")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText("Fixture Artist")
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setStyle(style)
            .addAction(android.R.drawable.ic_media_previous, "Previous", null)
            .addAction(
                playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                playing ? "Pause" : "Play",
                null)
            .addAction(android.R.drawable.ic_media_next, "Next", null);
    manager.notify(7, n.build());
  }

  private void testControls() throws Exception {
    NotificationManager manager = c.getSystemService(NotificationManager.class);
    manager.createNotificationChannel(
        new NotificationChannel("playback", "Test playback", NotificationManager.IMPORTANCE_LOW));
    try {
      controls(manager, "Silent example", true);
      SystemClock.sleep(1200);
      verify(
          "player notification ignored until opt-in",
          () -> MusicReader.check(c, Rules.MusicApp.WAVELET) == null && current.live == null,
          3000);
      p.edit().putBoolean(WaveletControls.OPT_IN, true).commit();
      verify(
          "private check resolves player notification",
          () -> {
            MusicReader.Reading r = MusicReader.diagnose(c, Rules.MusicApp.WAVELET);
            return r.fromControls
                && r.song != null
                && r.song.title.equals("Silent example")
                && r.song.artist.equals("Fixture Artist");
          },
          12000);
      verify(
          "notification-only track sent without fabricated playback position",
          () ->
              current.live != null
                  && current.live.caption.equals("Silent example")
                  && current.live.song != null
                  && current.live.start == 0
                  && current.live.song.end == 0
                  && current.live.song.link.isEmpty(),
          15000);
      controls(manager, "Another example", true);
      verify(
          "notification-only skip",
          () -> current.live != null && current.live.caption.equals("Another example"),
          15000);
      controls(manager, "Another example", false);
      verify(
          "Play control clears paused track",
          () -> current.live == null && current.status.equals("Ready"),
          15000);
      controls(manager, "Final example", true);
      verify(
          "Pause control resumes publishing",
          () -> current.live != null && current.live.caption.equals("Final example"),
          15000);
      // Wavelet normally attaches a session token. Leave this session out of Android's
      // active list so only the notification can provide the playback position.
      MediaSession hidden = new MediaSession(c, "Wavelet token fixture");
      try {
        play(hidden, "Token example", 61000, true);
        controls(manager, "Token example", true, hidden.getSessionToken());
        verify(
            "missing active session recovered from player controls with correct progress",
            () ->
                current.live != null
                    && current.live.caption.equals("Token example")
                    && current.live.start > 0
                    && current.live.song.end - current.live.start == 210000
                    && System.currentTimeMillis() - current.live.start >= 60500,
            15000);
      } finally {
        hidden.release();
      }
      manager.cancel(7);
      verify(
          "removing player notification clears status",
          () -> current.live == null && current.status.equals("Ready"),
          15000);
    } finally {
      manager.cancel(7);
      p.edit().remove(WaveletControls.OPT_IN).commit();
    }
  }

  // Real Android media session and callbacks, no audio and no external account.
  private void checkMusic() throws Exception {
    verify("listener access on disposable device", () -> SpotifyAccess.allowed(c), 15000);
    Rules.MusicApp source = MusicReader.sourceOf(c.getPackageName());
    if (source == null) throw new AssertionError("Missing test package substitution");
    Rules.MusicApp other =
        source == Rules.MusicApp.SPOTIFY ? Rules.MusicApp.WAVELET : Rules.MusicApp.SPOTIFY;
    p.edit().putBoolean(source.enabled, true).putBoolean(source.sync, true).commit();
    MediaSession session = new MediaSession(c, "LARP silent Android fixture");
    try {
      int beforeCheck = trace().length();
      play(session, "Private check", 6000, true);
      session.setActive(true);
      verify(
          "local playback check",
          () -> {
            Rules.Song test = MusicReader.check(c, source);
            return test != null && test.player == source && test.title.equals("Private check");
          },
          18000);
      MediaSession web = new MediaSession(c, "Titleless web player");
      try {
        play(web, "", 1200, true);
        web.setActive(true);
        SystemClock.sleep(350);
        verify(
            "titleless session does not hide the song",
            () -> {
              Rules.Song test = MusicReader.check(c, source);
              return test != null && test.title.equals("Private check");
            },
            5000);
      } finally {
        web.release();
      }
      verify(
          "private check sends no RPC",
          () -> !current.running && trace().length() == beforeCheck,
          2000);
      verify(
          "other player excluded from private check",
          () -> MusicReader.check(c, other) == null,
          2000);
      play(session, "Private check", 7000, false);
      verify("paused player not shared", () -> MusicReader.check(c, source) == null, 5000);
      session.setActive(false);
      c.startForegroundService(
          new Intent(c, PresenceService.class).setAction(RUN).putExtra(PLAYER_ONLY, source.id));
      verify(
          source.title + " only waits without a song",
          () -> current.musicOnly == source && "Ready".equals(current.status),
          20000);
      play(session, "Example One", 22000, true);
      session.setActive(true);
      verify(
          "real Android player detected",
          () ->
              current.live != null
                  && current.live.song != null
                  && current.live.caption.equals("Example One"),
          25000);
      verify(
          source.title + " artist, link policy and real position",
          () ->
              trace().contains("Example Artist")
                  && current.live.entry.id.equals(source.id)
                  && (source == Rules.MusicApp.SPOTIFY
                      ? trace().contains("0123456789ABCDEFGHIJKL")
                      : current.live.song.link.isEmpty())
                  && current.live.type == 2
                  && current.live.song.end - current.live.start == 210000
                  && System.currentTimeMillis() - current.live.start >= 21000,
          3000);
      verify(
          source.title + " label and player-specific buttons",
          () -> {
            try {
              String frame = trace().substring(beforeCheck);
              org.json.JSONObject sent =
                  new org.json.JSONObject(frame.substring(frame.indexOf('{')));
              return source.title.equals(sent.optString("name"))
                  && sent.optJSONArray("buttons").length()
                      == (source == Rules.MusicApp.WAVELET ? 2 : 1)
                  && (source != Rules.MusicApp.WAVELET
                      || Rules.WAVELET_URL.equals(
                          sent.optJSONArray("buttons").optJSONObject(1).optString("url")))
                  && sent.optJSONArray("buttons")
                      .optJSONObject(0)
                      .optString("label")
                      .equals("Get LARP RPC")
                  && sent.has("details_url") == (source == Rules.MusicApp.SPOTIFY);
            } catch (Exception notReady) {
              return false;
            }
          },
          3000);
      runOnMainSync(() -> a.startActivity(new Intent(Settings.ACTION_SETTINGS)));
      play(session, "Example Two", 1200, true);
      verify(
          "background skip without Discord UI",
          () -> current.live != null && current.live.caption.equals("Example Two"),
          25000);
      play(session, "Example Two", 58000, false);
      verify(
          "pause clears music",
          () -> current.live == null && current.status.equals("Ready"),
          16000);
      play(session, "Example Two", 58000, true);
      verify(
          "resume restores track position",
          () ->
              current.live != null
                  && current.live.song != null
                  && System.currentTimeMillis() - current.live.start >= 57000,
          25000);
      session.setActive(false);
      verify(
          "removing player clears music",
          () -> current.live == null && current.status.equals("Ready"),
          20000);
      if (source == Rules.MusicApp.WAVELET) testControls();
      end();
    } finally {
      session.release();
      p.edit().remove(source.sync).remove(source.enabled).commit();
      runOnMainSync(
          () ->
              a.startActivity(
                  new Intent(c, MainActivity.class)
                      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
      waitForIdleSync();
    }
  }

  // Run the web reader against local, synthetic data on an offline WebView.
  private volatile String jsResult;
  private android.webkit.WebView browser;

  void checkBrowser() throws Exception {
    StringBuilder source = new StringBuilder();
    try (BufferedReader br =
        new BufferedReader(
            new InputStreamReader(c.getAssets().open("roblox-presence.js"), "UTF-8"))) {
      String line;
      while ((line = br.readLine()) != null) source.append(line).append('\n');
    }
    String local = source.toString().replace("https://www.roblox.com", "https://fixture.invalid");
    String dummy =
        "window.fetch=async"
            + " (url,options)=>({ok:true,status:200,json:async()=>url.includes('authenticated')?{id:42,name:'Example'}:{userPresences:[{userId:42,userPresenceType:2,rootPlaceId:2753915549,universeId:994732206,gameId:'neverSendThis'}]}});";
    runOnMainSync(
        () -> {
          browser = new android.webkit.WebView(a);
          RobloxWeb.configure(browser);
          browser.getSettings().setBlockNetworkLoads(true);
          browser.setWebViewClient(
              new android.webkit.WebViewClient() {
                @Override
                public void onPageFinished(android.webkit.WebView view, String url) {
                  view.evaluateJavascript(
                      dummy + local,
                      value -> {
                        if (!"true".equals(value)) {
                          jsResult = "rejected " + value;
                          return;
                        }
                        a.main.postDelayed(
                            () ->
                                view.evaluateJavascript(
                                    "window.larpPresence || null", response -> jsResult = response),
                            900);
                      });
                }
              });
          browser.loadDataWithBaseURL(
              "https://fixture.invalid/home",
              "<html><body></body></html>",
              "text/html",
              "UTF-8",
              null);
        });
    try {
      verify("Android WebView executed reader", () -> jsResult != null, 70000);
      Roblox.Snapshot snapshot = new Roblox.Snapshot(new org.json.JSONObject(jsResult));
      verify(
          "self game, no server identifier",
          () ->
              snapshot.playing(42)
                  && snapshot.place == 2753915549L
                  && snapshot.universe == 994732206L
                  && !jsResult.contains("neverSendThis"),
          500);
    } finally {
      runOnMainSync(() -> browser.destroy());
    }
  }

  @Override
  public void onStart() {
    super.onStart();
    c = getTargetContext();
    p = Data.prefs(c);
    c.deleteFile("trace");
    try {
      p.edit()
          .clear()
          .putBoolean(Updates.AUTO, false)
          .putString("appId", "12345678901234568")
          .putString("handle.tiktok", "mytest")
          .putString("line.tiktok", "Testing on Android")
          .putBoolean("rotate", false)
          .commit();
      a =
          (MainActivity)
              startActivitySync(
                  new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      waitForIdleSync();
      verify("installed version", () -> a.updates.version().equals("1.6.0"), 2500);
      verify(
          "project destination",
          () -> Rules.PROJECT_URL.equals("https://github.com/Vuks1n/Larpc"),
          1000);
      verify("device service present", () -> Discord.available(c), 5000);
      launch(true);
      verify("manual live after ACK", () -> current.manual && current.live != null, 45000);
      verify(
          "handle, line, GIF and project button",
          () ->
              trace().contains("mytest")
                  && trace().contains("Testing on Android")
                  && trace().contains("large_image")
                  && trace().contains("tiktok-logo.gif")
                  && !trace().contains("TikTok via LARP RPC")
                  && trace().contains("Get LARP RPC"),
          5000);
      end();
      verify("explicit clear before disconnect", () -> trace().contains("CLEAR\nDISCONNECT"), 5000);
      p.edit().putString("appId", "12345678901234567").commit();
      launch(true);
      verify(
          "basic fallback after artwork error",
          () -> current.live != null && current.issue.contains("text only"),
          45000);
      verify("still image retry before text mode", () -> trace().contains("tiktok.png"), 5000);
      end();
      p.edit().putString("appId", "12345678901234566").commit();
      launch(true);
      verify(
          "declined ID stays offline",
          () -> !current.running && current.issue.contains("declined"),
          20000);
      SystemClock.sleep(1500);
      runOnMainSync(
          () -> {
            a.go(1);
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.go(2);
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.go(0);
            a.setup();
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.dismiss();
            a.edit(a.selectedApp());
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.dismiss();
            a.timed(a.selectedApp());
          });
      waitForIdleSync();
      runOnMainSync(
          () -> {
            a.dismiss();
          });
      waitForIdleSync();
      verify("tabs and sheets", () -> !a.isFinishing(), 2000);
      verify("usage permission", () -> Data.usageGranted(c), 2000);
      Intent settings = new Intent(Settings.ACTION_SETTINGS);
      String pkg = settings.resolveActivity(c.getPackageManager()).getPackageName();
      Data.refresh(c);
      Rules.Entry item = Data.library(c).byPackage.get(pkg);
      verify("installed app discovery", () -> item != null && item.installed, 3000);
      p.edit().putString("appId", "12345678901234568").putBoolean("on." + item.id, true).commit();
      launch(false);
      verify("auto idle", () -> current.running && current.status.equals("Ready"), 45000);
      // The emulator converts elapsed time to wall time for usage events. Keep the
      // switch clearly inside the session even when the two clocks drift at boot.
      SystemClock.sleep(3000);
      runOnMainSync(() -> a.startActivity(settings));
      verify(
          "auto publishes selected app",
          () -> current.live != null && current.live.entry.id.equals(item.id),
          65000);
      runOnMainSync(
          () ->
              a.startActivity(
                  new Intent(c, MainActivity.class)
                      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
      verify(
          "clears on unselected app",
          () -> current.running && current.live == null && current.status.equals("Ready"),
          45000);
      end();
      checkGame();
      checkMusic();
      checkBrowser();
      result.append("DEVICE CHECKS PASSED\n");
    } catch (Throwable t) {
      result.append("FAIL ").append(android.util.Log.getStackTraceString(t));
    } finally {
      c.stopService(new Intent(c, PresenceService.class));
      p.edit().clear().commit();
      Bundle bundle = new Bundle();
      bundle.putString("stream", "\n" + result + "\n" + trace());
      finish(result.indexOf("FAIL") >= 0 ? 0 : -1, bundle);
    }
  }
}
