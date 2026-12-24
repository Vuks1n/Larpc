package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.util.EnumSet;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class PresenceService extends Service implements Discord.Updates {
  static final String STOP = "app.larp.rpc.STOP", RUN = "app.larp.rpc.RUN";
  static final String PLAYER_ONLY = "app.larp.rpc.PLAYER_ONLY";
  static final String RESEND = "app.larp.rpc.RESEND_GAME_TEXT";
  static final String CHANNEL = "sharing";
  static final int NOTICE = 23;

  static final class State {
    final boolean running, manual;
    final MusicApp musicOnly;
    final String status, issue;
    final long until;
    final Presence live;

    State(boolean run, String stat, String warn, Presence value, long end) {
      this(run, stat, warn, value, end, null);
    }

    State(boolean run, String stat, String warn, Presence value, long end, MusicApp music) {
      musicOnly = music;
      running = run;
      status = stat;
      issue = warn;
      live = value;
      until = end;
      manual = end != 0;
    }
  }

  static volatile State current = new State(false, "Offline", "", null, 0);
  private HandlerThread thread;
  private Handler worker;
  private SharedPreferences prefs;
  private Discord discord;
  private volatile boolean done;
  private boolean started;
  private long until, cursor, since;
  private Entry pinned;
  private Presence target;

  interface MusicSource {
    boolean granted();

    Song read(EnumSet<MusicApp> allowed);

    void close();
  }

  private MusicApp musicOnly;
  private MusicSource music;
  Supplier<MusicSource> newMusic = () -> new MusicReader(this, worker, this::onPlayback);

  private void onPlayback() {
    if (done || music == null) return;
    worker.removeCallbacks(tick);
    tick.run();
  }

  private void stopMusic() {
    if (music != null) music.close();
    music = null;
  }

  private EnumSet<MusicApp> players(boolean unlocked) {
    EnumSet<MusicApp> allowed = EnumSet.noneOf(MusicApp.class);
    for (MusicApp app : MusicApp.values()) {
      if ((musicOnly == null || musicOnly == app)
          && SpotifyAccess.enabled(prefs, app)
          && (unlocked || prefs.getBoolean(app.locked, false))) allowed.add(app);
    }
    return allowed;
  }

  private boolean playMusic(boolean unlocked) {
    EnumSet<MusicApp> allowed = players(unlocked);
    if (allowed.isEmpty()) {
      stopMusic();
      if (musicOnly != null && !SpotifyAccess.enabled(prefs, musicOnly)) finish("");
      return false;
    }
    if (music == null) music = newMusic.get();
    boolean direct = allowed.contains(MusicApp.WAVELET) && WaveletLink.supported(this);
    if (!music.granted() && !direct) {
      stopMusic();
      if (musicOnly != null)
        finish(
            "Allow Notification access under Settings → " + musicOnly.title + " to share music.");
      return false;
    }
    Song song = music.read(allowed);
    if (song == null || !allowed.contains(song.player)) return false;
    boolean timer = prefs.getBoolean("timer", true);
    boolean art = prefs.getBoolean("art", true);
    if (!art) song = song.withoutCover();
    if (target != null
        && target.song != null
        && target.art == art
        && (target.start > 0) == (timer && song.start > 0)
        && song.samePlayback(target.song, timer)) return true;
    if (target != null && target.song == null) change(null);
    target = Presence.listening(Data.library(this).entries.get(song.player.id), song, timer, art);
    discord.set(target);
    return true;
  }

  interface GameFeed {
    void start(long user, boolean art, Consumer<Roblox.Game> listener);

    void stop();
  }

  Supplier<GameFeed> newFeed = () -> new RobloxSync(getApplicationContext());
  private GameFeed feed;
  private Runnable gameTimeout;
  private Roblox.Game shown, launched;
  private long launchDeadline, linkedUser;
  private boolean entered;
  private volatile boolean oneGame;
  static final String ONE_GAME = "app.larp.rpc.ROBLOX_GAME";

  private final Focus focus = new Focus();
  private final BroadcastReceiver screen =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
          if (Intent.ACTION_SCREEN_OFF.equals(i.getAction()))
            worker.postAtFrontOfQueue(
                () -> {
                  if (done || discord == null) return;
                  since = cursor = System.currentTimeMillis();
                  focus.reset();
                  if (until != 0 || oneGame) finish("");
                  else if (!playMusic(false) && !done) change(null);
                });
        }
      };
  private final Runnable tick =
      new Runnable() {
        @Override
        public void run() {
          if (done) return;
          try {
            if (until > 0 && SystemClock.elapsedRealtime() >= until) {
              finish("");
              return;
            }
            boolean unlocked =
                getSystemService(PowerManager.class).isInteractive()
                    && !getSystemService(KeyguardManager.class).isKeyguardLocked();
            if (until > 0) {
              if (!unlocked) {
                finish("");
                return;
              }
              change(pinned);
            } else {
              if (musicOnly == null && !Data.usageGranted(PresenceService.this)) {
                finish("Usage Access was turned off.");
                return;
              }
              Entry foreground = unlocked && musicOnly == null ? foreground() : null;
              if (oneGame) {
                if (!unlocked
                    || (foreground == null
                        && (entered
                            ? !Roblox.APP.equals(focus.pkg)
                            : SystemClock.elapsedRealtime() > launchDeadline))) {
                  finish("");
                  return;
                }
                if (foreground != null) entered = true;
              }
              if (oneGame || !playMusic(unlocked)) {
                if (done) return;
                // A paused or unavailable player must not publish the saved caption for the
                // connected app.
                if (foreground != null && SpotifyAccess.enabled(prefs, MusicApp.of(foreground.id)))
                  foreground = null;
                change(foreground);
              }
              if (!unlocked) {
                focus.reset();
                since = cursor = System.currentTimeMillis();
              }
            }
            worker.postDelayed(
                this,
                musicOnly == MusicApp.WAVELET
                        && (WaveletLink.supported(PresenceService.this)
                            || prefs.getBoolean(WaveletControls.OPT_IN, false))
                    ? 1600
                    : musicOnly != null ? 4000 : unlocked ? 1550 : 4000);
          } catch (RuntimeException exc) {
            finish(
                musicOnly != null
                    ? "Couldn’t read " + musicOnly.title + ". Check Notification access."
                    : "Couldn’t read app activity. Check Android Usage Access.");
          }
        }
      };

  private Entry foreground() {
    long now = System.currentTimeMillis();
    if (cursor > now || now - cursor > 20000) {
      cursor = now;
      focus.reset();
    }
    // Slow app launches can deliver usage events several seconds after their timestamp.
    // Re-read a bounded overlap, never going back before this session or the last screen lock.
    UsageEvents events =
        getSystemService(UsageStatsManager.class).queryEvents(Math.max(cursor - 10000, since), now);
    cursor = now;
    if (events == null) {
      focus.reset();
      return null;
    }
    UsageEvents.Event ev = new UsageEvents.Event();
    while (events.hasNextEvent()) {
      events.getNextEvent(ev);
      int kind = ev.getEventType();
      if (kind == UsageEvents.Event.MOVE_TO_FOREGROUND
          || kind == UsageEvents.Event.MOVE_TO_BACKGROUND)
        focus.event(
            ev.getPackageName(), kind == UsageEvents.Event.MOVE_TO_FOREGROUND, ev.getTimeStamp());
      else if (kind == UsageEvents.Event.SCREEN_NON_INTERACTIVE
          || kind == UsageEvents.Event.KEYGUARD_SHOWN) focus.reset();
    }
    Entry e = focus.current(Data.library(this), true, now);
    if (oneGame) return e != null && e.id.equals("roblox") ? e : null;
    return e != null && Data.enabled(prefs, e) ? e : null;
  }

  private void cancelGameWait() {
    if (gameTimeout != null) worker.removeCallbacks(gameTimeout);
    gameTimeout = null;
  }

  private void stopFeed() {
    cancelGameWait();
    if (feed != null) feed.stop();
    feed = null;
    linkedUser = 0;
    shown = null;
  }

  private void change(Entry e) {
    if (target != null && e != null && target.entry.id.equals(e.id)) return;
    if (target != null) {
      stopFeed();
      target = null;
      discord.set(null);
      if ("Checking game".equals(current.status)) status("Ready", null, "");
    }
    if (e == null) return;
    target = Data.preview(prefs, e, System.currentTimeMillis(), pinned == null);
    if (oneGame) target = target.playing(launched);
    long user = prefs.getLong(Roblox.USER, 0);
    if (oneGame || pinned != null || !e.id.equals("roblox") || user <= 0) {
      discord.set(target);
      return;
    }
    // A connected player often opens Roblox and enters a game a few seconds later.
    // Give the title the first send instead of immediately publishing a random caption.
    Presence session = target;
    linkedUser = user;
    feed = newFeed.get();
    gameTimeout =
        () -> {
          gameTimeout = null;
          updateGame(session, user, null);
        };
    worker.postDelayed(gameTimeout, 10000);
    status("Checking game", null, "");
    feed.start(
        user,
        session.art,
        game -> {
          if (!done) worker.post(() -> updateGame(session, user, game));
        });
  }

  // Recheck the device and account before an asynchronous send or a notification retry.
  private boolean robloxVisible() {
    try {
      if (!oneGame && (linkedUser <= 0 || prefs.getLong(Roblox.USER, 0) != linkedUser))
        return false;
      if (!Data.usageGranted(this)
          || !getSystemService(PowerManager.class).isInteractive()
          || getSystemService(KeyguardManager.class).isKeyguardLocked()) return false;
      Entry visible = foreground();
      return visible != null && visible.id.equals("roblox");
    } catch (RuntimeException denied) {
      return false;
    }
  }

  private void resend(State requested) {
    if (done
        || requested != current
        || requested.live == null
        || requested.live.game == null
        || discord == null
        || !requested.issue.isEmpty()) return;
    if (!robloxVisible()) {
      if (oneGame) finish("");
      else change(null);
      return;
    }
    discord.resendGameAsText(requested.live);
  }

  private void updateGame(Presence session, long user, Roblox.Game game) {
    if (done || target != session || feed == null || user != linkedUser) return;
    if (!robloxVisible()) {
      change(null);
      return;
    }
    if (game == null && gameTimeout != null) return;
    cancelGameWait();
    if (game != null
        && shown != null
        && game.universe == shown.universe
        && game.place == shown.place
        && game.title.equals(shown.title)
        && game.icon.equals(shown.icon)) return;
    shown = game;
    discord.set(session.playing(game));
  }

  @Override
  public void onCreate() {
    super.onCreate();
    thread = new HandlerThread("LarpPresence");
    thread.start();
    worker = new Handler(thread.getLooper());
    prefs = Data.prefs(this);
    NotificationChannel chan =
        new NotificationChannel(CHANNEL, "Activity sharing", NotificationManager.IMPORTANCE_LOW);
    chan.setDescription("Status and stop control for your Discord activity.");
    getSystemService(NotificationManager.class).createNotificationChannel(chan);
    IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(screen, filter);
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    if (intent != null && RESEND.equals(intent.getAction())) {
      if (!started || done) stopSelf();
      else {
        State snapshot = current;
        if (snapshot.live != null
            && snapshot.live.game != null
            && snapshot.live.game.universe == intent.getLongExtra("universe", 0))
          worker.post(() -> resend(snapshot));
      }
      return START_NOT_STICKY;
    }
    if (intent == null || !RUN.equals(intent.getAction())) {
      finish("");
      return START_NOT_STICKY;
    }
    if (started || done) return START_NOT_STICKY;
    started = true;
    oneGame = intent.hasExtra(ONE_GAME);
    musicOnly = oneGame ? null : MusicApp.of(intent.getStringExtra(PLAYER_ONLY));
    if (!oneGame && intent.hasExtra(PLAYER_ONLY) && musicOnly == null) {
      finish("Choose a supported music player.");
      return START_NOT_STICKY;
    }
    if (oneGame) {
      launchDeadline = SystemClock.elapsedRealtime() + 60000L;
      try {
        launched =
            new Roblox.Game(
                intent.getLongExtra("universe", 0),
                intent.getLongExtra(ONE_GAME, 0),
                intent.getStringExtra("title"),
                "",
                intent.getStringExtra("art"));
      } catch (IllegalArgumentException invalid) {
        finish("Choose a Roblox game first.");
        return START_NOT_STICKY;
      }
    }
    final String pin = oneGame || musicOnly != null ? null : intent.getStringExtra("pin");
    int seconds = intent.getIntExtra("seconds", 0);
    long startMono = SystemClock.elapsedRealtime();
    until = pin == null ? 0 : startMono + Math.max(30, Math.min(7200, seconds)) * 1000L;
    since = cursor = System.currentTimeMillis();
    current = new State(true, "Connecting", "", null, until, musicOnly);
    try {
      Notification n = notice(current);
      if (Build.VERSION.SDK_INT >= 34)
        startForeground(NOTICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
      else startForeground(NOTICE, n);
    } catch (RuntimeException ex) {
      finish("Android couldn’t start sharing. Allow notifications and try again.");
      return START_NOT_STICKY;
    }
    worker.post(
        () -> {
          if (done) return;
          long client = Data.id(prefs);
          if (client == 0) {
            finish("Add a valid Discord Application ID first.");
            return;
          }
          if (pin != null) {
            pinned = Data.library(this).entries.get(pin);
            if (pinned == null) {
              finish("This app is unavailable. Pick another app.");
              return;
            }
          }
          discord = new Discord(this, worker, client, this);
          discord.musicSession =
              musicOnly != null || (pin == null && !oneGame && !players(true).isEmpty());
          discord.open();
          if (!done) tick.run();
        });
    return START_NOT_STICKY;
  }

  @Override
  public void status(String state, Presence value, String note) {
    if (done) return;
    if (gameTimeout != null && "Ready".equals(state)) state = "Checking game";
    State s = new State(true, state, note, value, until, musicOnly);
    current = s;
    try {
      getSystemService(NotificationManager.class).notify(NOTICE, notice(s));
    } catch (RuntimeException ignored) {
    }
  }

  @Override
  public void fail(String why) {
    finish(why);
  }

  private synchronized void finish(String issue) {
    if (done) return;
    done = true;
    current = new State(false, "Offline", issue, null, 0);
    stopSelf();
  }

  private Notification notice(State s) {
    int f = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
    PendingIntent open =
        PendingIntent.getActivity(
            this,
            0,
            new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            f);
    PendingIntent stop =
        PendingIntent.getService(
            this, 1, new Intent(this, PresenceService.class).setAction(STOP), f);
    String msg =
        s.live != null
            ? (s.live.song != null && !s.live.song.artist.isEmpty()
                ? s.live.caption + "  ·  " + s.live.song.artist
                : s.live.entry.name + "  ·  " + s.live.caption)
            : s.status.equals("Ready")
                ? (s.musicOnly != null
                    ? "Waiting for " + s.musicOnly.title + " playback"
                    : oneGame ? "Waiting for Roblox" : "Waiting for a selected app")
                : s.status + "…";
    Notification.Builder b =
        new Notification.Builder(this, CHANNEL)
            .setContentTitle("LARP RPC")
            .setContentText(msg)
            .setContentIntent(open)
            .setColor(0xffbdf878)
            .setSmallIcon(R.drawable.signal)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(new Notification.Action.Builder(null, "Stop sharing", stop).build());
    if (s.live != null && s.live.game != null) {
      if (s.issue.isEmpty()) {
        Intent retry =
            new Intent(this, PresenceService.class)
                .setAction(RESEND)
                .putExtra("universe", s.live.game.universe);
        PendingIntent again =
            PendingIntent.getService(
                this, 2, retry, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
        b.addAction(new Notification.Action.Builder(null, "Resend as text", again).build());
      } else b.setContentText(s.live.details(true));
    }
    if (s.manual)
      b.setShowWhen(true)
          .setUsesChronometer(true)
          .setChronometerCountDown(true)
          .setWhen(System.currentTimeMillis() + (until - SystemClock.elapsedRealtime()));
    if (Build.VERSION.SDK_INT >= 31)
      b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    return b.build();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }

  @Override
  public void onTaskRemoved(Intent i) {
    finish("");
  }

  @Override
  public void onDestroy() {
    if (!done) {
      done = true;
      current = new State(false, "Offline", "", null, 0);
    }
    unregisterReceiver(screen);
    worker.removeCallbacksAndMessages(null);
    worker.postAtFrontOfQueue(
        () -> {
          stopMusic();
          stopFeed();
          if (discord != null) discord.close();
          thread.quitSafely();
        });
    stopForeground(STOP_FOREGROUND_REMOVE);
    getSystemService(NotificationManager.class).cancel(NOTICE);
    super.onDestroy();
  }
}
