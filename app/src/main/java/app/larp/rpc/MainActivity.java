package app.larp.rpc;

import static app.larp.rpc.Data.*;
import static app.larp.rpc.PresenceService.*;
import static app.larp.rpc.Rules.*;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public final class MainActivity extends Ui {
  final Updates updates = new Updates(this);
  final MusicPanel spotify = new MusicPanel(this, MusicApp.SPOTIFY);
  final MusicPanel wavelet = new MusicPanel(this, MusicApp.WAVELET);

  private MusicPanel musicPanel(String id) {
    if (MusicApp.WAVELET.id.equals(id)) return wavelet;
    return MusicApp.SPOTIFY.id.equals(id) ? spotify : null;
  }

  private ProgressBar songProgress;
  private MusicApp pendingMusic;
  private final RobloxPanel roblox = new RobloxPanel(this);
  private Roblox.Game waitingGame, pendingGame;
  private int tab, filter;
  private LinearLayout root, stage;
  private String selected, query = "";
  private long sampleStart;
  private State state;
  private TextView clock, subclock;
  private boolean visible, scanning, returnToSetup;
  private final String[] tabs = {"Home", "Apps", "Settings", "GitHub"};
  private final String[] symbols = {"house", "layout-grid", "settings"};
  private static final String[] filters = {
    "All", "Enabled", "Installed", "Games", "Music", "Video"
  };
  private final Runnable tick =
      new Runnable() {
        public void run() {
          if (!visible) return;
          if (state != current) {
            state = current;
            if (tab == 0 || tab == 2) draw(false);
          }
          updateTime();
          main.postDelayed(this, 500);
        }
      };

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    selected = prefs.getString("selected", "tiktok");
    if (b != null) {
      tab = b.getInt("tab");
      filter = b.getInt("filter");
      query = b.getString("q", "");
      spotify.returning = b.getBoolean("returnSpotify");
      spotify.linking = b.getBoolean("linkSpotify");
      wavelet.returning = b.getBoolean("returnWavelet");
      wavelet.linking = b.getBoolean("linkWavelet");
      pendingMusic = MusicApp.of(b.getString("pendingMusic"));
      if (pendingMusic != null) awaitingNotification = b.getBoolean("askingMusic");
    }
    sampleStart = System.currentTimeMillis();
    state = current;
    FrameLayout screen = new FrameLayout(this);
    screen.setBackgroundColor(BG);
    root =
        new LinearLayout(this) {
          @Override
          protected void onMeasure(int ws, int hs) {
            int width = Math.min(dp(640), MeasureSpec.getSize(ws));
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), hs);
          }
        };
    root.setOrientation(LinearLayout.VERTICAL);
    screen.addView(root, new FrameLayout.LayoutParams(F, F, Gravity.CENTER_HORIZONTAL));
    setContentView(screen);
    edge(getWindow(), screen);
    library(this);
    draw(false);
    if (b == null && WaveletLink.SHOW.equals(getIntent().getAction())) wavelet.open();
    if (Build.VERSION.SDK_INT >= 33)
      getOnBackInvokedDispatcher()
          .registerOnBackInvokedCallback(
              android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    // Opening setup never starts a share or grants consent.
    if (WaveletLink.SHOW.equals(intent.getAction())) wavelet.open();
  }

  void back() {
    if (tab != 0) go(0);
    else moveTaskToBack(true);
  }

  @Override
  public void onBackPressed() {
    back();
  }

  @Override
  protected void onSaveInstanceState(Bundle b) {
    b.putBoolean("returnSpotify", spotify.returning);
    b.putBoolean("linkSpotify", spotify.linking);
    b.putBoolean("returnWavelet", wavelet.returning);
    b.putBoolean("linkWavelet", wavelet.linking);
    if (pendingMusic != null) b.putString("pendingMusic", pendingMusic.id);
    b.putBoolean("askingMusic", awaitingNotification);
    b.putInt("tab", tab);
    b.putInt("filter", filter);
    b.putString("q", query);
    super.onSaveInstanceState(b);
  }

  @Override
  protected void onResume() {
    super.onResume();
    visible = true;
    updates.resume();
    if (tab == 2 || (tab == 0 && state != current)) draw(false);
    tick.run();
    if (!scanning) {
      scanning = true;
      new Thread(
              () -> {
                try {
                  refresh(getApplicationContext());
                } catch (RuntimeException ignored) {
                  /* Keep the last complete list on package manager failure. */
                } finally {
                  main.post(
                      () -> {
                        scanning = false;
                        if (!visible || isFinishing() || isDestroyed()) return;
                        if (tab == 1 && adapter != null) adapter.populate();
                        if (tab == 0 && selected.startsWith("pkg.") && state.live == null)
                          draw(false);
                      });
                }
              },
              "ReadLaunchers")
          .start();
    }
    if (spotify.returning) spotify.onReturn();
    else if (wavelet.returning) wavelet.onReturn();
    else if (waitingGame != null) {
      Roblox.Game game = waitingGame;
      waitingGame = null;
      roblox.select(game);
    } else if (returnToSetup) {
      returnToSetup = false;
      startAuto();
    }
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == RobloxPanel.REQUEST && resultCode == RESULT_OK) {
      select(library(this).entries.get("roblox"));
      go(0);
      roblox.open();
    }
  }

  @Override
  protected void onPause() {
    visible = false;
    updates.pause();
    main.removeCallbacks(tick);
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    updates.destroy();
    super.onDestroy();
  }

  void go(int target) {
    hideKeyboard();
    if (target == 3) {
      openLink(PROJECT_URL);
      return;
    }
    dismiss();
    if (target != 1 || tab != 1) {
      filter = 0;
      query = "";
    }
    tab = target;
    draw(true);
  }

  void draw(boolean animate) {
    state = current;
    int previous = 0;
    if (!animate && stage != null && stage.getChildAt(0) instanceof ScrollView)
      previous = stage.getChildAt(0).getScrollY();
    root.removeAllViews();
    songProgress = null;
    clock = null;
    subclock = null;
    adapter = null;
    stage = add(root, col(), F, 0, 1);
    if (tab == 0) home();
    else if (tab == 1) apps();
    else settings();
    if (previous > 0 && stage.getChildAt(0) instanceof ScrollView) {
      View sc = stage.getChildAt(0);
      final int position = previous;
      sc.post(() -> sc.scrollTo(0, position));
    }
    divider(root, 0);
    LinearLayout nav = append(root, row());
    nav.setBackgroundColor(0xff14141b);
    pad(nav, 10, 0);
    for (int i = 0; i < tabs.length; i++) {
      int index = i, color = i == tab ? LIME : MUTED;
      LinearLayout b = col();
      b.setGravity(Gravity.CENTER);
      pad(b, 0, 11, 0, 10);
      if (i == 3) {
        ImageView github = img("icons/github");
        github.setAlpha(.76f);
        add(b, github, 23, 23);
      } else icon(b, symbols[i], 23, color);
      space(b, 5);
      fit(b, text(tabs[i], 11.5f, i == tab ? 700 : 500, color));
      add(nav, b, 0, W, 1);
      b.setSelected(i == tab);
      tap(b, () -> go(index));
    }
    if (animate) {
      stage.setAlpha(.5f);
      stage.animate().alpha(1).setDuration(150).start();
    }
    updateTime();
  }

  Entry selectedApp() {
    Entry e = library(this).entries.get(selected);
    return e != null ? e : library(this).entries.get("tiktok");
  }

  void select(Entry e) {
    selected = e.id;
    prefs.edit().putString("selected", selected).apply();
    sampleStart = System.currentTimeMillis();
  }

  private void updateTime() {
    long start = state.live != null ? state.live.start : sampleStart;
    if (clock != null) {
      long elapsed = Math.max(0, System.currentTimeMillis() - start);
      if (songProgress != null && state.live != null && state.live.song != null) {
        long duration = state.live.song.end - start;
        elapsed = Math.min(duration, elapsed);
        songProgress.setProgress((int) (elapsed * 1000 / Math.max(1, duration)));
        clock.setText(position(elapsed) + " / " + position(duration));
      } else clock.setText(format(elapsed / 1000));
    }
    if (subclock != null)
      subclock.setText(
          format((state.until - SystemClock.elapsedRealtime() + 999) / 1000) + " left");
  }

  private static String position(long ms) {
    return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60);
  }

  static String format(long seconds) {
    long v = Math.max(0, seconds);
    return String.format(Locale.US, "%02d:%02d:%02d", v / 3600, v / 60 % 60, v % 60);
  }

  private LinearLayout projectLink(String label, String url, int background, int tint) {
    LinearLayout link = row();
    link.setGravity(Gravity.CENTER);
    link.setMinimumHeight(dp(48));
    pad(link, 8, 9);
    fit(link, text(label, 13, 600, tint));
    space(link, 6);
    icon(link, "external-link", 14, tint);
    press(link, background, 12, 0, () -> openLink(url));
    return link;
  }

  private void home() {
    LinearLayout l = scrolling(stage);
    boolean compact =
        getResources().getConfiguration().screenWidthDp < 360
            || getResources().getConfiguration().fontScale > 1.18f;
    LinearLayout top = append(l, row());
    pad(top, 0, 19, 0, 21);
    ImageView mark = add(top, img("brand"), compact ? 28 : 35, compact ? 26 : 32);
    mark.setContentDescription("LARP");
    space(top, 9);
    TextView word = single(text("LARP", compact ? 19 : 23, 900, FG));
    fit(top, word);
    space(top, 5);
    fit(top, single(text("RPC", compact ? 19 : 23, 900, LIME)));
    flex(top);
    LinearLayout connect = row();
    pad(connect, 12, 8);
    icon(connect, "discord", 20, state.running ? LIME : VIOLET);
    space(connect, 7);
    String label =
        state.running
            ? (state.live != null ? "Sent" : state.status)
            : (id(prefs) == 0 ? "Connect" : "Discord");
    if (!compact || (id(prefs) == 0 && getResources().getConfiguration().fontScale < 1.4f))
      fit(connect, single(text(label, 13, 600, FG)));
    else {
      connect.removeViewAt(1);
      connect.setContentDescription("Discord, " + label);
    }
    press(connect, PANEL, 22, EDGE, this::setup);
    fit(top, connect);
    if (!state.issue.isEmpty()) {
      helpBox(
          l,
          state.live == null ? "circle-alert" : "circle-help",
          state.issue + "  Tap for setup.",
          state.live == null ? RED : LIME);
      tap(
          l.getChildAt(l.getChildCount() - 1),
          state.issue.contains("Notification access")
              ? (state.issue.contains("Wavelet") ? wavelet::open : spotify::open)
              : this::setup);
      space(l, 12);
    }
    boolean waitingSong = state.musicOnly != null && state.live == null;
    Entry e =
        state.live != null
            ? state.live.entry
            : waitingSong ? library(this).entries.get(state.musicOnly.id) : selectedApp();
    MusicPanel panel = musicPanel(e.id);
    boolean waitingAuto =
        panel != null
            && state.running
            && state.live == null
            && !state.manual
            && state.musicOnly == null
            && "Ready".equals(state.status)
            && SpotifyAccess.enabled(prefs, panel.app);
    boolean waitingPlayer = waitingSong || waitingAuto;
    Presence preview =
        state.live != null
            ? state.live
            : waitingPlayer
                ? new Presence(
                    e, 2, "Waiting for playback", "", 0, true, "Check " + e.name + " below")
                : preview(prefs, e, sampleStart, false);

    LinearLayout card = section(l);
    card.setBackground(bg(PANEL, 23, EDGE));
    card.setClipToOutline(true);
    FrameLayout banner = new FrameLayout(this);
    NightView picture = new NightView(this);
    banner.addView(picture, new FrameLayout.LayoutParams(F, W));
    LinearLayout chip = row();
    pad(chip, 10, 6);
    chip.setBackground(bg(0xcd151329, 18, 0x33ffffff));
    icon(chip, state.live != null ? "radio" : "eye", 14, state.live != null ? LIME : FG);
    space(chip, 6);
    fit(
        chip,
        text(
            state.live != null
                ? "Sent to Discord"
                : waitingSong ? "Music only" : waitingAuto ? "Waiting for music" : "Preview",
            12,
            600,
            FG));
    FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(W, W, Gravity.START | Gravity.TOP);
    cp.leftMargin = dp(13);
    cp.topMargin = dp(13);
    banner.addView(chip, cp);
    append(card, banner);
    LinearLayout info = row();
    pad(info, 16, 15, 12, 16);
    int appSize = compact ? 54 : 66;
    boolean rich = state.live == null || state.issue.isEmpty();
    if (preview.animated && rich) {
      FrameLayout avatar = add(info, new FrameLayout(this), appSize, appSize);
      avatar.addView(appIcon(e, appSize), new FrameLayout.LayoutParams(F, F));
      ImageView badge = glyph("sparkles", VIOLET);
      badge.setBackground(bg(0xff30294c, 13, PANEL));
      pad(badge, 5, 5);
      avatar.addView(
          badge, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.END | Gravity.BOTTOM));
      avatar.setContentDescription("Preview " + e.name + " animation");
      avatar.setOnClickListener(v -> openLink(e.animation));
    } else add(info, appIcon(e, appSize), appSize, appSize);
    space(info, compact ? 10 : 14);
    LinearLayout details = grow(info, col());
    LinearLayout heading = append(details, row());
    TextView title = grow(heading, text(preview.activityName(!rich), 21, 700, FG));
    title.setMaxLines(preview.game == null ? 1 : 3);
    title.setEllipsize(TextUtils.TruncateAt.END);
    boolean player = waitingPlayer || preview.song != null;
    if (player)
      add(heading, circle(e.name + " settings", "settings-2", DIM, 38, 10, 0, panel::open), 38, 34);
    else if (state.live == null && prefs.getString("line." + e.id, "").isEmpty()) {
      ImageView dice =
          circle(
              "Shuffle preview",
              "shuffle",
              DIM,
              38,
              10,
              0,
              () -> {
                next(prefs, e);
                select(e);
                draw(false);
              });
      add(heading, dice, 38, 34);
    } else add(heading, circle("Edit activity", "pencil", DIM, 38, 10, 0, () -> edit(e)), 38, 34);
    TextView line = append(details, text(preview.details(!rich), 14, 500, 0xffd0d0dc));
    line.setMaxLines(5);
    line.setEllipsize(TextUtils.TruncateAt.END);
    if (rich && !preview.detailsUrl().isEmpty()) {
      line.setTextColor(VIOLET);
      tap(line, () -> openLink(preview.detailsUrl()));
    }
    String secondary = preview.state(!rich);
    if (preview.song != null)
      secondary = secondary.replace("via LARP RPC", "via\u00a0LARP\u00a0RPC");
    if (!secondary.isEmpty()) {
      space(details, 4);
      boolean linked = rich && !preview.stateUrl().isEmpty();
      TextView status =
          append(details, text(secondary, 13, linked ? 600 : 500, linked ? VIOLET : DIM));
      if (linked) tap(status, () -> openLink(preview.stateUrl()));
    }
    if (preview.song != null && preview.start > 0 && preview.song.end > preview.start) {
      space(details, 10);
      songProgress =
          add(
              details,
              new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal),
              F,
              5);
      songProgress.setMax(1000);
      songProgress.setProgressTintList(
          android.content.res.ColorStateList.valueOf(
              e.id.equals("wavelet") ? 0xffbdfa8e : 0xff56df93));
      songProgress.setProgressBackgroundTintList(
          android.content.res.ColorStateList.valueOf(0xff424250));
    }
    space(details, 7);
    LinearLayout meta = append(details, row());
    if (preview.start > 0) {
      icon(meta, "clock-3", 14, LIME);
      space(meta, 5);
      clock = fit(meta, text("00:00:00", 12.5f, 600, LIME));
      clock.setFontFeatureSettings("tnum");
      space(meta, 7);
      fit(meta, text("·", 14, 700, MUTED));
      space(meta, 7);
    }
    grow(
        meta,
        single(
            text(
                player
                    ? "Listening"
                    : verb(state.live != null && !state.issue.isEmpty() ? 0 : preview.type),
                12.5f,
                500,
                DIM)));
    if (state.manual && state.live != null) {
      space(details, 5);
      subclock = append(details, text("", 12, 600, VIOLET));
    }
    append(card, info);
    if (waitingPlayer) {
      LinearLayout launch = append(card, col());
      pad(launch, 14, 0, 14, 14);
      append(launch, secondary("Check " + e.name + " playback", "audio-lines", panel::open));
    } else if (rich) {
      boolean paired = preview.waveletSong();
      boolean stacked = paired && compact;
      LinearLayout links = append(card, stacked ? col() : row());
      pad(links, 14, 0, 14, 14);
      LinearLayout project = projectLink(GET_LABEL, PROJECT_URL, 0xff302a48, VIOLET);
      if (stacked) append(links, project);
      else grow(links, project);
      if (paired) {
        space(links, 8);
        LinearLayout wave = projectLink(WAVELET_LABEL, WAVELET_URL, 0xff203936, 0xffbdfa8e);
        if (stacked) append(links, wave);
        else grow(links, wave);
      }
    }
    View.OnClickListener editCard =
        v -> {
          if (player) panel.open();
          else edit(e);
        };
    info.setOnClickListener(editCard);
    banner.setOnClickListener(editCard);
    space(l, 15);
    LinearLayout actions = append(l, row());
    if (state.running) {
      grow(actions, button("Stop sharing", "square", 0xff372429, RED, this::stopSharing));
    } else {
      grow(actions, primary("Start sharing", "radio", this::startAuto));
      space(actions, 10);
      LinearLayout timer = button(null, "timer", SOFT, FG, () -> timed(e));
      timer.setContentDescription("Timed activity");
      add(actions, timer, 54, 52);
    }
    if (e.id.equals("roblox") && !state.running) {
      space(l, 13);
      LinearLayout r = section(l);
      item(r, "gamepad-2", "Roblox games", roblox.label(), roblox::open);
    }
    if (panel != null && !state.running) {
      space(l, 13);
      item(section(l), "headphones", e.name + " playback", panel.label(), panel::open);
    }
    if (state.running && state.live == null && !waitingPlayer) {
      space(l, 12);
      body(
          l,
          state.manual
              ? "Waiting for Discord to confirm your timed activity."
              : state.status.equals("Ready")
                  ? "Ready. Open an enabled app to share it. This preview stays private."
                  : state.status.equals("Checking game")
                      ? "Checking which Roblox game you’re playing…"
                      : "Waiting for Discord…");
    }
    space(l, 19);
    LinearLayout head = append(l, row());
    grow(head, text("My apps", 20, 700, FG));
    LinearLayout more = row();
    pad(more, 10, 12, 0, 12);
    fit(more, text("See all", 14, 600, LIME));
    space(more, 3);
    icon(more, "chevron-right", 16, LIME);
    fit(head, more);
    tap(more, () -> go(1));
    space(l, 4);
    LinkedHashSet<Entry> quick = new LinkedHashSet<>();
    if (!Arrays.asList("tiktok", "instagram", "youtube", "discord", "spotify", "wavelet", "roblox")
        .contains(e.id)) quick.add(e);
    for (Entry item : library(this).entries.values())
      if (enabled(prefs, item) && quick.size() < 7) quick.add(item);
    for (String key :
        new String[] {"tiktok", "instagram", "youtube", "discord", "spotify", "wavelet", "roblox"})
      quick.add(library(this).entries.get(key));
    int pos = 0;
    for (Entry item : quick) {
      if (pos >= 7) break;
      if (pos++ > 0) divider(l, 59);
      append(l, appRow(item, false));
    }
  }

  LinearLayout appRow(Entry e, boolean all) {
    MusicPanel music = musicPanel(e.id);
    LinearLayout r = row();
    pad(r, 0, 8, 0, 8);
    r.setMinimumHeight(dp(70));
    add(r, appIcon(e, 44), 44, 44);
    space(r, 14);
    LinearLayout txt = grow(r, col());
    LinearLayout header = append(txt, row());
    TextView name = single(text(e.name, 16, 600, FG));
    grow(header, name);
    if (all && e.installed) {
      space(header, 4);
      icon(header, "smartphone", 14, MUTED);
    }
    if (!prefs.getString("handle." + e.id, "").isEmpty()) {
      space(header, 5);
      icon(header, "link-2", 16, VIOLET);
    }
    space(txt, 4);
    append(
        txt,
        single(
            text(
                music != null && prefs.getBoolean(music.app.sync, false)
                    ? music.label()
                    : caption(prefs, e),
                13,
                400,
                DIM)));
    space(r, 7);
    Toggle sw =
        new Toggle(
            "Share " + e.name,
            enabled(prefs, e),
            on -> {
              prefs.edit().putBoolean("on." + e.id, on).apply();
              if (!on && music != null && current.musicOnly == music.app) stopSharing();
              if (on && !state.running) {
                select(e);
                if (tab == 0) draw(false);
              }
              if (tab == 1 && adapter != null && filter == 1 && !on)
                main.post(
                    () -> {
                      if (adapter != null) adapter.populate();
                    });
            });
    add(r, sw, 51, 48);
    tap(r, () -> edit(e));
    return r;
  }

  private CatalogAdapter adapter;

  private class CatalogAdapter extends BaseAdapter {
    final List<Entry> list = new ArrayList<>();

    void populate() {
      list.clear();
      String term = query.trim().toLowerCase(Locale.ROOT);
      for (Entry e : library(MainActivity.this).entries.values()) {
        if (filter == 1 && !enabled(prefs, e)
            || filter == 2 && !e.installed
            || filter == 3 && !e.game
            || filter == 4 && e.type != 2
            || filter == 5 && e.type != 3) continue;
        if (!term.isEmpty()
            && !e.name.toLowerCase(Locale.ROOT).contains(term)
            && !Arrays.toString(e.packages).toLowerCase(Locale.ROOT).contains(term)) continue;
        list.add(e);
      }
      if (filter == 2) Collections.sort(list, (x, y) -> x.name.compareToIgnoreCase(y.name));
      else if (filter == 0) Collections.sort(list, (x, y) -> Integer.compare(rank(x), rank(y)));
      notifyDataSetChanged();
    }

    int rank(Entry e) {
      return enabled(prefs, e) ? 0 : e.installed ? 1 : 2;
    }

    @Override
    public int getCount() {
      return list.size();
    }

    @Override
    public Entry getItem(int i) {
      return list.get(i);
    }

    @Override
    public long getItemId(int i) {
      return i;
    }

    @Override
    public View getView(int i, View unused, ViewGroup parent) {
      return appRow(getItem(i), true);
    }
  }

  void apps() {
    LinearLayout panel = append(stage, col());
    pad(panel, 20, 19, 20, 0);
    LinearLayout top = append(panel, row());
    grow(top, text("Apps", 28, 700, FG));
    add(top, circle("About apps", "circle-help", DIM, 40, 9, PANEL, this::appHelp), 40, 40);
    space(panel, 15);
    LinearLayout box = append(panel, row());
    box.setBackground(bg(PANEL, 15, EDGE));
    pad(box, 14, 0, 3, 0);
    icon(box, "search", 20, MUTED);
    EditText search = field("Search apps and games", query, 80);
    search.setBackground(null);
    search.setMinimumHeight(dp(48));
    pad(search, 10, 0);
    grow(box, search);
    search.setSelection(query.length());
    ImageView clear =
        add(box, circle("Clear search", "x", DIM, 40, 10, 0, () -> search.setText("")), 40, 40);
    clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
    HorizontalScrollView hs = append(stage, new HorizontalScrollView(this));
    hs.setHorizontalScrollBarEnabled(false);
    LinearLayout chips = row();
    pad(chips, 20, 14, 20, 10);
    hs.addView(chips);
    FrameLayout results = add(stage, new FrameLayout(this), F, 0, 1);
    pad(results, 20, 0);
    ListView list = new ListView(this);
    list.setVerticalScrollBarEnabled(false);
    list.setDivider(new ColorDrawable(0x15ffffff));
    list.setDividerHeight(Math.max(1, dp(.5f)));
    list.setSelector(new ColorDrawable(0));
    list.setDrawSelectorOnTop(false);
    TextView empty = text("No matches here. Try a different name or filter.", 15, 500, DIM);
    empty.setGravity(Gravity.CENTER);
    results.addView(empty, new FrameLayout.LayoutParams(F, F));
    results.addView(list, new FrameLayout.LayoutParams(F, F));
    list.setEmptyView(empty);
    adapter = new CatalogAdapter();
    list.setAdapter(adapter);
    adapter.populate();
    Runnable update =
        () -> {
          for (int i = 0; i < chips.getChildCount(); i++) {
            if (!(chips.getChildAt(i) instanceof TextView)) continue;
            TextView t = (TextView) chips.getChildAt(i);
            boolean sel = (int) t.getTag() == filter;
            t.setTextColor(sel ? INK : DIM);
            t.setBackground(bg(sel ? LIME : PANEL, 22, sel ? 0 : EDGE));
            t.setSelected(sel);
          }
        };
    for (int i = 0; i < filters.length; i++) {
      final int idx = i;
      TextView t = text(filters[i], 13.5f, 600, FG);
      t.setTag(i);
      pad(t, 16, 9);
      fit(chips, t);
      space(chips, 8);
      t.setOnClickListener(
          v -> {
            filter = idx;
            update.run();
            adapter.populate();
            list.setSelection(0);
            hideKeyboard();
          });
      if (i == filter) hs.post(() -> hs.scrollTo(Math.max(0, t.getLeft() - dp(20)), 0));
    }
    update.run();
    watch(
        search,
        s -> {
          query = s;
          clear.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
          if (adapter != null) {
            adapter.populate();
            list.setSelection(0);
          }
        });
  }

  void appHelp() {
    panel("Your app library");
    body(
        sheet,
        "Tap a row to change the activity type, choose a line or add a profile. Its switch controls"
            + " automatic sharing.");
    space(sheet, 16);
    helpBox(
        sheet,
        "smartphone",
        "The phone icon marks apps installed in this Android profile. Other presets can still be"
            + " previewed or shared with a timer.",
        LIME);
    space(sheet, 16);
    body(
        sheet,
        "New launcher apps appear when you reopen LARP RPC. Some editions of the same app use one"
            + " switch, including TikTok Lite and Instagram Lite.");
    space(sheet, 20);
    append(sheet, primary("Got it", null, this::dismiss));
  }

  void edit(Entry e) {
    panel("Edit activity");
    LinearLayout row = append(sheet, row());
    add(row, appIcon(e, 48), 48, 48);
    space(row, 12);
    LinearLayout head = grow(row, col());
    append(head, single(text(e.name, 19, 700, FG)));
    space(head, 3);
    append(
        head,
        text(
            enabled(prefs, e) ? "Automatic sharing enabled" : "Automatic sharing off",
            12.5f,
            500,
            DIM));
    if (!state.running)
      add(
          row,
          circle(
              "Preview saved activity",
              "eye",
              LIME,
              44,
              11,
              SOFT,
              () -> {
                select(e);
                go(0);
              }),
          44,
          44);
    MusicPanel music = musicPanel(e.id);
    if (music != null) {
      space(sheet, 16);
      LinearLayout sp = section(sheet);
      sp.setBackground(bg(SOFT, 16));
      item(sp, "headphones", e.name + " playback", music.label(), music::open);
      if (prefs.getBoolean(music.app.sync, false)) {
        space(sheet, 10);
        body(
            sheet,
            "The song replaces your saved lines during automatic sharing. The timer still uses this"
                + " preset.");
      }
    }
    if (e.id.equals("roblox")) {
      space(sheet, 16);
      LinearLayout rb = section(sheet);
      rb.setBackground(bg(SOFT, 16));
      item(rb, "gamepad-2", "Roblox games", roblox.label(), roblox::open);
    }
    space(sheet, 19);
    label(sheet, "Activity type");
    int[] type = {prefs.getInt("type." + e.id, e.type)};
    LinearLayout types = append(sheet, row());
    Runnable modes =
        () -> {
          for (int i = 0; i < types.getChildCount(); i++) {
            if (!(types.getChildAt(i) instanceof TextView)) continue;
            TextView t = (TextView) types.getChildAt(i);
            boolean sel = type[0] == (int) t.getTag();
            t.setTextColor(sel ? LIME : FG);
            t.setBackground(bg(sel ? 0xff29332a : SOFT, 12, sel ? 0xff658a4d : 0));
            t.setSelected(sel);
          }
        };
    for (int t : new int[] {0, 3, 2}) {
      TextView m = text(t == 2 ? "Listening" : verb(t), 13.5f, 600, FG);
      m.setTag(t);
      m.setGravity(Gravity.CENTER);
      pad(m, 1, 11);
      grow(types, m);
      if (t != 2) space(types, 6);
      m.setOnClickListener(
          v -> {
            type[0] = t;
            modes.run();
          });
    }
    modes.run();
    EditText profile;
    if (!profileBase(e.id).isEmpty()) {
      space(sheet, 21);
      label(sheet, e.name + " profile  ·  optional");
      profile = field("@username or profile URL", prefs.getString("handle." + e.id, ""), 200);
      append(sheet, profile);
      space(sheet, 7);
      body(sheet, "Adds a public link to your activity. Clear to remove.");
      TextView link = append(sheet, text("Preview profile  ↗", 13, 600, LIME));
      pad(link, 0, 12, 0, 0);
      link.setVisibility(profile.length() > 0 ? View.VISIBLE : View.GONE);
      watch(profile, value -> link.setVisibility(value.isEmpty() ? View.GONE : View.VISIBLE));
      link.setOnClickListener(
          v -> {
            String handle = handle(e.id, profile.getText().toString());
            if (handle == null || handle.isEmpty())
              profile.setError("Add a valid " + e.name + " handle");
            else openLink(profileBase(e.id) + handle);
          });
    } else profile = null;
    space(sheet, 20);
    label(sheet, "Status line");
    String original = prefs.getString("line." + e.id, "");
    EditText custom = field("Write your own", original, 120);
    custom.setSingleLine(false);
    custom.setMinLines(1);
    custom.setMaxLines(3);
    append(sheet, custom);
    TextView hint = append(sheet, text("", 12, 400, DIM));
    pad(hint, 1, 7, 0, 10);
    Runnable explain =
        () ->
            hint.setText(
                custom.getText().length() == 0
                    ? (prefs.getBoolean("rotate", true)
                        ? "A random line each time you open " + e.name
                        : "Uses the preview line below")
                    : "Fixed line  ·  " + custom.getText().length() + "/120");
    explain.run();
    LinearLayout choices = append(sheet, col());
    choices.setBackground(bg(0xff14141c, 14));
    Runnable check =
        () -> {
          for (int j = 0; j < choices.getChildCount(); j++) {
            LinearLayout r = (LinearLayout) choices.getChildAt(j);
            boolean on = custom.getText().toString().equals(r.getTag());
            ((TextView) r.getChildAt(0)).setTextColor(on ? LIME : FG);
            r.getChildAt(2).setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            r.setSelected(on);
          }
        };
    watch(
        custom,
        s -> {
          explain.run();
          check.run();
        });
    for (int k = -1; k < e.lines.length; k++) {
      String line = k < 0 ? "" : e.lines[k];
      LinearLayout option = append(choices, row());
      pad(option, 13, 11);
      option.setTag(line);
      grow(
          option,
          text(
              k == -1
                  ? (prefs.getBoolean("rotate", true) ? "Shuffle each session" : "Use preview line")
                  : line,
              13.5f,
              k < 0 ? 600 : 400,
              FG));
      space(option, 7);
      icon(option, "check", 17, LIME);
      tap(
          option,
          () -> {
            custom.setText(line);
            custom.setSelection(line.length());
            custom.clearFocus();
          });
    }
    check.run();
    LinearLayout extraSection = append(sheet, col());
    space(extraSection, 18);
    label(extraSection, "Second line  ·  optional");
    EditText extra =
        field(
            e.game ? "e.g. One spot left in the squad" : "Add a little context",
            prefs.getString("extra." + e.id, ""),
            80);
    append(extraSection, extra);
    if (profile != null) {
      extraSection.setVisibility(profile.length() > 0 ? View.GONE : View.VISIBLE);
      watch(
          profile, value -> extraSection.setVisibility(value.isEmpty() ? View.VISIBLE : View.GONE));
    }
    if (state.running) {
      space(sheet, 14);
      body(sheet, "Changes apply to your next activity.");
    }
    sticky(
        primary(
            state.live != null ? "Save changes" : "Save and preview",
            "check",
            () -> {
              String handle = profile == null ? "" : handle(e.id, profile.getText().toString());
              if (handle == null) {
                profile.setError("Enter a public handle or full profile URL");
                profile.requestFocus();
                return;
              }
              String line = clean(custom.getText().toString(), 120);
              if (!line.isEmpty() && line.length() < 2) {
                custom.setError("Use at least two characters");
                return;
              }
              String second = handle.isEmpty() ? clean(extra.getText().toString(), 80) : "";
              if (second.length() == 1) {
                extra.setError("Use at least two characters");
                return;
              }
              prefs
                  .edit()
                  .putString("extra." + e.id, second)
                  .putString("line." + e.id, line)
                  .putString("handle." + e.id, handle)
                  .putInt("type." + e.id, type[0])
                  .apply();
              select(e);
              go(0);
            }));
  }

  void timed(Entry e) {
    panel("Timed activity");
    LinearLayout a = append(sheet, row());
    add(a, appIcon(e, 52), 52, 52);
    space(a, 13);
    LinearLayout info = grow(a, col());
    append(info, text(e.name, 17, 700, FG));
    space(info, 4);
    append(info, text(caption(prefs, e), 14, 500, DIM));
    String handle = prefs.getString("handle." + e.id, "");
    if (!handle.isEmpty()) append(info, text("@" + handle, 13, 600, VIOLET));
    String extra = prefs.getString("extra." + e.id, "");
    if (!extra.isEmpty()) append(info, text(extra, 13, 500, DIM));
    space(sheet, 19);
    body(
        sheet,
        "Pin this activity on Discord even when the app is closed. No Usage Access needed. It ends"
            + " on lock, when time runs out or when you stop it.");
    space(sheet, 16);
    label(sheet, "Start sharing for");
    for (int sec : new int[] {60, 900, 1800, 3600}) {
      append(
          sheet,
          secondary(
              sec == 60 ? "1 minute · test" : sec == 3600 ? "1 hour" : (sec / 60) + " minutes",
              sec == 60 ? "radio" : "timer",
              () -> {
                if (!canShare()) return;
                select(e);
                permissionThenStart(e, sec);
              }));
      space(sheet, 8);
    }
  }

  private void settings() {
    LinearLayout l = scrolling(stage);
    space(l, 20);
    append(l, text("Settings", 28, 700, FG));
    space(l, 23);
    label(l, "Connection");
    LinearLayout connection = section(l);
    item(
        connection,
        "discord",
        "Discord",
        id(prefs) == 0
            ? "Add your Application ID"
            : state.running ? (state.live != null ? "Sent" : state.status) : "Application ID saved",
        this::setup);
    divider(connection, 50);
    item(connection, "headphones", "Spotify", spotify.label(), spotify::open);
    divider(connection, 50);
    item(connection, "audio-lines", "Wavelet", wavelet.label(), wavelet::open);
    divider(connection, 50);
    item(connection, "gamepad-2", "Roblox", roblox.label(), roblox::open);
    divider(connection, 50);
    item(
        connection,
        "smartphone",
        "Usage Access",
        usageGranted(this) ? "Allowed on this device" : "Required for automatic sharing",
        this::showUsage);
    divider(connection, 50);
    item(
        connection,
        "bell",
        "Notifications",
        getSystemService(NotificationManager.class).areNotificationsEnabled()
            ? "Stop sharing from the notification"
            : "Allow for quick stop controls",
        () -> appSettings(true));
    space(l, 23);
    label(l, "Presence");
    LinearLayout display = section(l);
    setting(
        display,
        "shuffle",
        "Shuffle lines",
        "Pick a line for each new session unless you set a fixed one.",
        "rotate",
        true);
    divider(display, 50);
    setting(
        display,
        "clock-3",
        "Elapsed time",
        "Show how long the activity has been running.",
        "timer",
        true);
    divider(display, 50);
    setting(
        display,
        "image",
        "App artwork",
        "Show app icons and album covers on Discord.",
        "art",
        true);
    divider(display, 50);
    setting(
        display,
        "sparkles",
        "Animated icons",
        "Use GIFs for apps marked with sparkles when artwork is on.",
        "animateIcons",
        true);
    divider(display, 50);
    setting(display, "moon", "Animate cat", "Bring the rooftop to life on Home.", "cat", true);
    space(l, 12);
    body(l, "Discord changes apply to your next activity.");
    space(l, 23);
    label(l, "About");
    LinearLayout more = section(l);
    item(
        more,
        "rotate-ccw",
        "App updates",
        "Version " + updates.version() + "  ·  Check for updates",
        updates::show);
    divider(more, 50);
    item(more, "shield-check", "Privacy and controls", null, this::privacy);
    divider(more, 50);
    item(more, "circle-help", "Troubleshooting", null, this::trouble);
    divider(more, 50);
    item(more, "book-open", "Credits and licenses", "Personal use only", this::credits);
    space(l, 16);
    append(l, button("Reset local settings", "rotate-ccw", PANEL, RED, this::reset));
  }

  private void privacy() {
    panel("Privacy and controls");
    helpBox(
        sheet,
        "shield-check",
        "LARP RPC shares through Discord on your phone. Update checks contact GitHub for public"
            + " release details. Turn them off under App updates. Optional Roblox features also use"
            + " the internet.",
        LIME);
    space(sheet, 17);
    title(sheet, "On this device");
    space(sheet, 6);
    body(
        sheet,
        "Android Usage Access can reveal app history. During automatic sharing LARP RPC checks"
            + " recent app changes to determine which app is in front. It never reads messages,"
            + " screen contents or what you watch. No activity history is saved.");
    space(sheet, 17);
    title(sheet, "Spotify and Wavelet");
    space(sheet, 6);
    body(
        sheet,
        "Wavelet 1.0 and later share directly when enabled in both apps. Spotify and older Wavelet"
            + " versions require Android Notification access. LARP RPC checks enabled players only"
            + " when you check playback or share. The optional legacy Wavelet fallback checks"
            + " Android’s active notifications for Wavelet’s playback controls and reads only that"
            + " player’s title, artist and playback state. It saves no history. Discord can receive"
            + " the title, artist, timing and public links to the song and cover. Even private"
            + " sessions or podcasts can appear. Disconnect each player in Settings and revoke"
            + " access in Android settings.");
    space(sheet, 17);
    title(sheet, "Roblox");
    space(sheet, 6);
    body(
        sheet,
        "Connecting keeps a Roblox web session on this device. While sharing Roblox, LARP RPC"
            + " checks the linked account’s current game. Game search sends your query to Roblox."
            + " Disconnect to clear the web session. Your Roblox username and private server"
            + " details stay off Discord.");
    space(sheet, 17);
    title(sheet, "On your profile");
    space(sheet, 6);
    body(
        sheet,
        "Discord receives the chosen app name, activity type, line and optional start time, artwork"
            + " URL and public links. Get LARP RPC opens GitHub. Wavelet songs also have a Get"
            + " Wavelet button. Discord loads artwork from Spotify, GitHub, jsDelivr or Roblox and"
            + " controls who can see your activity.");
    space(sheet, 17);
    body(
        sheet,
        "Leaving an app clears its activity. Music can continue in the background. Locking clears"
            + " activity unless you enabled music while locked. Use Stop sharing or swipe away LARP"
            + " RPC to end your session. Android may take a moment to report a switch.");
    space(sheet, 19);
    append(sheet, secondary("Manage Usage Access", "smartphone", this::showUsage));
  }

  private void trouble() {
    panel("Troubleshooting");
    helpBox(
        sheet,
        "discord",
        "Use an updated, signed-in Discord Android app on this device. Enable activity sharing in"
            + " Discord’s Activity Privacy settings.",
        VIOLET);
    space(sheet, 13);
    body(
        sheet,
        "Check your Application ID in the Developer Portal. Check Social SDK setup there if"
            + " Discord rejects it. The Android service interface can change with Discord"
            + " updates.");
    space(sheet, 13);
    body(
        sheet,
        "Use the timer on Home for a one-minute test. Sent means Discord acknowledged the request."
            + " Ask a friend to check your profile. Discord may use your registered application"
            + " name or show another ongoing activity. Only other people can see your activity"
            + " buttons.");
    space(sheet, 13);
    body(
        sheet,
        "If Discord still shows an old Roblox caption, stay in the game and expand the LARP RPC"
            + " notification. Tap Resend as text to send the title and credit together without"
            + " images or the activity button.");
    space(sheet, 13);
    body(
        sheet,
        "Tap a preview icon with sparkles to see its GIF in your browser. Discord’s animation"
            + " settings can keep it still.");
    space(sheet, 13);
    body(
        sheet,
        "If automatic sharing stops, check Usage Access and battery restrictions. Some devices"
            + " limit background services. Use a single full-screen app for reliable detection.");
    space(sheet, 20);
    append(sheet, secondary("Android app settings", "settings", () -> appSettings(false)));
  }

  private void credits() {
    panel("LARP RPC " + updates.version());
    body(
        sheet,
        "An independent Android tool. LARP RPC is unaffiliated with Discord, TikTok and the apps"
            + " shown. The local Android service interface uses MIT-licensed definitions from"
            + " antisocialcord-kt.");
    space(sheet, 14);
    for (String file :
        new String[] {"larp-rpc", "antisocialcord", "marks", "dm-sans", "space-grotesk", "lucide"})
      item(
          sheet,
          "book-open",
          file.equals("larp-rpc") ? "LARP RPC personal use license" : file,
          null,
          () -> {
            panel(file.equals("larp-rpc") ? "Personal use license" : file);
            try (BufferedReader br =
                new BufferedReader(
                    new InputStreamReader(getAssets().open("licenses/" + file + ".txt")))) {
              StringBuilder b = new StringBuilder();
              String s;
              while ((s = br.readLine()) != null) b.append(s).append('\n');
              body(sheet, b.toString());
            } catch (IOException ex) {
              body(sheet, "The license could not be opened.");
            }
          });
  }

  private void reset() {
    panel("Reset settings?");
    body(
        sheet,
        "This stops sharing and removes the Roblox session, Application ID, profile links, edits"
            + " and app selections from this device. Android permissions stay unchanged.");
    space(sheet, 20);
    append(
        sheet,
        button(
            "Reset everything",
            "trash-2",
            0xff45272d,
            RED,
            () -> {
              if (current.running) stopSharing();
              RobloxWeb.erase();
              prefs.edit().clear().apply();
              selected = "tiktok";
              go(0);
            }));
  }

  void setup() {
    panel("Connect Discord");
    label(sheet, "Application ID");
    EditText field = field("Paste your Application ID", prefs.getString("appId", ""), 32);
    field.setInputType(InputType.TYPE_CLASS_NUMBER);
    append(sheet, field);
    space(sheet, 10);
    body(
        sheet,
        "In the Developer Portal, pick or create an app. Copy its ID from General Information.");
    TextView portal = append(sheet, text("Open Developer Portal  ↗", 14, 600, VIOLET));
    pad(portal, 0, 10);
    tap(portal, () -> openLink("https://discord.com/developers/applications"));
    if (!Discord.available(this)) {
      space(sheet, 6);
      helpBox(sheet, "discord", "Install or update Discord, then sign in on this phone.", VIOLET);
      space(sheet, 10);
      append(
          sheet,
          secondary(
              "Get Discord",
              "external-link",
              () -> openLink("https://play.google.com/store/apps/details?id=com.discord")));
    }
    space(sheet, 14);
    if (current.running) {
      field.setEnabled(false);
      append(
          sheet,
          button(
              "Stop sharing to edit",
              "square",
              0xff45272d,
              RED,
              () -> {
                stopSharing();
                dismiss();
              }));
    } else {
      LinearLayout save =
          append(
              sheet,
              primary(
                  "Save Application ID",
                  "check",
                  () -> {
                    String input = field.getText().toString().trim();
                    if (appId(input) == 0) {
                      field.setError("Use a valid 17–19 digit Application ID");
                      return;
                    }
                    prefs.edit().putString("appId", input).apply();
                    current = new State(false, "Offline", "", null, 0);
                    dismiss();
                    draw(false);
                    toast("Application ID saved");
                  }));
      field.setOnEditorActionListener(
          (view, action, key) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            save.performClick();
            return true;
          });
      if (id(prefs) > 0) {
        space(sheet, 10);
        append(sheet, secondary("Run a timed test", "timer", () -> timed(selectedApp())));
        item(
            sheet,
            "unlink",
            "Forget saved ID",
            null,
            () -> {
              panel("Forget Application ID?");
              body(
                  sheet,
                  "Your apps and captions will stay on this phone. Enter an ID again before"
                      + " sharing.");
              space(sheet, 16);
              append(
                  sheet,
                  button(
                      "Forget ID",
                      "unlink",
                      0xff45272d,
                      RED,
                      () -> {
                        prefs.edit().remove("appId").apply();
                        current = new State(false, "Offline", "", null, 0);
                        dismiss();
                        draw(false);
                      }));
            });
      }
    }
    space(sheet, 8);
    item(sheet, "circle-help", "Connection help", null, this::trouble);
  }

  private boolean canShare() {
    if (current.running) {
      toast("Stop the current activity first.");
      return false;
    }
    if (id(prefs) == 0 || !Discord.available(this)) {
      setup();
      return false;
    }
    return true;
  }

  void startAuto() {
    if (!canShare()) return;
    ArrayList<String> names = new ArrayList<>();
    for (Entry e : library(this).entries.values()) if (enabled(prefs, e)) names.add(e.name);
    if (names.isEmpty()) {
      go(1);
      toast("Turn on at least one app to get started.");
      return;
    }
    panel("Automatic sharing");
    String picks = TextUtils.join(", ", names);
    helpBox(sheet, "radio", "Sharing " + picks + ".", LIME);
    space(sheet, 16);
    body(
        sheet,
        "Usage Access detects the app on screen. Only enabled apps appear on Discord. No history is"
            + " saved.");
    space(sheet, 14);
    ArrayList<String> music = new ArrayList<>(), locked = new ArrayList<>();
    for (MusicApp source : MusicApp.values()) {
      if (!SpotifyAccess.enabled(prefs, source)) continue;
      music.add(source.title);
      if (prefs.getBoolean(source.locked, false)) locked.add(source.title);
    }
    if (!music.isEmpty()) {
      body(
          sheet,
          "Playback from "
              + TextUtils.join(" or ", music)
              + " takes priority while playing, even in the background. Pause to return to other"
              + " apps. "
              + (locked.isEmpty()
                  ? "Lock your phone to clear your activity."
                  : "Music stays visible while locked for "
                      + TextUtils.join(" and ", locked)
                      + "."));
      if (!SpotifyAccess.allowed(this)
          && (music.contains("Spotify") || !WaveletLink.supported(this))) {
        MusicPanel restore = music.contains("Spotify") ? spotify : wavelet;
        item(
            sheet,
            "headphones",
            "Restore " + restore.app.title + " access",
            "Song sharing is unavailable",
            restore::open);
      }
    } else body(sheet, "Lock your phone or leave the app to clear your activity.");
    space(sheet, 20);
    if (usageGranted(this))
      append(sheet, primary("Start sharing", "radio", () -> permissionThenStart(null, 0)));
    else {
      body(sheet, "Choose LARP RPC in Android settings, allow usage access, then come back.");
      space(sheet, 12);
      append(
          sheet,
          primary(
              "Allow Usage Access",
              "smartphone",
              () -> {
                returnToSetup = true;
                showUsage();
              }));
    }
    space(sheet, 10);
    append(
        sheet,
        secondary(
            "Review apps",
            "layout-grid",
            () -> {
              go(1);
            }));
  }

  private String pendingPin;
  private int duration;
  private boolean awaitingNotification;

  private void permissionThenStart(Entry e, int sec) {
    permissionThenStart(e, sec, null);
  }

  void startMusic(MusicApp app) {
    if (!canShare()) return;
    if (!WaveletLink.available(this, app) || !SpotifyAccess.enabled(prefs, app)) {
      musicPanel(app.id).open();
      return;
    }
    select(library(this).entries.get(app.id));
    permissionThenStart(null, 0, null, app);
  }

  void playRoblox(Roblox.Game game) {
    if (!canShare()) return;
    if (!usageGranted(this)) {
      waitingGame = game;
      showUsage();
      return;
    }
    select(library(this).entries.get("roblox"));
    permissionThenStart(null, 0, game);
  }

  private void permissionThenStart(Entry e, int sec, Roblox.Game game) {
    permissionThenStart(e, sec, game, null);
  }

  private void permissionThenStart(Entry e, int sec, Roblox.Game game, MusicApp music) {
    pendingMusic = music;
    pendingGame = game;
    pendingPin = e == null ? null : e.id;
    duration = sec;
    go(0);
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        && !prefs.getBoolean("noticeAsked", false)) {
      prefs.edit().putBoolean("noticeAsked", true).apply();
      awaitingNotification = true;
      requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 91);
    } else begin();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] p, int[] results) {
    super.onRequestPermissionsResult(code, p, results);
    if (code == 91 && awaitingNotification) {
      awaitingNotification = false;
      begin();
    }
  }

  private void begin() {
    if (!canShare()) return;
    Intent run = new Intent(this, PresenceService.class).setAction(RUN);
    Roblox.Game game = pendingGame;
    pendingGame = null;
    MusicApp music = pendingMusic;
    pendingMusic = null;
    if (music != null) {
      if (!WaveletLink.available(this, music) || !SpotifyAccess.enabled(prefs, music)) {
        musicPanel(music.id).open();
        return;
      }
      run.putExtra(PLAYER_ONLY, music.id);
    } else if (game != null) {
      if (!usageGranted(this)) {
        roblox.select(game);
        return;
      }
      run.putExtra(ONE_GAME, game.place)
          .putExtra("universe", game.universe)
          .putExtra("title", game.title)
          .putExtra("art", game.icon);
    } else if (pendingPin != null) run.putExtra("pin", pendingPin).putExtra("seconds", duration);
    else if (!usageGranted(this)) {
      startAuto();
      return;
    }
    try {
      startForegroundService(run);
      if (game != null) {
        try {
          startActivity(
              new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(game.launch()))
                  .setPackage(Roblox.APP));
        } catch (RuntimeException missing) {
          stopSharing();
          toast("Install or update Roblox to launch this game.");
        }
      }
    } catch (RuntimeException exc) {
      toast("Android prevented the service from starting.");
    }
  }

  void stopSharing() {
    stopService(new Intent(this, PresenceService.class));
    main.postDelayed(
        () -> {
          if (visible) draw(false);
        },
        125);
  }

  private void showUsage() {
    dismiss();
    try {
      startActivity(
          new Intent(
              Settings.ACTION_USAGE_ACCESS_SETTINGS,
              android.net.Uri.parse("package:" + getPackageName())));
    } catch (Exception ex) {
      try {
        startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
      } catch (Exception e) {
        returnToSetup = false;
        waitingGame = null;
        toast("Find Usage Access under Special app access in Android settings.");
      }
    }
  }

  private void appSettings(boolean notifications) {
    try {
      if (notifications)
        startActivity(
            new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
      else
        startActivity(
            new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + getPackageName())));
    } catch (Exception e) {
      toast("Open Android settings and select LARP RPC.");
    }
  }
}
