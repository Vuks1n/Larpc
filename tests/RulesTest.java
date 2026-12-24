package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import java.io.*;
import java.util.*;
import org.json.*;

public final class RulesTest {
  static int checks;

  static void expect(boolean v, String msg) {
    checks++;
    if (!v) throw new AssertionError(msg);
  }

  private static void onlyProjectButton(JSONObject activity) throws JSONException {
    JSONArray buttons = activity.getJSONArray("buttons");
    expect(buttons.length() == 1, "one activity button");
    JSONObject get = buttons.getJSONObject(0);
    expect("Get LARP RPC".equals(get.getString("label")), "one project label");
    expect("https://github.com/Vuks1n/Larpc".equals(get.getString("url")), "project destination");
    expect(get.length() == 2, "only label and URL");
  }

  public static void main(String[] args) throws Exception {
    expect(ReleaseInfo.newer("v1.4.1", "1.4.0"), "offer single-button update");
    expect(ReleaseInfo.newer("v1.4.2", "1.4.1"), "offer Wavelet fix");
    expect(ReleaseInfo.newer("v1.10.0", "1.9.9"), "compare numeric versions");
    expect(!ReleaseInfo.newer("v1.4.0", "1.4.0"), "ignore current");
    expect(!ReleaseInfo.newer("1.3.8", "v1.4.0"), "ignore downgrade");
    expect(ReleaseInfo.newer("v2.0.0", "1.99.99"), "major release");
    expect(
        ReleaseInfo.due(500L, 0, ReleaseInfo.DAY) && ReleaseInfo.due(100, 300, ReleaseInfo.DAY),
        "first check and clock rollback");
    expect(
        !ReleaseInfo.due(500, 400, ReleaseInfo.DAY)
            && ReleaseInfo.due(ReleaseInfo.DAY + 400, 400, ReleaseInfo.DAY),
        "daily limit");
    expect(
        ReleaseInfo.API.equals("https://api.github.com/repos/Vuks1n/Larpc/releases/latest"),
        "GitHub API");
    String download = PROJECT_URL + "/releases/download/v1.5.0/LARP-RPC.apk";
    JSONObject asset =
        new JSONObject()
            .put("name", "LARP-RPC.apk")
            .put("browser_download_url", download)
            .put("size", 10000)
            .put("state", "uploaded");
    JSONObject release =
        new JSONObject()
            .put("draft", false)
            .put("prerelease", false)
            .put("tag_name", "v1.5.0")
            .put("assets", new JSONArray().put(asset));
    ReleaseInfo info = ReleaseInfo.parse(release.toString());
    expect(
        info.apk.equals(download)
            && info.version.equals("1.5.0")
            && info.page.equals(PROJECT_URL + "/releases/tag/v1.5.0"),
        "official APK and notes");
    for (String invalid :
        new String[] {
          "v1.5.0-beta", "v1", "v1.5.0/../../other", "v99999999999.0.0", "latest", "v01.5.0"
        }) {
      boolean denied = false;
      try {
        ReleaseInfo.parse(release.put("tag_name", invalid).toString());
      } catch (IllegalArgumentException ex) {
        denied = true;
      }
      expect(denied, "reject invalid tag " + invalid);
    }
    release.put("tag_name", "v1.5.0");
    for (String flag : new String[] {"draft", "prerelease"}) {
      boolean denied = false;
      try {
        ReleaseInfo.parse(release.put(flag, true).toString());
      } catch (IOException ex) {
        denied = true;
      }
      expect(denied, "reject " + flag);
      release.put(flag, false);
    }
    for (String invalid :
        new String[] {
          "http://github.com/Vuks1n/Larpc/releases/download/v1.5.0/LARP-RPC.apk",
          download + "?token=bad",
          download.replace("github.com", "github.com.invalid"),
          download.replace("Vuks1n", "someone"),
          download.replace("1.5.0", "1.4.0")
        }) {
      boolean denied = false;
      asset.put("browser_download_url", invalid);
      try {
        ReleaseInfo.parse(release.toString());
      } catch (IOException e) {
        denied = true;
      }
      expect(denied, "reject unexpected download");
    }
    asset.put("browser_download_url", download);
    asset.put("name", "Source.zip");
    expect(ReleaseInfo.parse(release.toString()).apk.isEmpty(), "source is not an update");
    String path = "app/src/main/assets/";
    Library lib =
        new Library(
            new FileInputStream(path + "presets.txt"), new FileInputStream(path + "art.txt"));
    expect(lib.entries.size() == 54, "preset count");
    int count = 0, names = 0, art = 0, gif = 0;
    for (Entry e : lib.entries.values()) {
      expect(e.lines.length >= 4, "variation " + e.id);
      expect(e.name.length() > 1 && !e.name.contains("|"), "name");
      expect(!verb(e.type).isEmpty(), "verb");
      if (e.art) art++;
      if (e.animation != null) {
        gif++;
        expect(
            e.art
                && e.animation.matches(
                    "https://cdn[.]jsdelivr[.]net/gh/[a-zA-Z0-9_/-]+@[0-9a-f]{40}/[a-zA-Z0-9_/-]+[.]gif"),
            "pinned animation for " + e.id);
      }
      for (String p : e.packages) {
        names++;
        expect(lib.byPackage.get(p) == e, "pkg collision " + p);
      }
      for (String line : e.lines) {
        count++;
        expect(line.length() > 2 && line.length() < 121, "line " + e.name);
        Presence act = new Presence(e, e.type, line, "", 1712345678000L, true);
        JSONObject payload = new JSONObject(frame(77, "ok", act, false));
        expect(payload.getString("cmd").equals("SET_ACTIVITY"), "command");
        JSONObject obj = payload.getJSONObject("args").getJSONObject("activity");
        expect(line.equals(obj.getString("details")), "data");
        expect(obj.getJSONObject("timestamps").getLong("start") == 1712345678000L, "timestamp");
        expect(
            !obj.has("state_url") && obj.getString("state").equals("via LARP RPC"),
            "credit without profile");
        onlyProjectButton(obj);
        JSONArray buttons = obj.getJSONArray("buttons");
        expect(!obj.has("details_url"), "no automatic store or preset links");
        if (e.art) {
          expect(
              e.name.equals(obj.getJSONObject("assets").getString("large_text")),
              "plain app icon label");
          String url = obj.getJSONObject("assets").getString("large_image");
          expect(
              e.animation == null ? url.endsWith("/" + e.id + ".png") : e.animation.equals(url),
              "animated artwork");
          JSONObject still = act.still().json(false);
          expect(
              still.getJSONObject("assets").getString("large_image").endsWith("/" + e.id + ".png"),
              "still fallback");
          expect(
              still.getJSONArray("buttons").toString().equals(buttons.toString()),
              "retain buttons");
        }
        expect(obj.has("assets") == e.art, "art");
      }
    }
    expect(gif == 7, "GIF count");
    expect(
        new JSONObject(frame(77, "off", null, false)).getJSONObject("args").isNull("activity"),
        "clear");
    expect(appId("1234567890123456789") == 1234567890123456789L, "snowflake");
    for (String invalid :
        new String[] {
          "",
          "1",
          "-123456789012345678",
          "abcd.1234567891011121314",
          "9999999999999999999",
          "0123456789012345678"
        }) expect(appId(invalid) == 0, "Id validation");
    expect("hi".equals(clean("hix", 2)) && "ab".equals(clean("ab😎x", 3)), "Unicode");
    String id = "tiktok";
    expect(handle(id, "@cat.99").equals("cat.99"), "handle");
    expect(handle(id, "https://www.tiktok.com/@cat_1?source=foo").equals("cat_1"), "TikTok URL");
    expect(handle("instagram", "https://instagram.com/alice.abc/").equals("alice.abc"), "IG URL");
    for (String bad :
        new String[] {
          "https://tiktok.com.evil.net/@abc",
          "bad:name",
          "a/b",
          "a@b",
          "..",
          "https://www.tiktok.com/@a_b/video/44",
          "blah blah",
          "http://test.com",
          "x."
        }) expect(handle(id, bad) == null, "bad link");
    expect(handle("youtube", "").equals(""), "unlink");
    Entry t = lib.entries.get(id);
    Presence p = new Presence(t, 3, "Fun \"line\" 💫", "abc_23", 0, false);
    JSONObject rich = p.json(false);
    expect(
        "A second line"
            .equals(
                new Presence(t, 3, "First line", "", 0, false, "A second line")
                    .json(false)
                    .getString("state")),
        "extra status");
    expect(rich.getString("state_url").equals("https://www.tiktok.com/@abc_23"), "profile");
    onlyProjectButton(rich);
    expect(p.stateUrl().equals(rich.getString("state_url")), "profile stays in linked handle");
    expect(!rich.has("assets") && !rich.has("timestamps"), "off switches");
    expect(p.json(true).getInt("type") == 0 && !p.json(true).has("buttons"), "basic fallback");
    lib.installed(t.packages[0], "TikTok", false);
    lib.installed("org.example.game", "Tiny Game", true);
    expect(lib.byPackage.get("org.example.game").game, "device game");
    expect(t.installed && lib.entries.size() == 55, "native lookup");
    lib.installed("private.example.app", "A pretty long 😺 name & ? + 测试", false);
    Entry custom = lib.byPackage.get("private.example.app");
    Presence added = new Presence(custom, 0, "Test", "", 0, true);
    onlyProjectButton(added.json(false));
    expect(added.json(false).getString("name").equals(custom.name), "Unicode app label");
    expect(
        !added.json(false).toString().contains("private.example")
            && !added.json(false).has("assets")
            && !added.json(false).toString().contains("play.google.com"),
        "custom package not transmitted");
    expect(!new Presence(t, 3, "Line", "", 0, false).animated, "artwork off also disables GIF");
    expect(new Presence(t, 3, "Line", "", 0, true).stateUrl().isEmpty(), "no missing profile link");
    expect(Roblox.place("2753915549") == 2753915549L, "long numeric ID");
    expect(
        Roblox.place(
                "https://www.roblox.com/games/2753915549/Blox-Fruits?privateServerLinkCode=discard")
            == 2753915549L,
        "strip query");
    expect(Roblox.place("https://roblox.com/en-us/games/2753915549") == 2753915549L, "localized");
    expect(Roblox.searchable("Blox Fruits"), "search");
    for (String invalid :
        new String[] {
          "https://www.roblox.com.evil.com/games/123",
          "https://www.roblox.com/share?code=private",
          "https://fake.com",
          "0",
          "999999999999999999999999",
          "x",
          "ro.blox.com/code"
        }) expect(!Roblox.searchable(invalid), "invalid link " + invalid);
    expect(
        Roblox.allowedPage(Roblox.HOME, true) && Roblox.allowedPage(Roblox.LOGIN, false),
        "official page");
    for (String url :
        new String[] {
          null,
          "http://www.roblox.com/home",
          "https://www.roblox.com.evil.example/home",
          "https://x@www.roblox.com/home",
          Roblox.LOGIN,
          "https://www.roblox.com:8888/home",
          "https://www.roblox.com/other/home",
          "file:///x.png"
        }) expect(!Roblox.allowedPage(url, true), "trusted page " + url);
    expect(Roblox.art("https://tr.rbxcdn.com.evil.example/server").isEmpty(), "image host");
    JSONObject safe =
        new JSONObject()
            .put("id", 42L)
            .put("name", "TestUser")
            .put("subject", 42L)
            .put("status", "game")
            .put("place", 2753915549L)
            .put("universe", 994732206L);
    Roblox.Snapshot snapshot = new Roblox.Snapshot(safe);
    expect(snapshot.playing(42) && !snapshot.playing(4), "only signed in user");
    expect(!new Roblox.Snapshot(safe.put("subject", 1)).playing(42), "mismatched result");
    expect(
        !new Roblox.Snapshot(safe.put("subject", 42).put("status", "idle")).playing(42), "no game");
    Roblox.Game game =
        new Roblox.Game(
            994732206L,
            2753915549L,
            "Blox Fruits",
            "Gamer Robot Inc",
            "https://tr.rbxcdn.com/180DAY-abc123/512/512/Image/Png/noFilter");
    expect(
        snapshot.matches(game)
            && game.launch().equals("roblox://experiences/start?placeId=2753915549"),
        "official launch");
    Entry music = lib.entries.get("spotify");
    Song nowPlaying =
        new Song(
            "Sample title",
            "Sample artist",
            "spotify:track:0123456789ABCDEFGHIJKL",
            1712345678000L,
            188000);
    Presence musicAct = Presence.listening(music, nowPlaying, true, true);
    JSONObject song = musicAct.json(false);
    expect(
        song.getInt("type") == 2 && "Spotify".equals(song.getString("name")),
        "listening to Spotify");
    expect(
        song.getString("details").equals("Sample title")
            && song.getString("state").contains("Sample artist"),
        "song and artist");
    expect(song.getString("state").contains("via LARP RPC"), "music credit");
    expect(song.getJSONObject("timestamps").getLong("end") == 1712345866000L, "song end");
    expect(
        song.getString("details_url")
            .equals("https://open.spotify.com/track/0123456789ABCDEFGHIJKL"),
        "track link");
    onlyProjectButton(song);
    expect(musicAct.detailsUrl().equals(song.getString("details_url")), "song link in title");
    expect(
        song.getJSONObject("assets").getString("large_image").endsWith("spotify.png"),
        "spotify artwork");
    expect(
        musicAct.json(true).getInt("type") == 2
            && musicAct.json(true).getString("details").equals("Sample title")
            && !musicAct.json(true).has("buttons"),
        "music fallback");
    expect(
        !Presence.listening(music, nowPlaying, false, false).json(false).has("timestamps"),
        "hide song progress");
    for (String trackId :
        new String[] {
          null,
          "spotify:local:Secret",
          "spotify:episode:0123456789ABCDEFGHIJKL",
          "content://private/somefile",
          "https://open.spotify.com.evil.example/track/0123456789ABCDEFGHIJKL",
          "spotify:track:abc"
        }) expect(Song.publicTrack(trackId).isEmpty(), "deny private or malformed music IDs");
    expect(
        nowPlaying.samePlayback(
            new Song(
                "Sample title", "Sample artist", nowPlaying.link, nowPlaying.start + 300, 188000),
            true),
        "drift");
    expect(
        !nowPlaying.samePlayback(
            new Song(
                "Sample title", "Sample artist", nowPlaying.link, nowPlaying.start + 8000, 188000),
            true),
        "seek");
    expect(
        !nowPlaying.samePlayback(
            new Song("New title", "Sample artist", nowPlaying.link, nowPlaying.start, 188000),
            false),
        "skip without timer");
    Entry wavelet = lib.byPackage.get("dev.wavelet.app");
    expect(wavelet != null && wavelet.id.equals("wavelet"), "Wavelet package");
    expect(
        wavelet == lib.byPackage.get("dev.wavelet.player"),
        "Wavelet stable and older editions share a preset");
    expect(wavelet.packages[0].equals("dev.wavelet.player"), "Open stable player first");
    Song waveTrack =
        new Song(MusicApp.WAVELET, "Wavelet title", "Artist", "", 1712345678000L, 201000);
    JSONObject wave = Presence.listening(wavelet, waveTrack, true, true).json(false);
    onlyProjectButton(new Presence(wavelet, 2, "Just browsing", "", 0, true).json(false));
    JSONArray waveButtons = wave.getJSONArray("buttons");
    expect(waveButtons.length() == 2, "two buttons only for Wavelet playback");
    expect(
        GET_LABEL.equals(waveButtons.getJSONObject(0).getString("label"))
            && PROJECT_URL.equals(waveButtons.getJSONObject(0).getString("url")),
        "retain LARP RPC");
    expect(
        "Get Wavelet".equals(waveButtons.getJSONObject(1).getString("label"))
            && "https://github.com/Vuks1n/wavelet/releases/latest"
                .equals(waveButtons.getJSONObject(1).getString("url")),
        "stable Wavelet download");
    expect(
        wave.getInt("type") == 2 && wave.getString("name").equals("Wavelet"),
        "listening to Wavelet");
    expect(
        wave.getString("details").equals("Wavelet title")
            && wave.getString("state").contains("Artist"),
        "Wavelet metadata");
    expect(!wave.has("details_url"), "no invented Wavelet track link");
    expect(
        wave.getJSONObject("assets").getString("large_image").endsWith("/icons/wavelet.png"),
        "Wavelet icon");
    String imageId = "ab67616d0000b2730123456789abcdef01234567";
    Song covered =
        new Song(MusicApp.WAVELET, "Wavelet title", "Artist", "", waveTrack.start, 201000, imageId);
    expect(
        !waveTrack.samePlayback(covered, false), "late cover triggers an update without a timer");
    expect(
        waveTrack.samePlayback(covered.withoutCover(), true),
        "fall back without changing playback");
    Presence illustrated = Presence.listening(wavelet, covered, true, true);
    JSONObject coverActivity = illustrated.json(false);
    JSONObject coverAssets = coverActivity.getJSONObject("assets");
    expect(
        coverAssets.getString("large_image").equals("https://i.scdn.co/image/" + imageId),
        "album cover");
    expect(coverAssets.getString("small_image").endsWith("/icons/wavelet.png"), "badge");
    expect(
        coverAssets.getString("large_text").equals(covered.title)
            && coverAssets.getString("small_text").equals("Wavelet"),
        "art descriptions");
    expect(
        illustrated.still().json(false).toString().equals(wave.toString()),
        "keep buttons and timer after fallback");
    JSONObject artOff = Presence.listening(wavelet, covered, true, false).json(false);
    expect(
        !artOff.has("assets") && artOff.getJSONArray("buttons").length() == 2,
        "cover privacy setting");
    expect(
        !illustrated.json(true).has("buttons") && !illustrated.json(true).has("assets"),
        "text only");
    for (String invalid :
        new String[] {
          null,
          "content://album",
          "file:///private",
          "https://example.com/image/" + imageId,
          imageId + "?",
          imageId.substring(1),
          imageId.replace("6", "z")
        }) {
      expect(
          new Song(MusicApp.WAVELET, "Sample", "Artist", "", 0, 0, invalid).cover.isEmpty(),
          "ignore invalid ID");
    }
    expect(
        !waveTrack.samePlayback(
            new Song("Wavelet title", "Artist", "", 1712345678000L, 201000), true),
        "player change on same song");
    Entry rb = lib.entries.get("roblox");
    Presence play = new Presence(rb, 3, "A custom line", "", 1712345678000L, true).playing(game);
    JSONObject live = play.json(false);
    expect(
        live.getString("name").equals("Blox Fruits")
            && live.getString("details").equals("Roblox via LARP RPC")
            && live.getInt("type") == 0,
        "Roblox title");
    expect(
        live.getString("state").equals("A custom line") && !live.has("status_display_type"),
        "caption preserved");
    onlyProjectButton(live);
    onlyProjectButton(play.still().json(false));
    expect(live.getString("details_url").equals(game.url()), "public game link in details");
    expect(
        live.getJSONObject("assets").getString("small_text").equals("Roblox"),
        "no duplicate game credit in icon");
    expect(
        live.getJSONObject("assets").getString("large_image").equals(game.icon)
            && live.getJSONObject("assets").getString("small_image").endsWith("roblox.png"),
        "cover and logo");
    expect(
        play.still()
            .json(false)
            .getJSONObject("assets")
            .getString("large_image")
            .endsWith("roblox.png"),
        "cover retry");
    expect(
        play.json(true).getString("details").equals("Playing Blox Fruits via LARP RPC")
            && play.json(true).getString("state").equals("A custom line")
            && !play.json(true).has("buttons"),
        "game text fallback");
    expect(
        !new Presence(rb, 0, "Caption", "", 0, false).playing(game).json(false).has("assets"),
        "art off");
    expect(!p.playing(game).json(false).toString().contains("Blox Fruits"), "other app untouched");
    expect(
        new Presence(rb, 0, "Caption", "", 0, true, "Override")
            .playing(game)
            .json(false)
            .getString("state")
            .equals("Override"),
        "second line");
    Presence standard = new Presence(rb, 0, rb.lines[0], "", 100L, true).playing(game);
    JSONObject titled = standard.json(false);
    expect(
        !titled.has("state") && !titled.toString().contains(rb.lines[0]),
        "no lobby joke when game is known");
    expect(
        standard.still().json(false).getString("details").equals("Roblox via LARP RPC"),
        "credit after cover retry");
    expect(
        standard.still().json(false).getString("name").equals(game.title),
        "preserve title on icon fallback");
    Roblox.Game longest = new Roblox.Game(1L, 2L, "X".repeat(102), "", "");
    expect(
        standard.playing(longest).json(true).getString("details").length() <= 128,
        "text mode character limit");
    expect(
        !standard.json(true).has("assets")
            && !standard.json(true).has("buttons")
            && "Roblox".equals(standard.json(true).getString("name")),
        "classic text only");
    JSONObject result =
        new JSONObject().put("name", "Game").put("universeId", 10).put("rootPlaceId", 12);
    JSONObject raw =
        new JSONObject()
            .put(
                "searchResults",
                new JSONArray()
                    .put(
                        new JSONObject()
                            .put("contentGroupType", "Game")
                            .put(
                                "contents",
                                new JSONArray()
                                    .put(result)
                                    .put(result)
                                    .put(new JSONObject())
                                    .put(
                                        new JSONObject(result.toString())
                                            .put("universeId", 11)
                                            .put("isSponsored", true)))));
    expect(Roblox.results(raw).size() == 1, "unique non-sponsored results");
    Focus f = new Focus();
    f.event(t.packages[0], true, 1000);
    expect(f.current(lib, true, 2050) == null, "debounce");
    expect(f.current(lib, true, 2700) == t, "allowed");
    f.event("phone.bank", true, 3000);
    expect(f.current(lib, true, 7100) == null, "unselected clears");
    f.event("org.example.game", true, 7500);
    f.event("phone.bank", false, 7700);
    expect(f.current(lib, true, 9000).game, "new focus wins");
    expect(
        f.current(lib, false, 9001) == null && f.current(lib, true, 11100) == null, "screen off");
    f.event("org.example.game", true, 13000);
    f.event("org.example.game", false, 16000);
    expect(f.current(lib, true, 17700) == null, "pause");
    System.out.println(
        checks
            + " assertions passed, 54 presets, "
            + names
            + " packages, "
            + count
            + " lines, "
            + art
            + " still icon URLs, "
            + gif
            + " animated icon URLs.");
  }
}
