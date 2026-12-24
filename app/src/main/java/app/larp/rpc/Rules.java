package app.larp.rpc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Shared policy, independent of the UI and the Android process lifecycle. */
final class Rules {
  static final String PROJECT_URL = "https://github.com/Vuks1n/Larpc";
  static final String GET_LABEL = "Get LARP RPC";
  static final String WAVELET_URL = "https://github.com/Vuks1n/wavelet/releases/latest";
  static final String WAVELET_LABEL = "Get Wavelet";
  static final String ICON_HOST = "https://cdn.jsdelivr.net/gh/";
  static final int[] TYPES = {0, 3, 2, 5};
  static final String[] VERBS = {"Playing", "Watching", "Listening to", "Competing in"};

  static String verb(int t) {
    for (int i = 0; i < TYPES.length; i++) if (TYPES[i] == t) return VERBS[i];
    return VERBS[0];
  }

  static long appId(String value) {
    if (value == null || !value.matches("[1-9][0-9]{16,18}")) return 0;
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  static String clean(String s, int max) {
    if (s == null) return "";
    String str =
        s.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}\\u202A-\\u202E\\u2066-\\u2069]", " ")
            .trim()
            .replaceAll(" +", " ");
    if (str.length() <= max) return str;
    int end = Character.isHighSurrogate(str.charAt(max - 1)) ? max - 1 : max;
    return str.substring(0, end).trim();
  }

  static final class Entry {
    final String id, name;
    final String[] packages, lines;
    final int type;
    boolean installed, game, art;
    String launchable, animation;

    Entry(String id, String name, int t, String[] pkgs, String[] lines) {
      this.id = id;
      this.name = name;
      this.type = t;
      packages = pkgs;
      this.lines = lines;
    }
  }

  static final class Library {
    final Map<String, Entry> entries = new LinkedHashMap<>();
    final Map<String, Entry> byPackage = new HashMap<>();

    void add(Entry e) {
      entries.put(e.id, e);
      for (String p : e.packages) byPackage.put(p, e);
    }

    Library(InputStream presets, InputStream art) throws IOException {
      try (BufferedReader br =
          new BufferedReader(new InputStreamReader(presets, StandardCharsets.UTF_8))) {
        String s;
        while ((s = br.readLine()) != null) {
          if (s.isEmpty()) continue;
          String[] a = s.split("\\|");
          Entry e =
              new Entry(
                  a[0],
                  a[2],
                  Integer.parseInt(a[1]),
                  a[3].split(","),
                  Arrays.copyOfRange(a, 4, a.length));
          e.game =
              (e.type == 0
                  && !Arrays.asList(
                          "discord",
                          "telegram",
                          "signal",
                          "whatsapp",
                          "duolingo",
                          "github",
                          "notion",
                          "capcut",
                          "steam")
                      .contains(e.id));
          add(e);
        }
      }
      try (BufferedReader br =
          new BufferedReader(new InputStreamReader(art, StandardCharsets.UTF_8))) {
        String s;
        while ((s = br.readLine()) != null) {
          String[] row = s.split("\\|", 2);
          Entry entry = entries.get(row[0]);
          if (entry == null) throw new IOException("Unknown artwork preset " + row[0]);
          entry.art = true;
          if (row.length == 2) entry.animation = ICON_HOST + row[1];
        }
      }
    }

    void installed(String pkg, String name, boolean game) {
      Entry e = byPackage.get(pkg);
      if (e == null) {
        e =
            new Entry(
                "pkg." + pkg,
                clean(name, 60),
                0,
                new String[] {pkg},
                game
                    ? new String[] {
                      "Just one more round",
                      "Climbing the ranks sideways",
                      "Treating casual mode like a final",
                      "Testing the respawn mechanic"
                    }
                    : new String[] {
                      "On a side quest",
                      "Open for very important reasons",
                      "Making screen time history",
                      "Locked in on my phone"
                    });
        e.game = game;
        add(e);
      }
      e.installed = true;
      e.launchable = pkg;
    }
  }

  static String profileBase(String id) {
    switch (id) {
      case "tiktok":
        return "https://www.tiktok.com/@";
      case "instagram":
        return "https://www.instagram.com/";
      case "youtube":
        return "https://www.youtube.com/@";
      case "twitch":
        return "https://www.twitch.tv/";
      case "x":
        return "https://x.com/";
      case "github":
        return "https://github.com/";
      case "snapchat":
        return "https://www.snapchat.com/add/";
      case "reddit":
        return "https://www.reddit.com/user/";
      case "pinterest":
        return "https://www.pinterest.com/";
      case "threads":
        return "https://www.threads.com/@";
      case "soundcloud":
        return "https://soundcloud.com/";
      case "bluesky":
        return "https://bsky.app/profile/";
      default:
        return "";
    }
  }

  static String handle(String id, String input) {
    String base = profileBase(id), s = input.trim();
    if (s.isEmpty()) return "";
    if (base.isEmpty()) return null;
    if (s.startsWith("https://")) {
      String shortBase = base.replace("www.", "");
      if (s.startsWith(base)) s = s.substring(base.length());
      else if (s.startsWith(shortBase)) s = s.substring(shortBase.length());
      else return null;
      s = s.split("[?#]", -1)[0].replaceFirst("/$", "");
    }
    s = s.replaceFirst("^@", "");
    String pat = "[a-zA-Z0-9_][a-zA-Z0-9_.-]{0,62}";
    if (id.equals("tiktok")) pat = "[a-zA-Z0-9_.]{2,24}";
    if (id.equals("instagram")) pat = "[a-zA-Z0-9_.]{1,30}";
    if (id.equals("x")) pat = "[a-zA-Z0-9_]{1,15}";
    if (s.endsWith(".") || s.contains("..") || !s.matches(pat)) return null;
    return s;
  }

  enum MusicApp {
    SPOTIFY("spotify", "Spotify"),
    WAVELET("wavelet", "Wavelet");
    final String id, title, sync, enabled, locked;

    MusicApp(String id, String title) {
      this.id = id;
      this.title = title;
      this.sync = id + ".sync";
      this.enabled = "on." + id;
      this.locked = id + ".locked";
    }

    static MusicApp of(String id) {
      for (MusicApp app : values()) if (app.id.equals(id)) return app;
      return null;
    }
  }

  /** Immutable, minimal snapshot of playback. No account data, local paths or cover files. */
  static final class Song {
    final MusicApp player;
    final String title, artist, link, cover;
    final long start, end;

    Song(String title, String artist, String id, long start, long duration) {
      this(MusicApp.SPOTIFY, title, artist, id, start, duration);
    }

    Song(MusicApp player, String title, String artist, String id, long start, long duration) {
      this(player, title, artist, id, start, duration, "");
    }

    Song(
        MusicApp player,
        String title,
        String artist,
        String id,
        long start,
        long duration,
        String coverId) {
      this.player = Objects.requireNonNull(player);
      this.title = clean(title, 120);
      this.artist = clean(artist, 100);
      this.link = publicTrack(id);
      this.cover =
          coverId != null && coverId.matches("[a-fA-F0-9]{40}")
              ? "https://i.scdn.co/image/" + coverId.toLowerCase(Locale.ROOT)
              : "";
      this.start = Math.max(0, start);
      end = this.start > 0 && duration > 0 && duration <= 86400000L ? this.start + duration : 0;
    }

    static String publicTrack(String value) {
      if (value == null) return "";
      java.util.regex.Matcher m =
          java.util.regex.Pattern.compile(
                  "(?:spotify:track:|https://open[.]spotify[.]com/track/)([a-zA-Z0-9]{22})(?:[?#].*)?")
              .matcher(value);
      return m.matches() ? "https://open.spotify.com/track/" + m.group(1) : "";
    }

    Song withoutCover() {
      return cover.isEmpty()
          ? this
          : new Song(player, title, artist, link, start, end > start ? end - start : 0);
    }

    boolean samePlayback(Song other, boolean timer) {
      return other != null
          && player == other.player
          && title.equals(other.title)
          && artist.equals(other.artist)
          && link.equals(other.link)
          && cover.equals(other.cover)
          && (!timer || (Math.abs(start - other.start) < 2800 && Math.abs(end - other.end) < 2800));
    }
  }

  static final class Presence {
    final Entry entry;
    final int type;
    final String caption, handle, extra;
    final long start;
    final boolean art, animated;
    final Roblox.Game game;
    final Song song;

    Presence(Entry e, int type, String line, String handle, long start, boolean showArt) {
      this(e, type, line, handle, start, showArt, "");
    }

    Presence(
        Entry e, int type, String line, String handle, long start, boolean showArt, String extra) {
      this(e, type, line, handle, start, showArt, extra, true);
    }

    Presence(
        Entry e,
        int type,
        String line,
        String handle,
        long start,
        boolean showArt,
        String extra,
        boolean animate) {
      this(e, type, line, handle, start, showArt, extra, animate, null, null);
    }

    private Presence(
        Entry e,
        int type,
        String line,
        String handle,
        long start,
        boolean showArt,
        String extra,
        boolean animate,
        Roblox.Game game,
        Song song) {
      this.game = game;
      this.song = song;
      this.extra = clean(extra, 80);
      this.entry = e;
      this.type = type;
      caption = clean(line, 120);
      this.start = start;
      this.handle = handle;
      art = showArt && e.art;
      animated = art && animate && e.animation != null;
    }

    Presence playing(Roblox.Game selected) {
      if (selected == null || !entry.id.equals("roblox")) return this;
      return new Presence(
          entry,
          0,
          selected.details(),
          "",
          start,
          art,
          extra.isEmpty() && !Arrays.asList(entry.lines).contains(caption) ? caption : extra,
          false,
          selected,
          null);
    }

    static Presence listening(Entry entry, Song song, boolean showTime, boolean showArt) {
      if (song == null || !song.player.id.equals(entry.id) || song.title.isEmpty())
        throw new IllegalArgumentException("Expected playback from the selected player");
      return new Presence(
          entry, 2, song.title, "", showTime ? song.start : 0, showArt, "", false, null, song);
    }

    String detailsUrl() {
      if (game != null) return game.url();
      return song == null ? "" : song.link;
    }

    String stateUrl() {
      String base = profileBase(entry.id);
      return handle.isEmpty() || base.isEmpty() ? "" : base + handle;
    }

    boolean waveletSong() {
      return song != null && song.player == MusicApp.WAVELET;
    }

    boolean hasCover() {
      return art && song != null && !song.cover.isEmpty();
    }

    Presence still() {
      return new Presence(
          entry,
          type,
          caption,
          handle,
          start,
          art,
          extra,
          false,
          game == null ? null : game.withIcon(""),
          song == null ? null : song.withoutCover());
    }

    String activityName(boolean basic) {
      if (game != null && !basic) return game.details();
      return entry.name.length() < 2 ? entry.name + " app" : entry.name;
    }

    // Text mode puts both fields on one line even if Discord overrides the
    // activity name or hides the secondary line. A title is at most 100 UTF-16 units.
    String details(boolean basic) {
      if (song != null) return caption.length() < 2 ? "♪ " + caption : caption;
      if (game != null)
        return basic ? "Playing " + game.title + " via LARP RPC" : "Roblox via LARP RPC";
      return basic ? activityName(true) : caption;
    }

    String state(boolean basic) {
      if (song != null)
        return song.artist.isEmpty() ? "via LARP RPC" : song.artist + "  ·  via LARP RPC";
      if (game != null) return extra;
      if (basic) return caption;
      if (!stateUrl().isEmpty()) return "@" + handle;
      return extra.isEmpty() ? "via LARP RPC" : extra;
    }

    JSONObject json(boolean basic) throws JSONException {
      JSONObject a =
          new JSONObject()
              .put("type", basic && song == null ? 0 : type)
              .put("name", activityName(basic))
              .put("details", details(basic));
      String second = state(basic);
      if (!second.isEmpty()) a.put("state", second);
      if (!basic) {
        String detailsLink = detailsUrl(), stateLink = stateUrl();
        if (!detailsLink.isEmpty()) a.put("details_url", detailsLink);
        if (!stateLink.isEmpty()) a.put("state_url", stateLink);
        JSONArray buttons =
            new JSONArray().put(new JSONObject().put("label", GET_LABEL).put("url", PROJECT_URL));
        if (waveletSong()) {
          buttons.put(new JSONObject().put("label", WAVELET_LABEL).put("url", WAVELET_URL));
        }
        a.put("buttons", buttons);
        if (art) {
          String icon =
              animated
                  ? entry.animation
                  : "wavelet".equals(entry.id)
                      ? "https://raw.githubusercontent.com/Vuks1n/Larpc/main/app/src/main/assets/icons/wavelet.png"
                      : ICON_HOST + "selfhst/icons@main/png/" + entry.id + ".png";
          JSONObject assets =
              new JSONObject().put("large_image", icon).put("large_text", entry.name);
          if (hasCover() || game != null && !game.icon.isEmpty()) {
            assets
                .put("large_image", song != null ? song.cover : game.icon)
                .put("large_text", song != null ? details(false) : game.details())
                .put("small_image", icon)
                .put("small_text", entry.name);
          }
          a.put("assets", assets);
        }
      }
      if (start > 0) {
        JSONObject time = new JSONObject().put("start", start);
        if (song != null && song.end > start) time.put("end", song.end);
        a.put("timestamps", time);
      }
      return a;
    }
  }

  static String frame(int pid, String nonce, Presence p, boolean basic) throws JSONException {
    JSONObject args =
        new JSONObject()
            .put("pid", pid)
            .put("activity", p == null ? JSONObject.NULL : p.json(basic));
    return new JSONObject()
        .put("cmd", "SET_ACTIVITY")
        .put("args", args)
        .put("nonce", nonce)
        .toString();
  }

  /** An allowlisted package must be continuously in front before it may be published. */
  static final class Focus {
    String pkg;
    long since;

    void event(String packageName, boolean enter, long when) {
      if (enter) {
        if (!Objects.equals(pkg, packageName)) {
          pkg = packageName;
          since = when;
        }
      } else if (Objects.equals(pkg, packageName)) reset();
    }

    Entry current(Library lib, boolean safe, long now) {
      if (!safe) {
        reset();
        return null;
      }
      if (pkg == null || now - since < 1200 || since <= 0) return null;
      return lib.byPackage.get(pkg);
    }

    void reset() {
      pkg = null;
      since = 0;
    }
  }
}
