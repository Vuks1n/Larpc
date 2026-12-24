package app.larp.rpc;

import static app.larp.rpc.Ui.*;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.text.format.DateUtils;
import android.widget.*;
import java.util.Locale;

/** Foreground-only release checks. No file writes or installer permissions. */
final class Updates {
  static final String AUTO = "updates.auto",
      LAST = "updates.last",
      FAILED = "updates.failed",
      SKIP = "updates.skip";

  interface Source {
    ReleaseInfo fetch() throws Exception;
  }

  Source source = ReleaseInfo::latest;
  private final MainActivity a;
  private String installed;
  private boolean checking, resumed, manual, refreshOnReturn, offerOnReturn;
  private Dialog sheet;
  private String note = "";
  private boolean warning;
  private ReleaseInfo available;
  private Thread job;

  Updates(MainActivity activity) {
    a = activity;
  }

  String version() {
    if (installed == null) {
      try {
        installed =
            ReleaseInfo.normalize(
                a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName);
      } catch (Exception unavailable) {
        installed = "";
      }
    }
    return installed;
  }

  private final Runnable onOpen = () -> check(false);

  void resume() {
    resumed = true;
    if (refreshOnReturn && showing()) display(offerOnReturn);
    refreshOnReturn = false;
    a.main.removeCallbacks(onOpen);
    a.main.postDelayed(onOpen, 1800);
  }

  void pause() {
    resumed = false;
    a.main.removeCallbacks(onOpen);
  }

  void destroy() {
    pause();
    if (job != null) job.interrupt();
  }

  boolean due(long now) {
    return a.prefs.getBoolean(AUTO, true)
        && ReleaseInfo.due(now, a.prefs.getLong(LAST, 0), ReleaseInfo.DAY)
        && ReleaseInfo.due(now, a.prefs.getLong(FAILED, 0), 60 * 60 * 1000L);
  }

  private boolean showing() {
    return sheet != null && a.dialog == sheet && sheet.isShowing();
  }

  void check(boolean user) {
    if (!user && (!resumed || !due(System.currentTimeMillis()))) return;
    if (version().isEmpty()) {
      if (user) a.toast("Couldn’t read this build’s version.");
      return;
    }
    if (checking) {
      if (user) manual = true;
      return;
    }
    checking = true;
    manual = user;
    if (user) show();
    job =
        new Thread(
            () -> {
              try {
                ReleaseInfo release = source.fetch();
                a.main.post(() -> finish(release, ""));
              } catch (Exception error) {
                String message =
                    error instanceof ReleaseInfo.RateLimit
                        ? "GitHub is limiting checks. Try again later."
                        : "Couldn’t check GitHub. Try again or open Releases.";
                a.main.post(() -> finish(null, message));
              }
            },
            "LARP release check");
    job.start();
  }

  private void finish(ReleaseInfo result, String problem) {
    if (a.isDestroyed() || a.isFinishing()) return;
    checking = false;
    job = null;
    boolean requested = manual;
    manual = false;
    if (!requested && !a.prefs.getBoolean(AUTO, true)) {
      if (showing()) refreshSheet(false);
      return;
    }
    available = null;
    warning = !problem.isEmpty();
    SharedPreferences.Editor edit = a.prefs.edit();
    long now = System.currentTimeMillis();
    if (warning) {
      note = problem;
      edit.putLong(FAILED, now);
    } else {
      if (result == null) note = "No stable release is published yet.";
      else if (!ReleaseInfo.newer(result.version, version())) note = "You’re up to date";
      else if (result.apk.isEmpty()) note = "A new release is waiting for its Android download.";
      else {
        available = result;
        note = "";
      }
      edit.putLong(LAST, now).remove(FAILED);
    }
    boolean ignored = available != null && available.version.equals(a.prefs.getString(SKIP, ""));
    boolean busy = !resumed || (a.dialog != null && a.dialog.isShowing() && !showing());
    // Defer a new-version prompt when login, an editor or another sheet is in front.
    if (!requested && !ignored && available != null && busy && !showing()) edit.remove(LAST);
    edit.apply();
    if (showing()) refreshSheet(available != null && (requested || !ignored));
    else if (!requested && !busy && !ignored && available != null) display(true);
  }

  private void refreshSheet(boolean offer) {
    if (resumed) display(offer);
    else {
      refreshOnReturn = true;
      offerOnReturn = offer;
    }
  }

  private void banner(LinearLayout parent) {
    ImageView cover = a.img("banner");
    cover.setContentDescription("LARP RPC");
    cover.setAdjustViewBounds(true);
    cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
    cover.setBackground(a.bg(0xff21184d, 16));
    cover.setClipToOutline(true);
    a.append(parent, cover);
    a.space(parent, 16);
  }

  void show() {
    display(false);
  }

  private void display(boolean offer) {
    final ReleaseInfo release = checking || !offer ? null : available;
    a.panel(release == null ? "App updates" : "Update available");
    sheet = a.dialog;
    LinearLayout l = a.sheet;
    banner(l);
    if (release != null) {
      a.append(l, a.text("LARP RPC " + release.version, 23, 700, FG));
      a.space(l, 5);
      a.append(
          l,
          a.text(
              "Installed "
                  + version()
                  + "   ·   "
                  + String.format(Locale.US, "%.1f MB", release.size / 1000000.0),
              14,
              500,
              DIM));
      a.space(l, 15);
      a.body(l, "Download this update from GitHub? Android will ask you to confirm installation.");
      a.space(l, 10);
      a.item(l, "book-open", "Release notes", null, () -> a.openLink(release.page));
      a.item(
          l,
          "eye-off",
          "Skip this version",
          null,
          () -> {
            a.prefs.edit().putString(SKIP, release.version).apply();
            available = null;
            note = "Skipped version " + release.version;
            a.dismiss();
          });
      LinearLayout actions = a.row();
      a.add(actions, a.secondary("Later", null, a::dismiss), 0, W, 0.8f);
      a.space(actions, 9);
      a.add(
          actions,
          a.primary(
              "Download APK",
              null,
              () -> {
                a.dismiss();
                a.openLink(release.apk);
              }),
          0,
          W,
          1.35f);
      a.sticky(actions);
      return;
    }
    String message =
        checking
            ? "Checking GitHub…"
            : available != null ? "Update to " + available.version + " available" : note;
    if (message.isEmpty()) {
      long last = a.prefs.getLong(LAST, 0);
      long now = System.currentTimeMillis();
      if (last <= 0 || last > now) message = "GitHub stable releases";
      else if (now - last < DateUtils.MINUTE_IN_MILLIS) message = "Checked just now";
      else
        message =
            "Last checked "
                + DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS)
                    .toString()
                    .toLowerCase(Locale.getDefault());
    }
    LinearLayout versionRow = a.append(l, a.row());
    LinearLayout text = a.grow(versionRow, a.col());
    a.append(text, a.text("Version " + version(), 21, 700, FG));
    a.space(text, 5);
    a.append(text, a.text(message, 14, 500, warning && !checking ? RED : DIM));
    if (checking) a.add(versionRow, new ProgressBar(a), 28, 28);
    else a.icon(versionRow, warning ? "circle-alert" : "badge-check", 27, warning ? RED : LIME);
    a.space(l, 19);
    LinearLayout box = a.section(l);
    box.setBackground(a.bg(SOFT, 16));
    a.setting(box, "bell", "Check on launch", "Once a day when you open LARP RPC.", AUTO, true);
    a.divider(box, 50);
    a.item(
        box,
        "external-link",
        "GitHub Releases",
        "Vuks1n/Larpc",
        () -> a.openLink(ReleaseInfo.RELEASES));
    a.space(l, 16);
    a.body(l, "Checks contact GitHub. You choose whether to download and install each update.");
    if (!checking) {
      if (available != null) a.sticky(a.primary("View update", "arrow-right", () -> display(true)));
      else a.sticky(a.primary("Check for updates", "rotate-ccw", () -> check(true)));
    }
  }
}
