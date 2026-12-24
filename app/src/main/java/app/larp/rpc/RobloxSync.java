package app.larp.rpc;

import android.content.Context;
import android.os.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * One instance per uninterrupted foreground Roblox session. No history or background account
 * polling.
 */
final class RobloxSync implements PresenceService.GameFeed {
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService catalog = Executors.newSingleThreadExecutor();
  private final RobloxWeb web;
  private long owner;
  private Consumer<Roblox.Game> sink;
  private boolean artwork;
  private volatile boolean closed;
  private Roblox.Game cached;
  private int failures, initialIdleChecks;

  RobloxSync(Context context) {
    web = new RobloxWeb(context);
  }

  @Override
  public void start(long user, boolean art, Consumer<Roblox.Game> listener) {
    owner = user;
    artwork = art;
    sink = listener;
    ui.post(this::poll);
  }

  private void poll() {
    if (closed) return;
    web.read(
        sample -> {
          if (closed) return;
          if (sample == null
              || !sample.valid()
              || sample.user != owner
              || "unavailable".equals(sample.status)
              || "busy".equals(sample.status)) {
            publish(null, true);
          } else if (!sample.playing(owner)) {
            publish(null, false);
          } else if (sample.matches(cached)) {
            publish(cached, false);
          } else {
            initialIdleChecks = 2;
            if (cached != null) {
              cached = null;
              sink.accept(null);
            }
            catalog.execute(
                () -> {
                  try {
                    Roblox.Game found = Roblox.resolve(sample.universe, sample.place, artwork);
                    ui.post(() -> publish(found, found == null));
                  } catch (Exception unavailable) {
                    ui.post(() -> publish(null, true));
                  }
                });
          }
        });
  }

  private void publish(Roblox.Game result, boolean failed) {
    if (closed) return;
    cached = result;
    sink.accept(result);
    failures = failed ? Math.min(failures + 1, 3) : 0;
    if (failed) web.close();
    long delay = 15000;
    if (failed) delay = 60000L << (failures - 1);
    else if (result == null && initialIdleChecks < 2) {
      initialIdleChecks++;
      delay = 4000;
    }
    ui.postDelayed(this::poll, delay);
  }

  @Override
  public void stop() {
    closed = true;
    ui.post(
        () -> {
          ui.removeCallbacksAndMessages(null);
          web.close();
          catalog.shutdownNow();
          cached = null;
        });
  }
}
