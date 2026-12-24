package app.larp.rpc;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Public Roblox catalog. No account data, browser state or server IDs are sent to the catalog. */
final class Roblox {
  static final String APP = "com.roblox.client";
  static final String USER = "roblox.account", NAME = "roblox.name";
  static final String HOME = "https://www.roblox.com/home";
  static final String LOGIN = "https://www.roblox.com/login";
  static final String GAMES = "https://www.roblox.com/games/";
  private static final Pattern PLACE =
      Pattern.compile(
          "(?:https://(?:www[.])?roblox[.]com/(?:[a-z]{2}(?:-[a-z]{2})?/)?games/)?([1-9][0-9]{0,17})(?:/[^?#]*)?(?:[?#].*)?",
          Pattern.CASE_INSENSITIVE);

  static long place(String input) {
    Matcher m = PLACE.matcher(input.trim());
    return m.matches() ? Long.parseLong(m.group(1)) : 0;
  }

  static boolean allowedPage(String page, boolean home) {
    try {
      URI uri = URI.create(page);
      String host = uri.getHost();
      if (!"https".equals(uri.getScheme())
          || !"www.roblox.com".equals(host)
          || uri.getRawUserInfo() != null
          || uri.getPort() != -1) return false;
      return !home || uri.getRawPath().matches("(?i)/(?:[a-z]{2}(?:-[a-z]{2})?/)?home/?");
    } catch (RuntimeException invalid) {
      return false;
    }
  }

  static String art(String url) {
    return url != null
            && url.matches("https://(?:tr|tr[0-9]+|t[0-9]+)[.]rbxcdn[.]com/[A-Za-z0-9/_-]{8,220}")
        ? url
        : "";
  }

  static final class Game {
    final long universe, place;
    final String title, creator, icon;

    Game(long universe, long place, String name, String studio, String image) {
      this.universe = universe;
      this.place = place;
      title = Rules.clean(name, 100);
      creator = Rules.clean(studio, 60);
      icon = art(image);
      if (universe <= 0 || place <= 0 || title.isEmpty())
        throw new IllegalArgumentException("Invalid experience");
    }

    Game withIcon(String img) {
      return new Game(universe, place, title, creator, img);
    }

    String url() {
      return GAMES + place;
    }

    String launch() {
      return "roblox://experiences/start?placeId=" + place;
    }

    String details() {
      return title.length() < 2 ? "Playing " + title : title;
    }
  }

  /** Only the account identity and public experience IDs can cross from the web reader. */
  static final class Snapshot {
    final long user, universe, place;
    final String name, status;

    Snapshot(JSONObject obj) {
      user = obj.optLong("id", 0);
      name = Rules.clean(obj.optString("name", ""), 32);
      status = obj.optString("status", "");
      boolean visible = user > 0 && status.equals("game") && obj.optLong("subject") == user;
      universe = visible ? Math.max(0, obj.optLong("universe")) : 0;
      place = visible ? Math.max(0, obj.optLong("place")) : 0;
    }

    boolean valid() {
      return user > 0 && name.matches("[A-Za-z0-9_]{1,32}");
    }

    boolean playing(long expected) {
      return valid() && user == expected && (place > 0 || universe > 0);
    }

    boolean matches(Game game) {
      return game != null
          && (universe > 0 ? game.universe == universe : place > 0 && game.place == place);
    }
  }

  static final class Busy extends IOException {}

  private static JSONObject get(String path) throws Exception {
    HttpsURLConnection c = (HttpsURLConnection) new URL("https://" + path).openConnection();
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(5000);
    c.setReadTimeout(6500);
    c.setUseCaches(false);
    c.setRequestProperty("Accept", "application/json");
    c.setRequestProperty("User-Agent", "LARP-RPC/1.2 Android");
    try {
      int status = c.getResponseCode();
      if (status == 429) throw new Busy();
      if (status != 200) throw new IOException("Catalog request failed");
      try (InputStream in = c.getInputStream();
          ByteArrayOutputStream data = new ByteArrayOutputStream()) {
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) != -1) {
          if (Thread.currentThread().isInterrupted() || data.size() + n > 1000000)
            throw new IOException("Stopped");
          data.write(chunk, 0, n);
        }
        return new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8));
      }
    } finally {
      c.disconnect();
    }
  }

  static List<Game> results(JSONObject raw) {
    List<Game> out = new ArrayList<>();
    Set<Long> seen = new HashSet<>();
    JSONArray groups = raw.optJSONArray("searchResults");
    for (int i = 0; groups != null && i < groups.length() && out.size() < 10; i++) {
      JSONObject section = groups.optJSONObject(i);
      if (section == null || !"Game".equals(section.optString("contentGroupType"))) continue;
      JSONArray list = section.optJSONArray("contents");
      for (int j = 0; list != null && j < list.length() && out.size() < 10; j++) {
        JSONObject g = list.optJSONObject(j);
        if (g == null || g.optBoolean("isSponsored")) continue;
        long id = g.optLong("universeId"), p = g.optLong("rootPlaceId");
        String title = Rules.clean(g.optString("name", ""), 100);
        if (id <= 0 || p <= 0 || title.isEmpty() || !seen.add(id)) continue;
        out.add(new Game(id, p, title, g.optString("creatorName", ""), ""));
      }
    }
    return out;
  }

  static List<Game> search(String query) throws Exception {
    long p = place(query);
    if (p > 0) {
      Game g = resolve(0, p, false);
      return g == null ? Collections.emptyList() : Collections.singletonList(g);
    }
    if (!searchable(query)) throw new IllegalArgumentException("Enter a title or game link");
    return results(
        get(
            "apis.roblox.com/search-api/omni-search?searchQuery="
                + URLEncoder.encode(query, "UTF-8")
                + "&sessionId="
                + UUID.randomUUID()
                + "&pageType=all"));
  }

  static boolean searchable(String input) {
    String value = input.trim().toLowerCase(Locale.US);
    // Never submit an invite, private-server code or unrecognized URL as a title search.
    return place(input) > 0
        || (value.length() >= 2
            && value.length() <= 80
            && !value.matches("[0-9]+")
            && !value.contains("://")
            && !value.contains("roblox.com")
            && !value.contains("ro.blox")
            && !value.contains("code=")
            && !value.contains("linkcode=")
            && !value.startsWith("www."));
  }

  static Game resolve(long universe, long place, boolean includeArt) throws Exception {
    if (universe <= 0 && place > 0)
      universe =
          get("apis.roblox.com/universes/v1/places/" + place + "/universe").optLong("universeId");
    if (universe <= 0) return null;
    JSONArray games = get("games.roblox.com/v1/games?universeIds=" + universe).optJSONArray("data");
    JSONObject first = games == null ? null : games.optJSONObject(0);
    if (first == null || first.optLong("id") != universe || first.optLong("rootPlaceId") <= 0)
      return null;
    JSONObject creator = first.optJSONObject("creator");
    Game game =
        new Game(
            universe,
            first.getLong("rootPlaceId"),
            first.getString("name"),
            creator == null ? "" : creator.optString("name", ""),
            "");
    return includeArt ? illustrate(game) : game;
  }

  static byte[] cover(String url) {
    if (art(url).isEmpty()) return null;
    try {
      HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
      c.setInstanceFollowRedirects(false);
      c.setConnectTimeout(5000);
      c.setReadTimeout(6000);
      try {
        if (c.getResponseCode() != 200 || !"image/png".equalsIgnoreCase(c.getContentType()))
          return null;
        try (InputStream input = c.getInputStream();
            ByteArrayOutputStream data = new ByteArrayOutputStream()) {
          byte[] chunk = new byte[8192];
          int n;
          while ((n = input.read(chunk)) != -1) {
            if (Thread.currentThread().isInterrupted() || data.size() + n > 1500000) return null;
            data.write(chunk, 0, n);
          }
          byte[] result = data.toByteArray();
          if (result.length < 24) return null;
          java.nio.ByteBuffer png = java.nio.ByteBuffer.wrap(result);
          if (png.getInt(0) != 0x89504e47 || png.getInt(16) != 512 || png.getInt(20) != 512)
            return null;
          return result;
        }
      } finally {
        c.disconnect();
      }
    } catch (Exception e) {
      return null;
    }
  }

  static Game illustrate(Game game) {
    try {
      JSONObject thumb =
          get("thumbnails.roblox.com/v1/games/icons?universeIds="
                  + game.universe
                  + "&size=512x512&format=Png&isCircular=false")
              .getJSONArray("data")
              .getJSONObject(0);
      if (thumb.optLong("targetId") == game.universe
          && "Completed".equals(thumb.optString("state")))
        return game.withIcon(thumb.optString("imageUrl", ""));
    } catch (Exception ignored) {
      /* Artwork is optional. */
    }
    return game;
  }
}
