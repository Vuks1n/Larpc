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
import app.larp.rpc.Rules.MusicApp;

/** Connect to one on-device media player. Each source needs separate consent. */
final class MusicPanel {
  private final MainActivity a;
  boolean returning, linking;

  final MusicApp app;
  private final String name;
  private final boolean wavelet;

  MusicPanel(MainActivity activity, MusicApp player) {
    a = activity;
    app = player;
    name = app.title;
    wavelet = app == MusicApp.WAVELET;
  }

  private boolean configured() {
    return a.prefs.getBoolean(app.sync, false);
  }

  String label() {
    if (!configured()) return wavelet ? "Share Wavelet playback" : "Share songs in the background";
    if (!allowed(a)) return "Allow Notification access";
    if (!a.prefs.getBoolean(app.enabled, false)) return "Connected  ·  Sharing off";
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
      a.toast("Stop sharing before connecting " + name + ".");
      return;
    }
    a.prefs.edit().putBoolean(app.sync, true).putBoolean(app.enabled, true).apply();
    a.select(Data.library(a).entries.get(app.id));
    a.draw(false);
    open();
  }

  private void disconnect() {
    if (current.running) a.stopSharing();
    android.content.SharedPreferences.Editor edit =
        a.prefs.edit().remove(app.sync).remove(app.locked).putBoolean(app.enabled, false);
    if (wavelet) edit.remove(WaveletControls.OPT_IN);
    edit.apply();
    a.draw(false);
    a.panel(name + " disconnected");
    a.body(
        a.sheet,
        "Song sharing is off for "
            + name
            + ". Removing Notification access in Android settings affects both music players.");
    a.space(a.sheet, 16);
    a.append(a.sheet, a.secondary("Manage access", "settings", () -> settings(false)));
    a.sticky(a.primary("Done", "check", a::dismiss));
  }

  void openPlayer() {
    for (String id : Data.library(a).entries.get(app.id).packages) {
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
    a.openLink(
        wavelet
            ? "https://github.com/Vuks1n/wavelet/releases"
            : "https://play.google.com/store/apps/details?id=com.spotify.music");
  }

  private int lastCheck;

  private void check(TextView result) {
    android.app.Dialog dialog = a.dialog;
    result.setText("Checking " + name + "…");
    result.setTextColor(DIM);
    int request = ++lastCheck;
    new Thread(
            () -> {
              MusicReader.Reading reading = MusicReader.diagnose(a.getApplicationContext(), app);
              a.main.post(
                  () -> {
                    if (request != lastCheck
                        || dialog != a.dialog
                        || !dialog.isShowing()
                        || a.isFinishing()
                        || a.isDestroyed()) return;
                    result.setText(
                        reading.message(
                            app, wavelet && a.prefs.getBoolean(WaveletControls.OPT_IN, false)));
                    result.setTextColor(reading.song == null ? DIM : LIME);
                  });
            },
            "Check " + name)
        .start();
  }

  void open() {
    a.panel(name);
    LinearLayout l = a.sheet;
    boolean linked = configured(), granted = allowed(a);
    boolean ready = granted && linked && a.prefs.getBoolean(app.enabled, false);
    LinearLayout head = a.append(l, a.row());
    GradientDrawable g =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            wavelet
                ? new int[] {0xff3d2852, 0xff29203c, 0xff1e1a31}
                : new int[] {0xff174235, 0xff152c2c, 0xff1a2528});
    g.setStroke(a.dp(1), wavelet ? 0xff564272 : 0xff285347);
    g.setCornerRadius(a.dp(18));
    head.setBackground(g);
    a.pad(head, 16, 18);
    a.add(head, a.appIcon(Data.library(a).entries.get(app.id), 54), 54, 54);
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
            wavelet ? 0xffd5baff : 0xff86efb1));
    a.space(l, 16);
    a.body(
        l,
        "Keep Discord signed in and running in the background. Pausing "
            + name
            + " clears the song.");
    a.space(l, 14);
    if (!ready) {
      a.helpBox(
          l,
          "shield-check",
          wavelet
              ? "Android grants broad Notification access. LARP RPC checks Wavelet’s media session."
                    + " Using its player notification is optional and starts off."
              : "Android grants broad Notification access for playback. LARP RPC checks Spotify’s"
                    + " media session without reading its notifications.",
          LIME);
      a.space(l, 12);
      a.body(l, "Connecting enables " + name + " under My apps. You choose when to start sharing.");
    } else {
      LinearLayout box = a.section(l);
      box.setBackground(a.bg(SOFT, 16));
      a.setting(
          box,
          "lock-keyhole",
          "Keep sharing while locked",
          "Share music with the screen off.",
          app.locked,
          false);
      a.divider(box, 50);
      a.item(box, "headphones", "Open " + name, null, this::openPlayer);
      a.divider(box, 50);
      LinearLayout test = a.item(box, "audio-lines", "Check playback", null, null);
      a.icon(test, "chevron-right", 17, MUTED);
      TextView result = a.append(box, a.text("Check the player privately", 13, 400, DIM));
      a.pad(result, 51, 0, 14, 13);
      a.tap(test, () -> check(result));
      a.tap(result, () -> check(result));
      result.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
      if (wavelet) {
        a.divider(box, 50);
        a.setting(
            box,
            "bell",
            "Use player notification",
            "If Android hides the song, use the title, artist and controls in Wavelet’s"
                + " notification.",
            WaveletControls.OPT_IN,
            false);
      }
      a.space(l, 14);
      a.body(
          l,
          current.running
              ? "Check playback to see what Android reports. Changes apply while sharing."
              : "Share only " + name + " here, or use Home for automatic app switching.");
    }
    a.space(l, 12);
    a.body(
        l,
        wavelet
            ? "Play music on this phone. Stop sharing to listen privately."
            : "Spotify may also report podcasts and private sessions. Stop sharing to listen"
                + " privately.");
    a.space(l, 10);
    if (linked || granted) a.item(l, "settings-2", "Manage access", null, () -> settings(false));
    if (wavelet)
      a.item(
          l,
          "external-link",
          "Get Wavelet",
          "Vuks1n/wavelet on GitHub",
          () -> a.openLink("https://github.com/Vuks1n/wavelet"));
    else
      a.item(
          l,
          "discord",
          "Spotify account link",
          "Discord’s official setup guide",
          () ->
              a.openLink(
                  "https://support.discord.com/hc/en-us/articles/360000167212-Discord-Spotify-Connection"));
    if (linked && !current.running)
      a.item(l, "unlink", "Disconnect " + name, null, this::disconnect);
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
                  ? "Connect " + name
                  : granted ? "Enable " + name : "Allow Notification access",
              "music-2",
              this::connect));
    else a.sticky(a.primary("Start " + name + " sharing", "radio", () -> a.startMusic(app)));
  }
}
