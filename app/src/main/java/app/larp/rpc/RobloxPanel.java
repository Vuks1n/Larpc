package app.larp.rpc;

import static app.larp.rpc.Ui.*;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.List;

/** Optional account link and an independent one-game launcher. */
final class RobloxPanel {
  static final int REQUEST = 518;
  private final MainActivity a;
  private int query;

  RobloxPanel(MainActivity activity) {
    a = activity;
  }

  boolean linked() {
    return a.prefs.getLong(Roblox.USER, 0) > 0;
  }

  String label() {
    return linked()
        ? "@" + a.prefs.getString(Roblox.NAME, "") + "  ·  Live sync"
        : "Link an account or pick a game";
  }

  void open() {
    a.panel("Roblox");
    LinearLayout l = a.sheet;
    boolean active = linked();
    LinearLayout card = a.append(l, a.row());
    card.setBackground(a.bg(0xff272337, 18, 0xff433957));
    a.pad(card, 14, 16);
    a.add(card, a.appIcon(Data.library(a).entries.get("roblox"), 50), 50, 50);
    a.space(card, 12);
    LinearLayout txt = a.grow(card, a.col());
    a.append(
        txt,
        a.text(active ? "@" + a.prefs.getString(Roblox.NAME, "") : "Live game sync", 17, 700, FG));
    a.space(txt, 5);
    a.append(
        txt,
        a.text(active ? "Linked on this phone" : "Experimental", 13, 600, active ? LIME : VIOLET));
    a.space(l, 16);
    if (active) {
      a.body(
          l,
          "Tap Start sharing and join a game. Discord gets the game title and “Roblox via LARP"
              + " RPC”. If Roblox can’t report a title, your regular caption takes over.");
      a.space(l, 12);
      if (!Data.enabled(a.prefs, Data.library(a).entries.get("roblox"))) {
        a.append(
            l,
            a.primary(
                "Enable Roblox",
                "check",
                () -> {
                  a.prefs.edit().putBoolean("on.roblox", true).apply();
                  a.draw(false);
                  open();
                }));
      } else if (!PresenceService.current.running) {
        a.append(l, a.primary("Start sharing", "radio", () -> a.startAuto()));
      }
      a.item(
          l,
          "circle-check",
          "Check connection",
          "Test the linked account privately",
          this::checkConnection);
      a.divider(l, 49);
      a.item(
          l,
          "unlink",
          "Disconnect Roblox",
          "Stops sharing and clears this web session",
          this::disconnect);
    } else {
      a.body(
          l,
          "Show the game title, cover and public game link on Discord while Roblox is open. Your"
              + " username stays off Discord.");
      a.space(l, 14);
      a.append(l, a.primary("Connect Roblox", "link-2", this::explain));
    }
    a.space(l, 16);
    a.divider(l, 0);
    a.space(l, 17);
    a.append(l, a.text("Play one game", 17, 700, FG));
    a.space(l, 6);
    a.body(l, "Launch a game with its title on Discord. Works without linking an account.");
    a.space(l, 12);
    a.append(l, a.secondary("Find a game", "search", this::find));
  }

  private void checkConnection() {
    a.panel("Check connection");
    Dialog dialog = a.dialog;
    long id = a.prefs.getLong(Roblox.USER, 0);
    TextView title = a.append(a.sheet, a.text("Checking Roblox…", 17, 700, VIOLET));
    a.space(a.sheet, 9);
    TextView detail = a.body(a.sheet, "This check stays off Discord.");
    a.space(a.sheet, 18);
    a.append(a.sheet, a.secondary("Back to Roblox", "arrow-left", this::open));
    RobloxWeb probe = new RobloxWeb(a);
    dialog.setOnDismissListener(ignored -> probe.close());
    probe.read(
        result -> {
          probe.close();
          if (!current(dialog)) return;
          if (result == null
              || !result.valid()
              || result.user != id
              || result.status.equals("busy")
              || result.status.equals("unavailable")) {
            title.setText("Can’t check activity");
            title.setTextColor(RED);
            detail.setText(
                "Roblox may be offline or your session may have expired. Retry later or disconnect"
                    + " and link again.");
            return;
          }
          title.setTextColor(LIME);
          title.setText("Connected as @" + result.name);
          if (!result.playing(id)) {
            detail.setText(
                "Roblox isn’t reporting a game right now. Start sharing and open a game on this"
                    + " phone.");
            return;
          }
          detail.setText("Looking up the game…");
          Thread request =
              new Thread(
                  () -> {
                    try {
                      Roblox.Game game = Roblox.resolve(result.universe, result.place, false);
                      a.main.post(
                          () -> {
                            if (current(dialog))
                              detail.setText(
                                  game != null
                                      ? "Roblox reports "
                                          + game.title
                                          + ". This check stays off Discord."
                                      : "Game details are unavailable.");
                          });
                    } catch (Exception unavailable) {
                      a.main.post(
                          () -> {
                            if (current(dialog))
                              detail.setText("Couldn’t load the game title. Try again later.");
                          });
                    }
                  },
                  "Roblox check");
          dialog.setOnDismissListener(ignored -> request.interrupt());
          request.start();
        });
  }

  private void explain() {
    a.panel("Connect Roblox");
    LinearLayout l = a.sheet;
    a.helpBox(
        l,
        "shield-check",
        "You’ll sign in on www.roblox.com in an Android web view. The web session stays on this"
            + " phone until you disconnect or Roblox signs you out.",
        VIOLET);
    a.space(l, 15);
    a.body(
        l,
        "Finish linking enables Roblox in My apps. When you start automatic sharing, LARP RPC"
            + " checks this account while Roblox is on screen.");
    a.space(l, 12);
    a.body(
        l,
        "Use the same account you play on. Discord may show your game even if you hide your"
            + " activity from friends on Roblox.");
    a.space(l, 12);
    a.body(
        l, "Roblox can limit web sign-in or game lookup. You can always use Find a game instead.");
    a.space(l, 16);
    a.append(
        l,
        a.primary(
            "Sign in on Roblox",
            "external-link",
            () -> {
              a.dismiss();
              a.startActivityForResult(new Intent(a, RobloxLogin.class), REQUEST);
            }));
  }

  private void disconnect() {
    a.panel("Disconnect Roblox?");
    a.body(
        a.sheet,
        "This stops sharing, unlinks the account and clears LARP RPC’s Roblox web session. Your"
            + " Roblox app stays signed in.");
    a.space(a.sheet, 18);
    a.append(
        a.sheet,
        a.button(
            "Disconnect",
            "unlink",
            0xff45272d,
            RED,
            () -> {
              a.prefs
                  .edit()
                  .remove(Roblox.USER)
                  .remove(Roblox.NAME)
                  .putBoolean("on.roblox", false)
                  .apply();
              if (PresenceService.current.running) a.stopSharing();
              RobloxWeb.erase();
              a.dismiss();
              a.draw(false);
              a.toast("Roblox disconnected");
            }));
  }

  private boolean current(Dialog dialog) {
    return !a.isFinishing() && !a.isDestroyed() && a.dialog == dialog && dialog.isShowing();
  }

  void find() {
    a.panel("Find a game");
    LinearLayout l = a.sheet;
    Dialog dialog = a.dialog;
    a.body(l, "Search Roblox or paste a public game link or place ID.");
    a.space(l, 12);
    LinearLayout row = a.append(l, a.row());
    EditText input = a.grow(row, a.field("Game name or link", "", 500));
    input.setImeOptions(
        EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    a.space(row, 9);
    LinearLayout results = a.append(l, a.col());
    Runnable run =
        () -> {
          String text = input.getText().toString().trim();
          if (!Roblox.searchable(text)) {
            input.setError("Use a title or a roblox.com/games link");
            return;
          }
          a.getSystemService(InputMethodManager.class)
              .hideSoftInputFromWindow(input.getWindowToken(), 0);
          int version = ++query;
          results.removeAllViews();
          a.space(results, 14);
          a.body(results, "Searching Roblox…");
          Thread request =
              new Thread(
                  () -> {
                    try {
                      List<Roblox.Game> list = Roblox.search(text);
                      a.main.post(
                          () -> {
                            if (!current(dialog) || version != query) return;
                            results.removeAllViews();
                            a.space(results, 14);
                            if (list.isEmpty())
                              a.body(
                                  results, "No matches. Try the game’s public link or place ID.");
                            for (Roblox.Game game : list) {
                              a.item(
                                  results,
                                  "gamepad-2",
                                  game.title,
                                  game.creator.isEmpty() ? "Place " + game.place : game.creator,
                                  () -> select(game));
                              a.divider(results, 48);
                            }
                          });
                    } catch (Exception ex) {
                      a.main.post(
                          () -> {
                            if (!current(dialog) || version != query) return;
                            results.removeAllViews();
                            a.space(results, 14);
                            a.body(
                                results,
                                ex instanceof Roblox.Busy
                                    ? "Roblox is busy. Wait a minute and try again."
                                    : "Couldn’t load games. Check your connection or try a public"
                                        + " game link.");
                          });
                    }
                  },
                  "Roblox catalog");
          dialog.setOnDismissListener(ignored -> request.interrupt());
          request.start();
        };
    a.watch(
        input,
        value -> {
          query++;
          results.removeAllViews();
        });
    input.setOnEditorActionListener(
        (v, action, key) -> {
          if (action != EditorInfo.IME_ACTION_SEARCH) return false;
          run.run();
          return true;
        });
    a.add(row, a.circle("Search Roblox", "search", INK, 50, 14, LIME, run), 50, 50);
    a.space(l, 14);
    a.label(l, "Quick picks");
    LinearLayout picks = a.append(l, a.row());
    for (String name : new String[] {"Blox Fruits", "Brookhaven", "RIVALS"}) {
      TextView pick = a.text(name, 12, 600, FG);
      pick.setGravity(Gravity.CENTER);
      a.pad(pick, 4, 12);
      a.press(
          pick,
          SOFT,
          12,
          0,
          () -> {
            input.setText(name);
            input.setSelection(input.length());
            run.run();
          });
      a.grow(picks, pick);
      if (!name.equals("RIVALS")) a.space(picks, 6);
    }
  }

  void select(Roblox.Game game) {
    a.panel("Play one game");
    Dialog dialog = a.dialog;
    LinearLayout l = a.sheet;
    LinearLayout card = a.section(l);
    card.setBackground(a.bg(0xff282339, 18, 0xff433957));
    a.pad(card, 16, 16);
    LinearLayout row = a.append(card, a.row());
    ImageView cover = a.add(row, a.img("icons/roblox"), 66, 66);
    cover.setBackground(a.bg(BG, 15));
    cover.setClipToOutline(true);
    a.space(row, 14);
    LinearLayout info = a.grow(row, a.col());
    a.append(info, a.text("PLAYING", 11, 700, VIOLET));
    a.space(info, 3);
    a.append(info, a.text(game.details(), 19, 700, FG));
    a.space(info, 3);
    a.append(info, a.text("Roblox via LARP RPC", 14, 600, FG));
    if (!game.creator.isEmpty()) {
      a.space(info, 3);
      a.append(info, a.text("By " + game.creator, 13, 500, DIM));
    }
    a.space(card, 13);
    TextView link = a.append(card, a.text("View public game page  ↗", 13, 600, LIME));
    a.tap(link, () -> a.openLink(game.url()));
    a.space(l, 18);
    a.body(
        l,
        "Only this game will be shared. The title stays fixed until you leave Roblox or lock your"
            + " phone. Use live sync to follow game changes.");
    a.space(l, 13);
    if (!Data.usageGranted(a))
      a.body(l, "Allow Usage Access to start and stop sharing with Roblox.");
    final Roblox.Game[] launch = {game};
    if (a.prefs.getBoolean("art", true)) {
      Thread artwork =
          new Thread(
              () -> {
                Roblox.Game illustrated = game.icon.isEmpty() ? Roblox.illustrate(game) : game;
                a.main.post(
                    () -> {
                      if (current(dialog)) launch[0] = illustrated;
                    });
                byte[] image = Roblox.cover(illustrated.icon);
                if (image == null) return;
                Bitmap bmp = BitmapFactory.decodeByteArray(image, 0, image.length);
                if (bmp != null)
                  a.main.post(
                      () -> {
                        if (current(dialog)) cover.setImageBitmap(bmp);
                      });
              },
              "Roblox cover");
      dialog.setOnDismissListener(ignored -> artwork.interrupt());
      artwork.start();
    }
    a.space(l, 8);
    if (PresenceService.current.running) {
      a.sticky(
          a.button(
              "Stop current sharing",
              "square",
              0xff372429,
              RED,
              () -> {
                a.stopSharing();
                a.main.postDelayed(
                    () -> {
                      if (current(dialog)) select(launch[0]);
                    },
                    500);
              }));
    } else a.sticky(a.primary("Play & share", "gamepad-2", () -> a.playRoblox(launch[0])));
  }
}
