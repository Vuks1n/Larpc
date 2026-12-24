package app.larp.rpc;

import static app.larp.rpc.MusicReader.*;
import static app.larp.rpc.Rules.*;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import java.security.MessageDigest;

/**
 * Wavelet 1.0 is authoritative, including when its switch is off. Never fall through to its
 * notification.
 */
final class WaveletLink {
  static final String SHOW = "app.larp.rpc.SHOW_WAVELET";
  static final String STABLE = "dev.wavelet.player";
  static final String AUTHORITY = STABLE + ".larprpc";
  private static final String SIGNER =
      "7514307a0203ed36aa44c300ea77cd9c1047e9a09347f02378b4b7bd77ff0d1c";

  @SuppressWarnings("deprecation")
  static boolean supported(Context c) {
    try {
      return c.getPackageManager().getPackageInfo(STABLE, 0).versionCode >= 13;
    } catch (RuntimeException | PackageManager.NameNotFoundException missing) {
      return false;
    }
  }

  static boolean available(Context c, MusicApp app) {
    return (app == MusicApp.WAVELET && supported(c)) || SpotifyAccess.allowed(c);
  }

  @SuppressWarnings("deprecation")
  private static boolean verified(PackageManager pm) throws Exception {
    ProviderInfo provider = pm.resolveContentProvider(AUTHORITY, 0);
    if (provider == null || !STABLE.equals(provider.packageName)) return false;
    PackageInfo info = pm.getPackageInfo(STABLE, PackageManager.GET_SIGNATURES);
    if (info.signatures == null || info.signatures.length != 1) return false;
    byte[] digest = MessageDigest.getInstance("SHA-256").digest(info.signatures[0].toByteArray());
    StringBuilder hex = new StringBuilder();
    for (byte b : digest) hex.append(Integer.toHexString((b & 255) | 256).substring(1));
    return SIGNER.contentEquals(hex);
  }

  static Reading read(Context c) {
    try {
      if (!verified(c.getPackageManager())) return new Reading(Signal.DIRECT_BLOCKED);
      Bundle data =
          c.getContentResolver().call(Uri.parse("content://" + AUTHORITY), "now.v1", null, null);
      return decode(data, System.currentTimeMillis(), SystemClock.elapsedRealtime());
    } catch (Exception stopped) {
      return new Reading(Signal.DIRECT_BLOCKED);
    }
  }

  static Reading decode(Bundle data, long wall, long elapsed) {
    if (data == null) return new Reading(Signal.DIRECT_BLOCKED);
    String state = data.getString("state", "");
    switch (state) {
      case "off":
        return new Reading(Signal.DIRECT_OFF);
      case "idle":
        return new Reading(Signal.DIRECT_IDLE);
      case "paused":
        return new Reading(Signal.PAUSED);
      case "ad":
        return new Reading(Signal.AD);
      case "playing":
        break;
      default:
        return new Reading(Signal.DIRECT_BLOCKED);
    }
    String title = displayText(data.getString("title"));
    if (title.isEmpty() || "Advertisement".equals(title)) return new Reading(Signal.DIRECT_IDLE);
    String artist = displayText(data.getString("artist"));
    String id = data.getString("track", "");
    long sample = data.getLong("sample", -1),
        duration = data.getLong("duration", 0),
        position = data.getLong("position", -1),
        start = 0;
    if (sample >= 0) {
      long lag = elapsed - sample;
      if (lag < 0 || lag > 12000) return new Reading(Signal.DIRECT_IDLE);
      if (duration > 0 && duration <= 86400000L && position >= 0 && position < 86400000L) {
        if (position + lag >= duration) return new Reading(Signal.DIRECT_IDLE);
        start = wall - position - lag;
      }
    }
    Reading result =
        new Reading(
            new Song(
                MusicApp.WAVELET,
                title,
                artist,
                id.matches("[a-zA-Z0-9]{22}") ? "spotify:track:" + id : "",
                start,
                duration,
                data.getString("coverId", "")));
    result.fromLink = true;
    return result;
  }
}
