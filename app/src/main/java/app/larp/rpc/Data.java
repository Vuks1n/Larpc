package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import java.util.*;

final class Data {
  private static volatile Library catalog;
  static final String STORE = "larp";

  static SharedPreferences prefs(Context c) {
    return c.getSharedPreferences(STORE, Context.MODE_PRIVATE);
  }

  static Library library(Context c) {
    if (catalog == null) catalog = load(c, false);
    return catalog;
  }

  static void refresh(Context c) {
    catalog = load(c, true);
  }

  private static Library load(Context c, boolean scan) {
    Library lib;
    try {
      lib = new Library(c.getAssets().open("presets.txt"), c.getAssets().open("art.txt"));
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
    if (scan) {
      PackageManager pm = c.getPackageManager();
      Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
      List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
      for (ResolveInfo info : apps) {
        ApplicationInfo a = info.activityInfo.applicationInfo;
        if (a.packageName.equals(c.getPackageName())) continue;
        try {
          lib.installed(
              a.packageName,
              a.loadLabel(pm).toString(),
              a.category == ApplicationInfo.CATEGORY_GAME);
        } catch (RuntimeException ignored) {
          /* Uninstalled during lookup. */
        }
      }
    }
    return lib;
  }

  static boolean usageGranted(Context c) {
    AppOpsManager a = c.getSystemService(AppOpsManager.class);
    return a != null
        && a.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName())
            == AppOpsManager.MODE_ALLOWED;
  }

  static long id(SharedPreferences prefs) {
    return appId(prefs.getString("appId", ""));
  }

  static boolean enabled(SharedPreferences p, Entry e) {
    return p.getBoolean(
        "on." + e.id, Arrays.asList("tiktok", "instagram", "youtube").contains(e.id));
  }

  static String caption(SharedPreferences p, Entry e) {
    String fixed = p.getString("line." + e.id, "");
    if (!fixed.isEmpty()) return fixed;
    return e.lines[Math.floorMod(p.getInt("pick." + e.id, 0), e.lines.length)];
  }

  static String next(SharedPreferences p, Entry e) {
    int index = Math.floorMod(p.getInt("pick." + e.id, 0), e.lines.length);
    int next = (index + 1 + new Random().nextInt(e.lines.length - 1)) % e.lines.length;
    p.edit().putInt("pick." + e.id, next).remove("line." + e.id).apply();
    return e.lines[next];
  }

  static Presence preview(SharedPreferences p, Entry e, long start, boolean randomize) {
    String line = caption(p, e);
    if (randomize && p.getBoolean("rotate", true) && p.getString("line." + e.id, "").isEmpty())
      line = e.lines[new Random().nextInt(e.lines.length)];
    return new Presence(
        e,
        p.getInt("type." + e.id, e.type),
        line,
        p.getString("handle." + e.id, ""),
        p.getBoolean("timer", true) ? start : 0,
        p.getBoolean("art", true),
        p.getString("extra." + e.id, ""),
        p.getBoolean("animateIcons", true));
  }
}
