package app.larp.rpc;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

/** Drive the activity through views. These tests run without any Discord service installed. */
@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {34, 35, 36},
    qualifiers = "w340dp-h721dp-port-xhdpi")
public class Interactions {
  MainActivity a;
  ActivityController<MainActivity> controller;

  @Before
  public void init() {
    controller = Robolectric.buildActivity(MainActivity.class).setup();
    a = controller.get();
    a.prefs.edit().clear().putBoolean(Updates.AUTO, false).commit();
    a.updates.source = () -> null;
    a.go(0);
    settle();
  }

  @After
  public void cleanup() {
    a.dismiss();
    controller.pause().stop().destroy();
  }

  void settle() {
    shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS);
  }

  void visit(List<View> l, View v) {
    l.add(v);
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) visit(l, group.getChildAt(i));
    }
  }

  List<View> views() {
    List<View> l = new ArrayList<>();
    visit(
        l,
        a.dialog != null && a.dialog.isShowing()
            ? a.dialog.findViewById(android.R.id.content)
            : a.findViewById(android.R.id.content));
    return l;
  }

  View find(String q) {
    for (View v : views()) {
      if (q.contentEquals(String.valueOf(v.getContentDescription()))) return v;
      if (!(v instanceof EditText)
          && v instanceof TextView
          && ((TextView) v).getText().toString().equals(q)) return v;
    }
    throw new AssertionError("Missing " + q);
  }

  EditText input(String hint) {
    for (View v : views())
      if (v instanceof EditText && hint.equals(((EditText) v).getHint().toString()))
        return (EditText) v;
    throw new AssertionError("No input for " + hint);
  }

  void click(String text) {
    View v = find(text);
    while (v != null && !v.isClickable()) v = (View) v.getParent();
    assertNotNull(v);
    v.performClick();
    settle();
  }

  static ReleaseInfo release(String tag) throws Exception {
    org.json.JSONObject asset =
        new org.json.JSONObject()
            .put("name", "LARP-RPC.apk")
            .put("state", "uploaded")
            .put(
                "browser_download_url",
                Rules.PROJECT_URL + "/releases/download/" + tag + "/LARP-RPC.apk")
            .put("size", 2750000L);
    return ReleaseInfo.parse(
        new org.json.JSONObject()
            .put("tag_name", tag)
            .put("draft", false)
            .put("prerelease", false)
            .put("assets", new org.json.JSONArray().put(asset))
            .toString());
  }

  static void finishLookup(MainActivity activity) throws Exception {
    for (int i = 0; i < 80; i++) {
      Thread.sleep(10);
      shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS);
      if (activity.prefs.contains(Updates.LAST) || activity.prefs.contains(Updates.FAILED)) return;
    }
    fail("Release lookup did not finish");
  }

  @Test
  public void githubTabAndUpdates() throws Exception {
    click("GitHub");
    assertEquals(
        "https://github.com/Vuks1n/Larpc", shadowOf(a).getNextStartedActivity().getDataString());
    find("Start sharing");
    click("Settings");
    click("App updates");
    find("Version 1.6.0");
    click("GitHub Releases");
    assertEquals(
        "https://github.com/Vuks1n/Larpc/releases",
        shadowOf(a).getNextStartedActivity().getDataString());
    a.updates.source = () -> release("v1.6.0");
    click("Check for updates");
    finishLookup(a);
    find("You’re up to date");
    assertNull(shadowOf(a).getNextStartedActivity());
    click("Close");
    click("Credits and licenses");
    click("LARP RPC personal use license");
    find("Personal use license");
  }

  @Test
  public void manualCheckFinishesWhileAway() throws Exception {
    a.updates.source = () -> release("v1.7.0");
    a.updates.show();
    a.updates.check(true);
    controller.pause();
    finishLookup(a);
    controller.resume();
    settle();
    find("Update available");
    assertNull(shadowOf(a).getNextStartedActivity());
  }

  @Test
  public void newReleaseRequiresChoice() throws Exception {
    a.updates.source = () -> release("v1.7.0");
    a.prefs.edit().putBoolean(Updates.AUTO, true).commit();
    a.updates.check(false);
    finishLookup(a);
    find("Update available");
    find("LARP RPC 1.7.0");
    assertNull(shadowOf(a).getNextStartedActivity());
    click("Release notes");
    assertEquals(
        Rules.PROJECT_URL + "/releases/tag/v1.7.0",
        shadowOf(a).getNextStartedActivity().getDataString());
    click("Later");
    assertNull(shadowOf(a).getNextStartedActivity());
    assertFalse(a.updates.due(System.currentTimeMillis()));
    click("Settings");
    click("App updates");
    click("View update");
    click("Download APK");
    assertEquals(
        Rules.PROJECT_URL + "/releases/download/v1.7.0/LARP-RPC.apk",
        shadowOf(a).getNextStartedActivity().getDataString());
  }

  @Test
  public void skipIsVersionSpecific() throws Exception {
    a.updates.source = () -> release("v1.7.0");
    a.prefs.edit().putBoolean(Updates.AUTO, true).commit();
    a.updates.check(false);
    finishLookup(a);
    click("Skip this version");
    assertEquals("1.7.0", a.prefs.getString(Updates.SKIP, ""));
    a.prefs.edit().remove(Updates.LAST).commit();
    a.updates.check(false);
    finishLookup(a);
    assertTrue(a.dialog == null || !a.dialog.isShowing());
    a.updates.source = () -> release("v1.8.0");
    a.prefs.edit().remove(Updates.LAST).commit();
    a.updates.check(false);
    finishLookup(a);
    find("LARP RPC 1.8.0");
  }

  @Test
  public void offlineAndOptOut() throws Exception {
    assertFalse(a.updates.due(System.currentTimeMillis()));
    a.updates.source =
        () -> {
          throw new java.io.IOException("offline");
        };
    click("Settings");
    click("App updates");
    click("Check for updates");
    finishLookup(a);
    find("Couldn’t check GitHub. Try again or open Releases.");
    assertNull(shadowOf(a).getNextStartedActivity());
    click("Check on launch");
    assertTrue(a.prefs.getBoolean(Updates.AUTO, false));
    assertFalse(a.updates.due(System.currentTimeMillis()));
    assertTrue(a.updates.due(System.currentTimeMillis() + 3601000));
  }

  @Test
  public void setup() {
    click("Start sharing");
    find("Connect Discord");
    find("Application ID");
    assertEquals(1, views().stream().filter(v -> v instanceof EditText).count());
    input("Paste your Application ID").setText("123");
    click("Save Application ID");
    assertEquals(0, Data.id(a.prefs));
    input("Paste your Application ID").setText("123456789012345678");
    click("Save Application ID");
    assertEquals(123456789012345678L, Data.id(a.prefs));
    assertFalse(PresenceService.current.running);
    click("Timed activity");
    click("1 minute · test");
    find("Get Discord");
    click("Forget saved ID");
    click("Forget ID");
    assertEquals(0, Data.id(a.prefs));
  }

  @Test
  public void editor() {
    click("TikTok");
    click("Playing");
    input("Write your own").setText("doomscrolling on company time");
    EditText profile = input("@username or profile URL");
    profile.setText("https://fake.example/@abc");
    click("Save and preview");
    assertNotNull(profile.getError());
    profile.setText("https://www.tiktok.com/@demo.user?ref=discard");
    click("Save and preview");
    click("@demo.user");
    assertEquals(
        "https://www.tiktok.com/@demo.user", shadowOf(a).getNextStartedActivity().getDataString());
    find("Playing");
    find("doomscrolling on company time");
    assertEquals("demo.user", a.prefs.getString("handle.tiktok", ""));
    click("TikTok");
    input("@username or profile URL").setText("");
    input("Add a little context").setText("Just one more");
    click("Save and preview");
    find("Just one more");
    assertEquals("", a.prefs.getString("handle.tiktok", ""));
  }

  @Test
  public void linksAndMotion() {
    find("Preview TikTok animation");
    find("via LARP RPC");
    assertFalse(
        views().stream()
            .anyMatch(
                v ->
                    v instanceof TextView
                        && "TikTok via LARP RPC".contentEquals(((TextView) v).getText())));
    click("Get LARP RPC");
    assertEquals(Rules.PROJECT_URL, shadowOf(a).getNextStartedActivity().getDataString());
    click("Preview TikTok animation");
    assertEquals(a.selectedApp().animation, shadowOf(a).getNextStartedActivity().getDataString());
    click("Settings");
    click("Animated icons");
    click("Animate cat");
    click("Home");
    assertFalse(a.prefs.getBoolean("cat", true));
    assertFalse(a.prefs.getBoolean("animateIcons", true));
    Rules.Presence still = Data.preview(a.prefs, a.selectedApp(), 0, false);
    assertTrue(still.art);
    assertFalse(still.animated);
    click("Settings");
    click("App artwork");
    click("Home");
    assertFalse(Data.preview(a.prefs, a.selectedApp(), 0, false).art);
    find("Get LARP RPC");
  }

  @Test
  public void spotifyPanel() {
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.sync, false));
    click("Settings");
    click("Spotify");
    find("Connect Spotify");
    click("Connect Spotify");
    android.content.Intent intent = shadowOf(a).getNextStartedActivity();
    assertEquals(
        android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, intent.getAction());
    assertEquals(
        SpotifyAccess.component(a).flattenToString(),
        intent.getStringExtra(
            android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME));
    a.spotify.onReturn();
    settle();
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.sync, false));
    shadowOf(a.getSystemService(android.app.NotificationManager.class))
        .setNotificationListenerAccessGranted(SpotifyAccess.component(a), true);
    click("Connect Spotify");
    assertTrue(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.sync, false));
    assertTrue(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.enabled, false));
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.locked, false));
    assertFalse(PresenceService.current.running);
    find("Check playback");
    click("Keep sharing while locked");
    assertTrue(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.locked, false));
    click("Start Spotify sharing");
    find("Connect Discord");
    click("Close");
    click("Spotify");
    click("Disconnect Spotify");
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.sync, false));
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.locked, false));
    assertFalse(a.prefs.getBoolean(Rules.MusicApp.SPOTIFY.enabled, false));
    find("Manage access");
  }

  @Test
  public void idleWaveletOpensPrivateCheck() {
    PresenceService.State before = PresenceService.current;
    try {
      a.prefs.edit().putBoolean("wavelet.sync", true).putBoolean("on.wavelet", true).commit();
      shadowOf(a.getSystemService(android.app.NotificationManager.class))
          .setNotificationListenerAccessGranted(SpotifyAccess.component(a), true);
      a.select(Data.library(a).entries.get("wavelet"));
      PresenceService.current = new PresenceService.State(true, "Ready", "", null, 0);
      a.go(0);
      settle();
      find("Waiting for playback");
      click("Check Wavelet playback");
      find("Use player notification");
      find("Check playback");
    } finally {
      PresenceService.current = before;
    }
  }

  @Test
  public void waveletPlaybackLinksToTheStableRelease() {
    PresenceService.State before = PresenceService.current;
    try {
      Rules.Song song = new Rules.Song(Rules.MusicApp.WAVELET, "Song", "Artist", "", 0, 0);
      Rules.Presence live =
          Rules.Presence.listening(Data.library(a).entries.get("wavelet"), song, true, true);
      PresenceService.current =
          new PresenceService.State(true, "Live", "", live, 0, Rules.MusicApp.WAVELET);
      a.go(0);
      settle();
      click("Get Wavelet");
      assertEquals(
          "https://github.com/Vuks1n/wavelet/releases/latest",
          shadowOf(a).getNextStartedActivity().getDataString());
      click("Get LARP RPC");
      assertEquals(Rules.PROJECT_URL, shadowOf(a).getNextStartedActivity().getDataString());
    } finally {
      PresenceService.current = before;
    }
  }

  @Test
  public void waveletPanel() {
    Rules.MusicApp wave = Rules.MusicApp.WAVELET;
    Rules.MusicApp spotify = Rules.MusicApp.SPOTIFY;
    assertFalse(a.prefs.getBoolean(wave.sync, false));
    click("Settings");
    click("Wavelet");
    click("Get Wavelet");
    assertEquals(
        "https://github.com/Vuks1n/wavelet", shadowOf(a).getNextStartedActivity().getDataString());
    shadowOf(a.getSystemService(android.app.NotificationManager.class))
        .setNotificationListenerAccessGranted(SpotifyAccess.component(a), true);
    click("Connect Wavelet");
    assertTrue(SpotifyAccess.enabled(a.prefs, wave));
    assertFalse(SpotifyAccess.enabled(a.prefs, spotify));
    assertFalse(PresenceService.current.running);
    find("Check playback");
    find("Start Wavelet sharing");
    assertFalse(a.prefs.getBoolean(WaveletControls.OPT_IN, false));
    click("Use player notification");
    assertTrue(a.prefs.getBoolean(WaveletControls.OPT_IN, false));
    click("Open Wavelet");
    assertEquals(
        "https://github.com/Vuks1n/wavelet/releases",
        shadowOf(a).getNextStartedActivity().getDataString());
    click("Keep sharing while locked");
    assertTrue(a.prefs.getBoolean(wave.locked, false));
    assertFalse(a.prefs.getBoolean(spotify.locked, false));
    click("Disconnect Wavelet");
    assertFalse(a.prefs.getBoolean(wave.sync, false));
    assertFalse(a.prefs.getBoolean(wave.locked, false));
    assertFalse(a.prefs.getBoolean(wave.enabled, false));
    assertFalse(a.prefs.getBoolean(WaveletControls.OPT_IN, false));
    find("Wavelet disconnected");
  }

  @Test
  public void robloxPanel() {
    click("Settings");
    click("Roblox");
    find("Live game sync");
    click("Connect Roblox");
    find("Sign in on Roblox");
    click("Close");
    click("Roblox");
    click("Find a game");
    EditText query = input("Game name or link");
    query.setText("https://www.roblox.com/share?code=hidden");
    click("Search Roblox");
    assertNotNull(query.getError());
    click("Close");
    click("Home");
    click("Roblox");
    find("Roblox games");
    click("Roblox games");
    find("Connect Roblox");
    assertEquals(0, a.prefs.getLong(Roblox.USER, 0));
  }

  @Test
  public void linkedPanel() {
    a.prefs
        .edit()
        .putString(Roblox.NAME, "Example")
        .putLong(Roblox.USER, 42)
        .putBoolean("on.roblox", true)
        .commit();
    click("Settings");
    find("@Example  ·  Live sync");
    click("Roblox");
    find("Check connection");
    find("@Example");
    click("Disconnect Roblox");
    click("Disconnect");
    assertEquals(0, a.prefs.getLong(Roblox.USER, 0));
    assertFalse(a.prefs.getBoolean("on.roblox", true));
    assertFalse(a.prefs.contains(Roblox.NAME));
    assertFalse(PresenceService.current.running);
  }

  @Test
  public void manualSelection() {
    a.prefs.edit().putBoolean("art", false).commit();
    new RobloxPanel(a).select(new Roblox.Game(1, 2, "Example Game", "Developer", ""));
    find("Example Game");
    click("Play & share");
    find("Connect Discord");
    assertFalse(PresenceService.current.running);
  }

  @Test
  public void switches() {
    assertTrue(Data.enabled(a.prefs, a.selectedApp()));
    assertTrue("The toggle must handle its own taps", find("Share TikTok").isClickable());
    click("Share TikTok");
    assertFalse(Data.enabled(a.prefs, a.selectedApp()));
    click("See all");
    EditText search = input("Search apps and games");
    search.setText("Roblox");
    settle();
    click("Share Roblox");
    assertTrue(a.prefs.getBoolean("on.roblox", false));
    click("Roblox");
    input("e.g. One spot left in the squad").setText("One spot left");
    click("Save and preview");
    find("One spot left");
    click("Settings");
    click("Elapsed time");
    assertFalse(a.prefs.getBoolean("timer", true));
    click("Reset local settings");
    click("Reset everything");
    assertTrue(a.prefs.getBoolean("timer", true));
  }

  @Test
  public void waveletSetupOpensWithoutStartingOrAskingForNotifications() {
    android.content.pm.PackageInfo player = new android.content.pm.PackageInfo();
    player.packageName = WaveletLink.STABLE;
    player.versionCode = 13;
    player.applicationInfo = new android.content.pm.ApplicationInfo();
    player.applicationInfo.packageName = player.packageName;
    shadowOf(a.getPackageManager()).installPackage(player);
    a.onNewIntent(new android.content.Intent(WaveletLink.SHOW));
    settle();
    find("Direct from Wavelet");
    assertFalse(a.prefs.getBoolean("wavelet.sync", false));
    assertFalse(PresenceService.current.running);
    click("Connect Wavelet");
    find("Check playback");
    find("Start Wavelet sharing");
    assertTrue(SpotifyAccess.enabled(a.prefs, Rules.MusicApp.WAVELET));
    assertFalse(SpotifyAccess.allowed(a));
    assertFalse(PresenceService.current.running);
    assertNull(shadowOf(a).getNextStartedActivity());
    // An unverified package may not provide a song and cannot force a notification fallback.
    a.prefs.edit().putBoolean(WaveletControls.OPT_IN, true).commit();
    assertEquals(
        MusicReader.Signal.DIRECT_BLOCKED, MusicReader.diagnose(a, Rules.MusicApp.WAVELET).signal);
    assertEquals(MusicReader.Signal.DENIED, MusicReader.diagnose(a, Rules.MusicApp.SPOTIFY).signal);
  }
}
