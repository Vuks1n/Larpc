package app.larp.rpc;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import java.io.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w400dp-h864dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class Screens {
  void snap(View v, String name, int w, int h) throws Exception {
    shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS);
    int exact = View.MeasureSpec.EXACTLY;
    int a = View.MeasureSpec.makeMeasureSpec(w, exact),
        b = View.MeasureSpec.makeMeasureSpec(h, h == 2592 ? exact : View.MeasureSpec.AT_MOST);
    v.measure(a, b);
    v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
    Bitmap img = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(img);
    c.drawColor(0xff0e0e13);
    v.draw(c);
    try (FileOutputStream s = new FileOutputStream("test-" + name + ".png")) {
      img.compress(Bitmap.CompressFormat.PNG, 100, s);
    }
    System.out.println("Rendered " + name + " " + v.getWidth() + "x" + v.getHeight());
  }

  @Test
  public void animation() throws Exception {
    ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = controller.get();
    a.prefs.edit().putBoolean("cat", true).commit();
    NightView night = new NightView(a);
    night.layout(0, 0, 672, 232);
    Bitmap tiles = Bitmap.createBitmap(336 * 9, 116 * 8, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(tiles);
    java.util.Set<Integer> images = new java.util.HashSet<>();
    int[] pixels = new int[336 * 116];
    for (int f = 0; f < NightView.FRAMES; f++) {
      int x = f % 9 * 336, y = f / 9 * 116;
      c.save();
      c.translate(x, y);
      c.scale(.5f, .5f);
      night.drawFrame(c, f);
      c.restore();
      tiles.getPixels(pixels, 0, 336, x, y, 336, 116);
      images.add(java.util.Arrays.hashCode(pixels));
    }
    assertEquals(NightView.FRAMES, images.size());
    try (FileOutputStream s = new FileOutputStream("test-cat-tiles.png")) {
      tiles.compress(Bitmap.CompressFormat.PNG, 100, s);
    }
    a.prefs.edit().putBoolean("cat", false).commit();
    night = new NightView(a);
    night.layout(0, 0, 672, 232);
    Bitmap first = Bitmap.createBitmap(672, 232, Bitmap.Config.ARGB_8888);
    Bitmap second = Bitmap.createBitmap(672, 232, Bitmap.Config.ARGB_8888);
    night.drawFrame(new Canvas(first), 0);
    night.drawFrame(new Canvas(second), 14);
    assertTrue(first.sameAs(second));
    controller.pause().stop().destroy();
  }

  @Test
  public void render() throws Exception {
    ActivityController<MainActivity> controller =
        Robolectric.buildActivity(MainActivity.class).setup();
    MainActivity a = controller.get();
    a.updates.source = () -> null;
    a.prefs.edit().putLong(Updates.LAST, System.currentTimeMillis()).commit();
    View screen = a.findViewById(android.R.id.content);
    snap(screen, "home", 1200, 2592);
    a.go(1);
    snap(screen, "apps", 1200, 2592);
    a.go(2);
    snap(screen, "settings", 1200, 2592);
    a.updates.show();
    snap(a.dialog.findViewById(android.R.id.content), "updates", 1200, 2430);
    a.prefs.edit().remove(Updates.LAST).commit();
    a.updates.source = () -> Interactions.release("v1.6.0");
    a.updates.check(true);
    Interactions.finishLookup(a);
    snap(a.dialog.findViewById(android.R.id.content), "upgrade", 1200, 2430);
    a.go(0);
    a.setup();
    snap(a.dialog.findViewById(android.R.id.content), "connect", 1200, 2430);
    RobloxPanel rb = new RobloxPanel(a);
    rb.open();
    snap(a.dialog.findViewById(android.R.id.content), "roblox", 1200, 2430);
    rb.find();
    snap(a.dialog.findViewById(android.R.id.content), "find", 1200, 2430);
    a.prefs.edit().putBoolean("art", false).commit();
    rb.select(new Roblox.Game(994732206L, 2753915549L, "Blox Fruits", "Gamer Robot Inc", ""));
    snap(a.dialog.findViewById(android.R.id.content), "launch", 1200, 2430);
    a.prefs.edit().remove("art").commit();
    a.edit(a.selectedApp());
    snap(a.dialog.findViewById(android.R.id.content), "edit", 1200, 2430);
    a.timed(a.selectedApp());
    snap(a.dialog.findViewById(android.R.id.content), "timed", 1200, 2430);
    a.dismiss();
    snap(screen, "small", 960, 1740);
    PresenceService.State before = PresenceService.current;
    try {
      Rules.Entry entry = Data.library(a).entries.get("roblox");
      Roblox.Game chess =
          new Roblox.Game(10773907070L, 130878180532794L, "RoChess!", "1 Elo Chess", "");
      Rules.Presence live =
          new Rules.Presence(
                  entry, 0, entry.lines[0], "", System.currentTimeMillis() - 22000L, true)
              .playing(chess);
      PresenceService.current = new PresenceService.State(true, "Live", "", live, 0);
      a.prefs.edit().putBoolean("on.roblox", true).commit();
      a.go(0);
      snap(screen, "game", 1200, 2592);
      PresenceService.current = before;
      a.spotify.open();
      snap(a.dialog.findViewById(android.R.id.content), "spotify-connect", 1200, 2430);
      a.dismiss();
      a.prefs
          .edit()
          .putBoolean(Rules.MusicApp.SPOTIFY.sync, true)
          .putBoolean(Rules.MusicApp.SPOTIFY.enabled, true)
          .commit();
      shadowOf(a.getSystemService(android.app.NotificationManager.class))
          .setNotificationListenerAccessGranted(SpotifyAccess.component(a), true);
      a.spotify.open();
      snap(a.dialog.findViewById(android.R.id.content), "spotify-settings", 1200, 2430);
      a.dismiss();
      PresenceService.current =
          new PresenceService.State(true, "Ready", "", null, 0, Rules.MusicApp.SPOTIFY);
      a.go(0);
      snap(screen, "spotify-waiting", 1200, 2592);
      Rules.Song song =
          new Rules.Song(
              "Night Bus Home", "Nova Transit", "", System.currentTimeMillis() - 76000L, 218000);
      Rules.Presence music =
          Rules.Presence.listening(Data.library(a).entries.get("spotify"), song, true, true);
      PresenceService.current =
          new PresenceService.State(true, "Live", "", music, 0, Rules.MusicApp.SPOTIFY);
      a.go(0);
      snap(screen, "spotify", 1200, 2592);
      snap(screen, "spotify-small", 960, 1740);
      PresenceService.current = before;
      a.go(2);
      a.wavelet.open();
      snap(a.dialog.findViewById(android.R.id.content), "wavelet-connect", 1200, 2430);
      a.dismiss();
      Rules.MusicApp source = Rules.MusicApp.WAVELET;
      a.prefs.edit().putBoolean(source.sync, true).putBoolean(source.enabled, true).commit();
      a.wavelet.open();
      snap(a.dialog.findViewById(android.R.id.content), "wavelet-settings", 1200, 2430);
      a.dismiss();
      android.content.pm.PackageInfo player = new android.content.pm.PackageInfo();
      player.packageName = MusicReader.WAVELET;
      player.versionCode = 12;
      player.applicationInfo = new android.content.pm.ApplicationInfo();
      player.applicationInfo.packageName = player.packageName;
      shadowOf(a.getPackageManager()).installPackage(player);
      a.wavelet.open();
      snap(a.dialog.findViewById(android.R.id.content), "wavelet-direct", 1200, 2430);
      a.dismiss();
      a.select(Data.library(a).entries.get("wavelet"));
      PresenceService.current = new PresenceService.State(true, "Ready", "", null, 0);
      a.go(0);
      snap(screen, "wavelet-waiting", 1200, 2592);
      Rules.Song wave =
          new Rules.Song(
              source,
              "Last train home",
              "Mira Vale",
              "",
              System.currentTimeMillis() - 47000L,
              192000);
      Rules.Presence liveMusic =
          Rules.Presence.listening(Data.library(a).entries.get("wavelet"), wave, true, true);
      PresenceService.current = new PresenceService.State(true, "Live", "", liveMusic, 0, source);
      a.go(0);
      snap(screen, "wavelet", 1200, 2592);
      snap(screen, "wavelet-small", 960, 1740);
    } finally {
      PresenceService.current = before;
    }
    controller.pause().stop().destroy();
  }
}
