package app.larp.rpc;

import static app.larp.rpc.PresenceService.current;
import static app.larp.rpc.SpotifyAccess.*;
import static app.larp.rpc.Ui.*;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Account-free connection to the Spotify player on this phone. */
final class SpotifyPanel {
  private final MainActivity a;
  boolean returning, linking;

  SpotifyPanel(MainActivity activity) {
    a = activity;
  }

  private boolean configured() {
    return a.prefs.getBoolean(SYNC, false);
  }

  String label() {
    if (!configured()) return "Share songs in the background";
    if (!allowed(a)) return "Allow Notification access";
    if (!a.prefs.getBoolean(ENABLED, false)) return "Connected  ·  Sharing off";
    return "Connected  ·  Song and artist";
  }

  void onReturn() {
    returning = false;
    boolean enable = linking && allowed(a);
    linking = false;
    if (enable) connect();
    else open();
  }

  private void settings(boolean link) {
    returning = true;
    linking = link;
    if (Build.VERSION.SDK_INT >= 30) {
      try {
        a.startActivity(
            new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    component(a).flattenToString()));
        return;
      } catch (RuntimeException noDetail) {
        /* General list below. */
      }
    }
    try {
      a.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    } catch (RuntimeException missing) {
      returning = linking = false;
      a.toast("Open Android settings and find Notification access for LARP RPC.");
    }
  }

  private void connect() {
    if (!allowed(a)) {
      settings(true);
      return;
    }
    if (current.running) {
      a.toast("Stop sharing before connecting Spotify.");
      return;
    }
    a.prefs.edit().putBoolean(SYNC, true).putBoolean(ENABLED, true).apply();
    a.select(Data.library(a).entries.get("spotify"));
    a.draw(false);
    open();
  }

  private void disconnect() {
    if (current.running) a.stopSharing();
    a.prefs.edit().remove(SYNC).remove(LOCKED).putBoolean(ENABLED, false).apply();
    a.draw(false);
    a.panel("Spotify disconnected");
    a.body(
        a.sheet,
        "Song sharing is off. You can also remove LARP RPC’s Notification access in Android"
            + " settings.");
    a.space(a.sheet, 16);
    a.append(a.sheet, a.secondary("Manage access", "settings", () -> settings(false)));
    a.sticky(a.primary("Done", "check", a::dismiss));
  }

  void openPlayer() {
    for (String id : new String[] {SpotifyReader.APP, SpotifyReader.LITE}) {
      try {
        Intent launch = a.getPackageManager().getLaunchIntentForPackage(id);
        if (launch != null) {
          a.startActivity(launch);
          return;
        }
      } catch (RuntimeException missing) {
        /* Try the other edition. */
      }
    }
    a.openLink("https://play.google.com/store/apps/details?id=com.spotify.music");
  }

  private void check(TextView result) {
    android.app.Dialog dialog = a.dialog;
    result.setText("Checking Spotify…");
    new Thread(
            () -> {
              Rules.Song song = SpotifyReader.check(a.getApplicationContext());
              a.main.post(
                  () -> {
                    if (dialog != a.dialog
                        || !dialog.isShowing()
                        || a.isFinishing()
                        || a.isDestroyed()) return;
                    result.setText(
                        song == null
                            ? "No song detected. Play Spotify on this phone and check again."
                            : song.title + (song.artist.isEmpty() ? "" : "  ·  " + song.artist));
                    result.setTextColor(song == null ? DIM : LIME);
                  });
            },
            "Check Spotify")
        .start();
  }

  void open() {
    a.panel("Spotify");
    LinearLayout l = a.sheet;
    boolean linked = configured(), granted = allowed(a);
    boolean ready = granted && linked && a.prefs.getBoolean(ENABLED, false);
    LinearLayout head = a.append(l, a.row());
    GradientDrawable g =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[] {0xff174235, 0xff152c2c, 0xff1a2528});
    g.setStroke(a.dp(1), 0xff285347);
    g.setCornerRadius(a.dp(18));
    head.setBackground(g);
    a.pad(head, 16, 18);
    a.add(head, a.appIcon(Data.library(a).entries.get("spotify"), 54), 54, 54);
    a.space(head, 14);
    LinearLayout info = a.grow(head, a.col());
    a.append(info, a.text("Now playing", 20, 700, FG));
    a.space(info, 4);
    a.append(
        info,
        a.text(
            ready ? "Connected on this phone" : linked ? "Sharing off" : "Song title and artist",
            13,
            600,
            0xff86efb1));
    a.space(l, 16);
    a.body(
        l,
        "Keep Discord signed in and running in the background. Pausing Spotify clears the song.");
    a.space(l, 14);
    if (!ready) {
      a.helpBox(
          l,
          "shield-check",
          "Android grants broad Notification access for playback. LARP RPC checks Spotify’s media"
              + " session and ignores notification contents.",
          LIME);
      a.space(l, 12);
      a.body(l, "Connecting enables Spotify under My apps. You choose when to start sharing.");
    } else {
      LinearLayout box = a.section(l);
      box.setBackground(a.bg(SOFT, 16));
      a.setting(
          box,
          "lock-keyhole",
          "Keep sharing while locked",
          "Share music with the screen off.",
          LOCKED,
          false);
      a.divider(box, 50);
      a.item(box, "headphones", "Open Spotify", null, this::openPlayer);
      a.divider(box, 50);
      LinearLayout test = a.item(box, "audio-lines", "Check playback", null, null);
      a.icon(test, "chevron-right", 17, MUTED);
      TextView result = a.append(box, a.text("Check the player privately", 13, 400, DIM));
      a.pad(result, 51, 0, 14, 13);
      a.tap(test, () -> check(result));
      a.tap(result, () -> check(result));
      a.space(l, 14);
      a.body(
          l,
          "The button below shares only music. In automatic mode, songs take priority until"
              + " paused.");
    }
    a.space(l, 12);
    a.body(
        l,
        "Spotify may also report podcasts and private sessions. Stop sharing to listen privately.");
    a.space(l, 10);
    if (linked || granted) a.item(l, "settings-2", "Manage access", null, () -> settings(false));
    a.item(
        l,
        "discord",
        "Spotify account link",
        "Discord’s official setup guide",
        () ->
            a.openLink(
                "https://support.discord.com/hc/en-us/articles/360000167212-Discord-Spotify-Connection"));
    if (linked && !current.running)
      a.item(l, "unlink", "Disconnect Spotify", null, this::disconnect);
    if (current.running)
      a.sticky(
          a.button(
              "Stop sharing",
              "square",
              0xff372429,
              RED,
              () -> {
                a.stopSharing();
                a.dismiss();
              }));
    else if (!ready)
      a.sticky(
          a.primary(
              !linked
                  ? "Connect Spotify"
                  : granted ? "Enable Spotify" : "Allow Notification access",
              "music-2",
              this::connect));
    else a.sticky(a.primary("Start Spotify sharing", "radio", a::startSpotify));
  }
}
