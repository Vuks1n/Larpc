package app.larp.rpc;

import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Accept only published, stable versions and an exact APK path in this repository. */
final class ReleaseInfo {
  static final String API = "https://api.github.com/repos/Vuks1n/Larpc/releases/latest";
  static final String RELEASES = Rules.PROJECT_URL + "/releases";
  static final String ASSET = "LARP-RPC.apk";
  static final long DAY = 24 * 60 * 60 * 1000L;
  private static final String NUMBER = "(?:0|[1-9][0-9]{0,8})";
  private static final String VERSION = "v?" + NUMBER + "[.]" + NUMBER + "[.]" + NUMBER;
  final String tag, version, page, apk;
  final long size;

  private ReleaseInfo(String tag, String apk, long size) {
    this.tag = tag;
    version = normalize(tag);
    page = RELEASES + "/tag/" + tag;
    this.apk = apk;
    this.size = size;
  }

  static String normalize(String value) {
    if (value == null || !value.matches(VERSION))
      throw new IllegalArgumentException("Invalid release version");
    return value.startsWith("v") ? value.substring(1) : value;
  }

  static boolean newer(String candidate, String installed) {
    String[] a = normalize(candidate).split("[.]"), b = normalize(installed).split("[.]");
    for (int i = 0; i < 3; i++) {
      int change = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
      if (change != 0) return change > 0;
    }
    return false;
  }

  static boolean due(long now, long last, long interval) {
    return last <= 0 || last > now || now - last >= interval;
  }

  static ReleaseInfo parse(String json) throws JSONException, IOException {
    JSONObject o = new JSONObject(json);
    if (!Boolean.FALSE.equals(o.opt("draft")) || !Boolean.FALSE.equals(o.opt("prerelease")))
      throw new IOException("Expected a published stable release");
    String tag = o.getString("tag_name");
    normalize(tag);
    String expected = RELEASES + "/download/" + tag + "/" + ASSET;
    JSONArray assets = o.getJSONArray("assets");
    for (int i = 0; i < assets.length(); i++) {
      JSONObject item = assets.optJSONObject(i);
      if (item == null || !ASSET.equals(item.optString("name"))) continue;
      if (!"uploaded".equals(item.optString("state"))
          || item.optLong("size", 0) <= 0
          || !expected.equals(item.optString("browser_download_url")))
        throw new IOException("Unexpected APK source");
      return new ReleaseInfo(tag, expected, item.getLong("size"));
    }
    return new ReleaseInfo(tag, "", 0);
  }

  static final class RateLimit extends IOException {}

  static ReleaseInfo latest() throws Exception {
    HttpsURLConnection http = (HttpsURLConnection) new URL(API).openConnection();
    http.setInstanceFollowRedirects(false);
    http.setConnectTimeout(6000);
    http.setReadTimeout(7000);
    http.setUseCaches(false);
    http.setRequestProperty("Accept", "application/vnd.github+json");
    http.setRequestProperty("User-Agent", "LARP-RPC-Android");
    try {
      int code = http.getResponseCode();
      if (code == 404) return null;
      if (code == 429 || code == 403) throw new RateLimit();
      if (code != 200) throw new IOException("GitHub release unavailable");
      try (InputStream input = http.getInputStream();
          ByteArrayOutputStream data = new ByteArrayOutputStream()) {
        byte[] chunk = new byte[8192];
        int n;
        while ((n = input.read(chunk)) != -1) {
          if (Thread.currentThread().isInterrupted() || data.size() + n > 262144)
            throw new IOException("Stopped reading release");
          data.write(chunk, 0, n);
        }
        return parse(new String(data.toByteArray(), StandardCharsets.UTF_8));
      }
    } finally {
      http.disconnect();
    }
  }
}
