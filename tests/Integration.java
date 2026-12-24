package app.larp.rpc;

import static app.larp.rpc.PresenceService.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.*;
import com.discord.socialsdk.rpc.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {34, 35, 36})
public class Integration {
  Application app;
  List<JSONObject> frames = new CopyOnWriteArrayList<>();
  PresenceService svc;
  int rejects, wrongEcho;
  boolean nonceOnly;
  boolean ignore, closed;
  IDiscordRpcCallback reply;
  IDiscordRpcService.Stub probe =
      new IDiscordRpcService.Stub() {
        public IDiscordRpcConnection connect(long id, String version, IDiscordRpcCallback cb)
            throws RemoteException {
          assertEquals(12345678901234568L, id);
          assertEquals("1", version);
          reply = cb;
          cb.onFrame("{\"cmd\":\"DISPATCH\",\"evt\":\"READY\"}");
          return new IDiscordRpcConnection.Stub() {
            public void sendFrame(String frame) throws RemoteException {
              try {
                JSONObject req = new JSONObject(frame);
                frames.add(req);
                if (ignore) return;
                JSONObject msg =
                    new JSONObject()
                        .put("cmd", "SET_ACTIVITY")
                        .put("nonce", req.getString("nonce"));
                if (rejects > 0) {
                  rejects--;
                  msg.put("evt", "ERROR").put("data", new JSONObject().put("code", 4002));
                } else if (wrongEcho > 0 && !req.getJSONObject("args").isNull("activity")) {
                  wrongEcho--;
                  msg.put("evt", JSONObject.NULL)
                      .put(
                          "data",
                          new JSONObject()
                              .put("name", "Roblox")
                              .put("details", "Previous caption"));
                } else if (!nonceOnly) msg.put("evt", JSONObject.NULL).put("data", req.get("args"));
                cb.onFrame(msg.toString());
              } catch (JSONException bad) {
                throw new AssertionError(bad);
              }
            }

            public void disconnect() {
              closed = true;
            }
          };
        }
      };

  void advance(int ms) throws Exception {
    for (int i = 0; i < ms; i += 250) {
      Thread.sleep(6);
      shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
    }
    Thread.sleep(30);
  }

  void require(String status) throws Exception {
    for (int k = 0; k < 16 && !status.equals(current.status); k++) advance(500);
    assertEquals(current.issue, status, current.status);
  }

  @Before
  public void init() throws Exception {
    app = RuntimeEnvironment.getApplication();
    Data.prefs(app)
        .edit()
        .clear()
        .putString("appId", "12345678901234568")
        .putString("handle.tiktok", "mytest")
        .putString("line.tiktok", "Test line")
        .putBoolean("rotate", false)
        .commit();
    ComponentName name = new ComponentName(Discord.DISCORD_PACKAGE, "demo.MockRPC");
    ResolveInfo result = new ResolveInfo();
    result.serviceInfo = shadowOf(app.getPackageManager()).addServiceIfNotPresent(name);
    shadowOf(app.getPackageManager()).addResolveInfoForIntent(Discord.rpcIntent(), result);
    shadowOf(app).setComponentNameAndServiceForBindService(name, probe);
    shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(true);
    assertTrue(Discord.available(app));
    svc = Robolectric.buildService(PresenceService.class).create().get();
  }

  void pin() {
    svc.onStartCommand(new Intent(RUN).putExtra("pin", "tiktok").putExtra("seconds", 60), 0, 1);
  }

  @After
  public void cleanup() throws Exception {
    svc.onDestroy();
    advance(400);
  }

  void add(String pkg, int type) {
    shadowOf(svc.getSystemService(UsageStatsManager.class))
        .addEvent(pkg, System.currentTimeMillis(), type);
  }

  @Test
  public void auto() throws Exception {
    assertTrue(Data.usageGranted(svc));
    svc.onStartCommand(new Intent(RUN), 0, 1);
    require("Ready");
    add("com.zhiliaoapp.musically", 1);
    Thread.sleep(1500);
    advance(3400);
    require("Live");
    assertEquals("TikTok", current.live.entry.name);
    add("bank.example", 1);
    advance(1800);
    require("Ready");
    assertTrue(frames.get(1).getJSONObject("args").isNull("activity"));
    add("com.instagram.android", 1);
    Thread.sleep(1500);
    advance(3400);
    require("Live");
    assertEquals("Instagram", current.live.entry.name);
    shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
    advance(1900);
    require("Ready");
    assertTrue(frames.get(3).getJSONObject("args").isNull("activity"));
  }

  static final class Player implements PresenceService.MusicSource {
    volatile boolean access = true, closed;
    volatile Rules.Song song;
    java.util.EnumSet<Rules.MusicApp> allowed;
    int reads;

    public boolean granted() {
      return access;
    }

    public Rules.Song read(java.util.EnumSet<Rules.MusicApp> allowed) {
      this.allowed = allowed.clone();
      reads++;
      return song;
    }

    public void close() {
      closed = true;
    }
  }

  private Player spotify(boolean only, boolean locked) {
    Player player = new Player();
    svc.newMusic = () -> player;
    Data.prefs(app)
        .edit()
        .putBoolean(Rules.MusicApp.SPOTIFY.sync, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.enabled, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.locked, locked)
        .commit();
    svc.onStartCommand(
        only ? new Intent(RUN).putExtra(PLAYER_ONLY, "spotify") : new Intent(RUN), 0, 1);
    return player;
  }

  private Rules.Song song(String title, long position) {
    return new Rules.Song(
        title,
        "Sample Artist",
        "spotify:track:0123456789ABCDEFGHIJKL",
        System.currentTimeMillis() - position,
        211000);
  }

  private Notification transportNotice(String channel, String title, String action) {
    Notification.Builder n =
        new Notification.Builder(app, channel)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setStyle(new Notification.MediaStyle())
            .setContentTitle(title)
            .setContentText("Sample Artist");
    if (action != null) n.addAction(android.R.drawable.ic_media_pause, action, null);
    return n.build();
  }

  @Test
  public void waveletNotificationPolicy() throws Exception {
    Notification notice = transportNotice("playback", "Song on device", "Pause");
    assertNull(WaveletControls.inspect(app, "com.spotify.music", 7, notice).song);
    assertNull(WaveletControls.inspect(app, "dev.wavelet.app.fake", 7, notice).song);
    assertNull(WaveletControls.inspect(app, "dev.wavelet.app", 8, notice).song);
    assertNull(
        WaveletControls.inspect(
                app, "dev.wavelet.app", 7, transportNotice("other", "Not a player", "Pause"))
            .song);
    assertNull(
        WaveletControls.inspect(
                app,
                "dev.wavelet.app",
                7,
                new Notification.Builder(app, "playback")
                    .setContentTitle("Other notification")
                    .addAction(android.R.drawable.ic_media_pause, "Pause", null)
                    .build())
            .song);
    assertNull(
        WaveletControls.inspect(
                app, "dev.wavelet.app", 7, transportNotice("playback", "Paused", "Play"))
            .song);
    assertNull(
        WaveletControls.inspect(
                app, "dev.wavelet.app", 7, transportNotice("playback", "Unknown", null))
            .song);
    for (String invalid :
        new String[] {
          "Advertisement", "", "content://example/private", "/local/path", "spotify:local:mytrack"
        })
      assertNull(
          WaveletControls.inspect(
                  app, "dev.wavelet.app", 7, transportNotice("playback", invalid, "Pause"))
              .song);
    MusicReader.Reading decoded = WaveletControls.inspect(app, "dev.wavelet.app", 7, notice);
    assertNotNull(decoded.song);
    assertEquals("Song on device", decoded.song.title);
    assertEquals("Sample Artist", decoded.song.artist);
    assertEquals(Rules.MusicApp.WAVELET, decoded.song.player);
    JSONObject payload =
        Rules.Presence.listening(Data.library(app).entries.get("wavelet"), decoded.song, true, true)
            .json(false);
    assertEquals(2, payload.getJSONArray("buttons").length());
    assertEquals(
        "Get Wavelet", payload.getJSONArray("buttons").getJSONObject(1).getString("label"));
    assertFalse(payload.has("timestamps"));
    assertFalse(payload.has("details_url"));
  }

  @Test
  public void bestWaveletSessionWins() {
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    MusicReader.Reading blank = new MusicReader.Reading(MusicReader.Signal.TITLE_MISSING);
    MusicReader.Reading basic =
        new MusicReader.Reading(new Rules.Song(wave, "Track", "", "", 0, 0));
    MusicReader.Reading full =
        new MusicReader.Reading(new Rules.Song(wave, "Track", "Performer", "", 10000, 5000));
    MusicReader.Reading other = new MusicReader.Reading(song("Different player", 5300));
    assertSame(full, MusicReader.prefer(blank, full));
    assertSame(full, MusicReader.prefer(full, blank));
    assertSame(full, MusicReader.prefer(basic, full));
    assertSame(full, MusicReader.prefer(full, basic));
    assertSame(other, MusicReader.prefer(other, full));
    assertTrue(blank.message(wave, false).contains("Use player notification"));
    assertFalse(blank.message(Rules.MusicApp.SPOTIFY, false).contains("Use player notification"));
  }

  @Test
  public void waveletMetadataAndAdBreak() throws Exception {
    // dev.wavelet.app PlaybackService reports milliseconds, no track URI and an explicit ad label.
    MediaMetadata meta =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "A new song")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Wavelet Artist")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Do not send")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 210000)
            .build();
    PlaybackState playing =
        new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 22000, 1f, 4000).build();
    Rules.Song s = MusicReader.snapshot("dev.wavelet.app", meta, playing, 1000000, 5500);
    assertEquals(Rules.MusicApp.WAVELET, s.player);
    assertEquals("A new song", s.title);
    assertEquals("Wavelet Artist", s.artist);
    assertEquals("", s.link);
    assertEquals(976500, s.start);
    assertEquals(1186500, s.end);
    assertNull(MusicReader.snapshot("dev.wavelet.app.debug", meta, playing, 1000000, 5500));
    assertNull(
        MusicReader.snapshot(
            "dev.wavelet.app",
            new MediaMetadata.Builder(meta)
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Advertisement")
                .build(),
            playing,
            1000000,
            5500));
    assertNull(
        MusicReader.snapshot(
            "dev.wavelet.app",
            meta,
            new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PAUSED, 22000, 0f, 4000)
                .build(),
            1000000,
            5500));
  }

  @Test
  public void waveletOnlyRespectsSelectionAndLock() throws Exception {
    Player p = new Player();
    svc.newMusic = () -> p;
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    Data.prefs(app)
        .edit()
        .putBoolean(wave.sync, true)
        .putBoolean(wave.enabled, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.sync, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.enabled, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.locked, true)
        .commit();
    svc.onStartCommand(new Intent(RUN).putExtra(PLAYER_ONLY, wave.id), 0, 1);
    require("Ready");
    p.song = song("Wrong player", 10000);
    advance(5000);
    assertEquals(java.util.EnumSet.of(wave), p.allowed);
    assertTrue(frames.isEmpty());
    p.song =
        new Rules.Song(
            wave, "Wavelet track", "Artist", "", System.currentTimeMillis() - 23000, 210000);
    advance(5200);
    require("Live");
    assertEquals("Wavelet", sent(0).getString("name"));
    assertEquals("Wavelet track", sent(0).getString("details"));
    assertFalse(sent(0).has("details_url"));
    assertEquals(2, sent(0).getJSONArray("buttons").length());
    assertEquals(
        Rules.WAVELET_URL, sent(0).getJSONArray("buttons").getJSONObject(1).getString("url"));
    shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
    app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    advance(5500);
    require("Ready");
    assertTrue(p.closed);
    assertNull(sent(1));
  }

  @Test
  public void switchPlayersDuringSameSong() throws Exception {
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    Data.prefs(app).edit().putBoolean(wave.sync, true).putBoolean(wave.enabled, true).commit();
    Player p = spotify(false, false);
    require("Ready");
    Rules.Song first = song("Repeat", 10000);
    p.song = first;
    advance(4500);
    assertEquals("Spotify", sent(0).getString("name"));
    assertEquals(1, sent(0).getJSONArray("buttons").length());
    assertEquals(java.util.EnumSet.allOf(Rules.MusicApp.class), p.allowed);
    p.song = new Rules.Song(wave, first.title, first.artist, first.link, first.start, 211000);
    advance(5500);
    assertEquals("Wavelet", sent(1).getString("name"));
    assertEquals(2, sent(1).getJSONArray("buttons").length());
    Data.prefs(app).edit().putBoolean(wave.enabled, false).commit();
    advance(5500);
    assertNull(sent(2));
    assertEquals(java.util.EnumSet.of(Rules.MusicApp.SPOTIFY), p.allowed);
  }

  @Test
  public void actualSpotifyMetadata() throws Exception {
    MediaMetadata meta =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "A track")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Someone")
            .putString(
                MediaMetadata.METADATA_KEY_MEDIA_URI,
                "https://open.spotify.com/track/0123456789ABCDEFGHIJKL?si=discard")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 240000)
            .build();
    PlaybackState playing =
        new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 10000, 1f, 4000).build();
    PlaybackState paused =
        new PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 10000, 0f, 4000).build();
    assertNull(MusicReader.snapshot("com.spotify.music.fake", meta, playing, 1000000, 5500));
    assertNull(MusicReader.snapshot("com.spotify.music", meta, paused, 1000000, 5500));
    assertNull(MusicReader.snapshot("com.spotify.music", null, playing, 1000000, 5500));
    assertNull(MusicReader.snapshot("com.spotify.music", meta, playing, 1000000, 500000));
    Rules.Song track = MusicReader.snapshot("com.spotify.music", meta, playing, 1000000, 5500);
    assertEquals("A track", track.title);
    assertEquals("Someone", track.artist);
    assertEquals(988500, track.start);
    assertEquals(1228500, track.end);
    assertEquals("https://open.spotify.com/track/0123456789ABCDEFGHIJKL", track.link);
    MediaMetadata fallback =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, "Alternate title")
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, "Alternate artist")
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "file:///private")
            .build();
    track = MusicReader.snapshot("com.spotify.lite", fallback, playing, 1000000, 5500);
    assertEquals("Alternate title", track.title);
    assertEquals("Alternate artist", track.artist);
    assertTrue(track.link.isEmpty());
  }

  @Test
  public void delayedForegroundEvent() throws Exception {
    svc.onStartCommand(new Intent(RUN), 0, 1);
    require("Ready");
    // UsageEvents carry wall-clock timestamps. Advancing Robolectric's main
    // looper alone does not move System.currentTimeMillis() on this worker.
    long when = System.currentTimeMillis();
    Thread.sleep(6000);
    advance(2100);
    assertTrue(frames.isEmpty());
    shadowOf(svc.getSystemService(UsageStatsManager.class))
        .addEvent("com.instagram.android", when, 1);
    advance(2600);
    require("Live");
    assertEquals("Instagram", current.live.entry.name);
  }

  @Test
  public void spotifyDisabledByDefault() throws Exception {
    svc.newMusic =
        () -> {
          throw new AssertionError("Reader used without opt-in");
        };
    Data.prefs(app).edit().putBoolean(Rules.MusicApp.SPOTIFY.enabled, true).commit();
    svc.onStartCommand(new Intent(RUN), 0, 1);
    require("Ready");
    add("com.spotify.music", 1);
    Thread.sleep(1500);
    advance(3900);
    require("Live");
    assertNull(current.live.song);
    assertEquals("Spotify", current.live.entry.name);
  }

  @Test
  public void spotifyIsolated() throws Exception {
    Player player = spotify(true, false);
    require("Ready");
    add("com.zhiliaoapp.musically", 1);
    advance(5000);
    assertEquals(Rules.MusicApp.SPOTIFY, current.musicOnly);
    assertTrue(frames.isEmpty());
    player.song = song("First track", 25000);
    advance(4800);
    require("Live");
    assertEquals(2, sent(0).getInt("type"));
    assertEquals("First track", sent(0).getString("details"));
    assertTrue(sent(0).getString("state").contains("Sample Artist"));
    assertEquals(
        211000L,
        sent(0).getJSONObject("timestamps").getLong("end")
            - sent(0).getJSONObject("timestamps").getLong("start"));
    advance(8500);
    assertEquals(1, frames.size());
    player.song = song("Second track", 0);
    advance(5500);
    require("Live");
    assertEquals("Second track", sent(1).getString("details"));
    player.song = null;
    advance(4900);
    require("Ready");
    assertNull(sent(2));
    player.song = song("Second track", 67000);
    advance(5000);
    require("Live");
    assertEquals(player.song.start, sent(3).getJSONObject("timestamps").getLong("start"));
    player.access = false;
    advance(4500);
    require("Offline");
    assertTrue(current.issue.contains("Notification access"));
  }

  @Test
  public void spotifyLockIsOptIn() throws Exception {
    Player player = spotify(true, false);
    player.song = song("Screen test", 1200);
    advance(4500);
    require("Live");
    shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
    advance(5500);
    require("Ready");
    assertTrue(player.closed);
    assertNull(sent(1));
  }

  @Test
  public void spotifyOptedInWhileLocked() throws Exception {
    Player player = spotify(true, true);
    player.song = song("Playback", 1200);
    advance(4600);
    require("Live");
    shadowOf(app.getSystemService(PowerManager.class)).setIsInteractive(false);
    app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    advance(5500);
    require("Live");
    assertEquals(1, frames.size());
    player.song = song("New song while locked", 1100);
    advance(4900);
    require("Live");
    assertEquals("New song while locked", sent(1).getString("details"));
    Data.prefs(app).edit().putBoolean(Rules.MusicApp.SPOTIFY.enabled, false).commit();
    advance(5000);
    require("Offline");
  }

  @Test
  public void spotifyPriorityAndPause() throws Exception {
    Player player = spotify(false, false);
    require("Ready");
    add("com.instagram.android", 1);
    Thread.sleep(1500);
    advance(4000);
    require("Live");
    assertEquals("Instagram", current.live.entry.name);
    player.song = song("Song above app", 5100);
    advance(6000);
    require("Live");
    assertEquals("Song above app", current.live.caption);
    player.song = null;
    advance(6200);
    require("Live");
    assertEquals("Instagram", current.live.entry.name);
    add("com.spotify.music", 1);
    advance(5600);
    require("Ready");
    assertNull(current.live);
  }

  @Test
  public void spotifyReconnectsWithoutOpeningUi() throws Exception {
    Player player = spotify(true, false);
    player.song = song("Before reconnect", 1200);
    advance(4700);
    require("Live");
    IDiscordRpcCallback old = reply;
    old.onClose(1006, "background service restart");
    advance(500);
    require("Reconnecting");
    advance(7000);
    require("Live");
    assertNotSame(old, reply);
    assertEquals("Before reconnect", current.live.caption);
    assertNull(shadowOf(app).getNextStartedActivity());
  }

  @Test
  public void timedActivityDoesNotReadPlayer() throws Exception {
    Data.prefs(app)
        .edit()
        .putBoolean(Rules.MusicApp.SPOTIFY.sync, true)
        .putBoolean(Rules.MusicApp.SPOTIFY.enabled, true)
        .commit();
    svc.newMusic =
        () -> {
          throw new AssertionError("Unexpected media session access");
        };
    pin();
    require("Live");
    assertTrue(current.manual);
    assertNull(current.live.song);
  }

  static final class FakeGames implements PresenceService.GameFeed {
    long user;
    boolean stopped;
    java.util.function.Consumer<Roblox.Game> sink;

    public void start(long id, boolean art, java.util.function.Consumer<Roblox.Game> callback) {
      user = id;
      sink = callback;
    }

    public void stop() {
      stopped = true;
    }
  }

  FakeGames link() throws Exception {
    FakeGames monitor = new FakeGames();
    svc.newFeed = () -> monitor;
    Data.prefs(app).edit().putBoolean("on.roblox", true).putLong(Roblox.USER, 593L).commit();
    svc.onStartCommand(new Intent(RUN), 0, 1);
    require("Ready");
    add(Roblox.APP, 1);
    Thread.sleep(1500);
    advance(3400);
    require("Checking game");
    assertEquals(593L, monitor.user);
    assertTrue(frames.isEmpty());
    return monitor;
  }

  private JSONObject sent(int index) throws Exception {
    return frames.get(index).getJSONObject("args").optJSONObject("activity");
  }

  private static final Roblox.Game CHESS =
      new Roblox.Game(10773907070L, 130878180532794L, "RoChess!", "1 Elo Chess", "");

  @Test
  public void linkedRoblox() throws Exception {
    FakeGames monitor = link();
    monitor.sink.accept(null);
    advance(1200);
    assertTrue(frames.isEmpty());
    Roblox.Game second = new Roblox.Game(3, 4, "Second Game", "Developer", "");
    monitor.sink.accept(CHESS);
    advance(1000);
    require("Live");
    assertEquals(1, frames.size());
    assertEquals("RoChess!", current.live.caption);
    assertEquals("RoChess!", sent(0).getString("name"));
    assertEquals(0, sent(0).getInt("type"));
    assertEquals("Roblox via LARP RPC", sent(0).getString("details"));
    assertFalse(sent(0).has("state"));
    assertEquals(CHESS.url(), sent(0).getString("details_url"));
    assertEquals(1, sent(0).getJSONArray("buttons").length());
    assertEquals(
        "Get LARP RPC", sent(0).getJSONArray("buttons").getJSONObject(0).getString("label"));
    assertEquals(
        Rules.PROJECT_URL, sent(0).getJSONArray("buttons").getJSONObject(0).getString("url"));
    long start = current.live.start;
    int size = frames.size();
    monitor.sink.accept(CHESS);
    advance(5500);
    assertEquals(size, frames.size());
    monitor.sink.accept(second);
    advance(5200);
    require("Live");
    assertNull(sent(1));
    assertEquals("Second Game", sent(2).getString("name"));
    assertEquals(start, sent(2).getJSONObject("timestamps").getLong("start"));
    assertEquals("Second Game", current.live.caption);
    assertEquals(start, current.live.start);
    monitor.sink.accept(null);
    advance(5200);
    require("Live");
    assertNull(current.live.game);
    assertNull(sent(3));
    assertEquals("Roblox", sent(4).getString("name"));
    add("other.app", 1);
    advance(3000);
    require("Ready");
    assertTrue(monitor.stopped);
    size = frames.size();
    monitor.sink.accept(CHESS);
    advance(5500);
    assertNull(current.live);
    assertEquals(size, frames.size());
  }

  @Test
  public void lateGameReplacesLobby() throws Exception {
    FakeGames monitor = link();
    advance(11500);
    require("Live");
    assertEquals("Roblox", sent(0).getString("name"));
    assertEquals("via LARP RPC", sent(0).getString("state"));
    long start = current.live.start;
    ignore = true;
    monitor.sink.accept(CHESS);
    advance(5000);
    require("Clearing");
    assertEquals(2, frames.size());
    assertNull(sent(1));
    assertNull(current.live);
    ignore = false;
    reply.onFrame(
        new JSONObject()
            .put("cmd", "SET_ACTIVITY")
            .put("nonce", frames.get(1).getString("nonce"))
            .toString());
    advance(2000);
    require("Live");
    assertEquals("RoChess!", sent(2).getString("name"));
    assertEquals("Roblox via LARP RPC", sent(2).getString("details"));
    assertEquals(start, current.live.start);
  }

  @Test
  public void leavingDuringLookupCancelsDelayedFallback() throws Exception {
    FakeGames monitor = link();
    add("other.app", 1);
    advance(3500);
    require("Ready");
    assertTrue(monitor.stopped);
    monitor.sink.accept(CHESS);
    advance(14000);
    assertTrue(frames.isEmpty());
  }

  @Test
  public void oldEchoRetriesAsText() throws Exception {
    FakeGames monitor = link();
    wrongEcho = 1;
    monitor.sink.accept(CHESS);
    advance(5600);
    require("Live");
    assertTrue(current.issue.contains("text only"));
    assertEquals(3, frames.size());
    assertNull(sent(1));
    assertEquals("Playing RoChess! via LARP RPC", sent(2).getString("details"));
    assertEquals("Roblox", sent(2).getString("name"));
    assertFalse(sent(2).has("buttons"));
  }

  @Test
  public void wrongEchoDoesNotClaimSuccess() throws Exception {
    FakeGames monitor = link();
    wrongEcho = 2;
    monitor.sink.accept(CHESS);
    advance(6500);
    require("Offline");
    assertNull(current.live);
    assertTrue(current.issue.contains("different game text"));
  }

  @Test
  public void noEchoAndCoverUpdates() throws Exception {
    FakeGames monitor = link();
    nonceOnly = true;
    monitor.sink.accept(CHESS);
    advance(1500);
    require("Live");
    Roblox.Game illustrated =
        CHESS.withIcon("https://tr.rbxcdn.com/180DAY-abc123/512/512/Image/Png/noFilter");
    monitor.sink.accept(illustrated);
    advance(5800);
    require("Live");
    assertEquals(2, frames.size());
    assertEquals(illustrated.icon, sent(1).getJSONObject("assets").getString("large_image"));
    assertEquals("RoChess!", sent(1).getString("name"));
    assertEquals("Roblox via LARP RPC", sent(1).getString("details"));
  }

  @Test
  public void resendFromNotification() throws Exception {
    FakeGames monitor = link();
    monitor.sink.accept(CHESS);
    advance(1600);
    require("Live");
    NotificationManager manager = svc.getSystemService(NotificationManager.class);
    Notification n = shadowOf(manager).getNotification(NOTICE);
    assertEquals(2, n.actions.length);
    assertEquals("Resend as text", n.actions[1].title.toString());
    Intent action = shadowOf(n.actions[1].actionIntent).getSavedIntent();
    assertEquals(RESEND, action.getAction());
    svc.onStartCommand(action, 0, 2);
    advance(5700);
    require("Live");
    assertTrue(current.issue.contains("text only"));
    assertEquals(3, frames.size());
    assertNull(sent(1));
    assertEquals("Playing RoChess! via LARP RPC", sent(2).getString("details"));
    assertFalse(sent(2).has("assets") || sent(2).has("buttons"));
    assertEquals(1, shadowOf(manager).getNotification(NOTICE).actions.length);
    svc.onStartCommand(action, 0, 3);
    advance(5400);
    assertEquals(3, frames.size());
  }

  @Test
  public void staleResendAfterSwitch() throws Exception {
    FakeGames monitor = link();
    monitor.sink.accept(CHESS);
    advance(1200);
    require("Live");
    Intent action = new Intent(RESEND).putExtra("universe", CHESS.universe);
    add("other.app", 1);
    advance(1800);
    svc.onStartCommand(action, 0, 2);
    advance(5300);
    require("Ready");
    assertEquals(2, frames.size());
    assertNull(sent(1));
    assertNull(current.live);
  }

  @Test
  public void timedRobloxDoesNotQueryAccount() throws Exception {
    svc.newFeed =
        () -> {
          throw new AssertionError("Unexpected account check");
        };
    Data.prefs(app).edit().putBoolean("on.roblox", true).putLong(Roblox.USER, 593L).commit();
    svc.onStartCommand(new Intent(RUN).putExtra("pin", "roblox").putExtra("seconds", 60), 0, 1);
    require("Live");
    assertTrue(current.manual);
    assertEquals("Roblox", current.live.entry.name);
    assertNull(current.live.game);
  }

  @Test
  public void launchOneGame() throws Exception {
    svc.newFeed =
        () -> {
          throw new AssertionError("Unexpected account check");
        };
    Intent launch =
        new Intent(RUN)
            .putExtra(ONE_GAME, 2753915549L)
            .putExtra("universe", 994732206L)
            .putExtra("title", "Blox Fruits");
    svc.onStartCommand(launch, 0, 1);
    require("Ready");
    add("com.instagram.android", 1);
    Thread.sleep(1500);
    advance(3000);
    assertNull(current.live);
    add(Roblox.APP, 1);
    Thread.sleep(1500);
    advance(3000);
    require("Live");
    assertEquals("Blox Fruits", current.live.caption);
    add("com.instagram.android", 1);
    advance(3000);
    require("Offline");
    assertNull(current.live);
  }

  @Test
  public void timed() throws Exception {
    pin();
    require("Live");
    assertEquals("mytest", current.live.handle);
    assertTrue(current.manual);
    advance(62000);
    require("Offline");
  }

  @Test
  public void fallback() throws Exception {
    rejects = 1;
    pin();
    advance(6400);
    require("Live");
    assertEquals(2, frames.size());
    assertTrue(current.issue.isEmpty());
    assertFalse(current.live.animated);
    JSONObject first = frames.get(0).getJSONObject("args").getJSONObject("activity"),
        retry = frames.get(1).getJSONObject("args").getJSONObject("activity");
    assertTrue(first.getJSONObject("assets").getString("large_image").endsWith(".gif"));
    assertTrue(retry.getJSONObject("assets").getString("large_image").endsWith("tiktok.png"));
    assertEquals(
        first.getJSONArray("buttons").toString(), retry.getJSONArray("buttons").toString());
    assertEquals(first.getString("state_url"), retry.getString("state_url"));
  }

  @Test
  public void textFallback() throws Exception {
    rejects = 2;
    pin();
    advance(11000);
    require("Live");
    assertEquals(3, frames.size());
    assertTrue(current.issue.contains("text only"));
    JSONObject result = frames.get(2).getJSONObject("args").getJSONObject("activity");
    assertEquals("TikTok", result.getString("details"));
    assertFalse(result.has("buttons") || result.has("assets"));
  }

  @Test
  public void staleReply() throws Exception {
    ignore = true;
    pin();
    require("Sending");
    reply.onFrame("{\"cmd\":\"SET_ACTIVITY\",\"nonce\":\"bogus\"}");
    require("Sending");
    assertNull(current.live);
    svc.onDestroy();
    advance(900);
    assertTrue(closed);
    assertTrue(frames.get(1).getJSONObject("args").isNull("activity"));
    svc = Robolectric.buildService(PresenceService.class).create().get();
  }

  @Test
  public void declined() throws Exception {
    Data.prefs(app).edit().remove("appId").commit();
    pin();
    require("Offline");
    assertTrue(frames.isEmpty());
  }

  private static final String COVER_ID = "ab67616d0000b2730123456789abcdef01234567";

  @Test
  public void spotifyUsesOnlyPublicImageMetadata() throws Exception {
    PlaybackState playing =
        new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 1000, 1f, 4000).build();
    MediaMetadata.Builder metadata =
        new MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "A song")
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, "content://private/album")
            .putString(
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
                "https://i.scdn.co.evil.example/image/" + COVER_ID);
    Rules.Song local =
        MusicReader.snapshot("com.spotify.music", metadata.build(), playing, 1000000, 5500);
    assertTrue(local.cover.isEmpty());
    for (String uri :
        Arrays.asList(
            "https://i.scdn.co/image/" + COVER_ID + "?secret=private",
            "spotify:image:" + COVER_ID)) {
      metadata.putString(MediaMetadata.METADATA_KEY_ART_URI, uri);
      Rules.Song s =
          MusicReader.snapshot("com.spotify.music", metadata.build(), playing, 1000000, 5500);
      assertEquals("https://i.scdn.co/image/" + COVER_ID, s.cover);
      JSONObject activity =
          Rules.Presence.listening(Data.library(app).entries.get("spotify"), s, true, true)
              .json(false);
      assertEquals(s.cover, activity.getJSONObject("assets").getString("large_image"));
      assertTrue(
          activity.getJSONObject("assets").getString("small_image").endsWith("/spotify.png"));
      assertEquals(1, activity.getJSONArray("buttons").length());
    }
  }

  @Test
  public void coversRefreshAndDisappearWhenThePlayerChanges() throws Exception {
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    Data.prefs(app).edit().putBoolean(wave.sync, true).putBoolean(wave.enabled, true).commit();
    Player p = spotify(false, false);
    require("Ready");
    p.song = new Rules.Song(wave, "Track", "Artist", "", 0, 0);
    advance(5500);
    assertTrue(sent(0).getJSONObject("assets").getString("large_image").endsWith("/wavelet.png"));
    p.song = new Rules.Song(wave, "Track", "Artist", "", 0, 0, COVER_ID);
    advance(5500);
    assertEquals(
        "https://i.scdn.co/image/" + COVER_ID,
        sent(1).getJSONObject("assets").getString("large_image"));
    assertEquals(2, sent(1).getJSONArray("buttons").length());
    p.song = song("Next track", 10000);
    advance(5500);
    assertEquals(1, sent(2).getJSONArray("buttons").length());
    assertFalse(sent(2).toString().contains(COVER_ID));
    assertFalse(sent(2).getJSONObject("assets").has("small_image"));
  }

  @Test
  public void rejectedAlbumArtRetainsWaveletLinks() throws Exception {
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    Data.prefs(app).edit().putBoolean(wave.sync, true).putBoolean(wave.enabled, true).commit();
    Player p = spotify(false, false);
    require("Ready");
    rejects = 1;
    p.song =
        new Rules.Song(
            wave,
            "Sample",
            "Artist",
            "spotify:track:0123456789ABCDEFGHIJKL",
            System.currentTimeMillis() - 10000,
            211000,
            COVER_ID);
    advance(15500);
    require("Live");
    assertEquals(2, frames.size());
    assertTrue(sent(0).getJSONObject("assets").getString("large_image").endsWith(COVER_ID));
    assertTrue(sent(1).getJSONObject("assets").getString("large_image").endsWith("wavelet.png"));
    for (String key : Arrays.asList("buttons", "timestamps", "details_url", "details", "state"))
      assertEquals(sent(0).get(key).toString(), sent(1).get(key).toString());
    assertEquals(2, sent(1).getJSONArray("buttons").length());
  }

  @Test
  public void waveletDirectTimeAndPrivacy() {
    Bundle item = new Bundle();
    item.putString("title", "Night shift");
    item.putString("artist", "Sample artist");
    item.putString("track", "abcdefghijk01234567890");
    for (String state : Arrays.asList("ad", "off", "paused", "idle", "", "unknown")) {
      item.putString("state", state);
      assertNull(WaveletLink.decode(item, 1000000, 5500).song);
    }
    item.putString("state", "playing");
    Rules.Song partial = WaveletLink.decode(item, 1000000, 5500).song;
    assertTrue(partial.cover.isEmpty());
    item.putString("coverId", "https://i.scdn.co/image/" + COVER_ID);
    assertTrue(WaveletLink.decode(item, 1000000, 5500).song.cover.isEmpty());
    item.putString("coverId", COVER_ID);
    assertEquals(0, partial.start);
    assertEquals(0, partial.end);
    item.putLong("sample", 4000);
    item.putLong("position", 37000);
    item.putLong("duration", 211000);
    MusicReader.Reading reading = WaveletLink.decode(item, 1000000, 5500);
    Rules.Song song = reading.song;
    assertTrue(reading.fromLink);
    assertEquals("https://i.scdn.co/image/" + COVER_ID, song.cover);
    assertTrue(reading.message(Rules.MusicApp.WAVELET, false).contains("Album cover available"));
    assertEquals("Night shift", song.title);
    assertEquals(Rules.MusicApp.WAVELET, song.player);
    assertEquals("https://open.spotify.com/track/abcdefghijk01234567890", song.link);
    assertEquals(961500, song.start);
    assertEquals(1172500, song.end);
    assertNull(WaveletLink.decode(item, 1000000, 17000).song);
    assertNull(WaveletLink.decode(item, 1000000, 3900).song);
    item.putString("track", "https://example.test/secret");
    assertTrue(WaveletLink.decode(item, 1000000, 5500).song.link.isEmpty());
    item.putLong("position", 210000);
    assertNull(WaveletLink.decode(item, 1000000, 5500).song);
    item.putLong("position", 37000);
    item.putString("title", "file:///private");
    assertNull(WaveletLink.decode(item, 1000000, 5500).song);
  }
}
