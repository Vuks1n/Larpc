package app.larp.rpc;

import static app.larp.rpc.Rules.*;

import android.content.*;
import android.os.*;
import com.discord.socialsdk.rpc.*;
import java.util.UUID;
import org.json.*;

/**
 * One local connection to the official Discord package. All transitions run on the service worker.
 */
final class Discord {
  static final String DISCORD_PACKAGE = "com.discord";
  static final String ACTION = "com.discord.socialsdk.rpc.IDiscordRpcService";

  static Intent rpcIntent() {
    return new Intent(ACTION).setPackage(DISCORD_PACKAGE);
  }

  static boolean available(Context c) {
    return c.getPackageManager().resolveService(rpcIntent(), 0) != null;
  }

  interface Updates {
    void status(String state, Presence active, String issue);

    void fail(String reason);
  }

  private final Context context;
  private final Handler h;
  private final long appId;
  private final Updates updates;
  private Link link;
  private IDiscordRpcConnection pipe;
  private boolean ready, stopped, basic;
  private long nextSend;
  private int retries;
  boolean musicSession;
  private String pending;
  private Presence target, sent, accepted;
  private final Runnable timeout =
      () -> lost("Discord didn’t respond. Open Discord, sign in and retry.");
  private final Runnable flushTask = this::flush;

  Discord(Context c, Handler worker, long id, Updates u) {
    context = c;
    h = worker;
    appId = id;
    updates = u;
  }

  void open() {
    if (stopped) return;
    if (!available(context)) {
      fatal("Update the official Discord Android app and sign in first.");
      return;
    }
    updates.status(retries == 0 ? "Connecting" : "Reconnecting", null, "");
    link = new Link();
    try {
      if (!context.bindService(rpcIntent(), link, Context.BIND_AUTO_CREATE)) {
        fatal("Couldn’t open Discord. Update the app and try again.");
        return;
      }
      h.postDelayed(timeout, 15000);
    } catch (RuntimeException ex) {
      fatal("Android blocked the Discord connection. Open Discord first.");
    }
  }

  private final class Link implements ServiceConnection {
    final IDiscordRpcCallback.Stub cb =
        new IDiscordRpcCallback.Stub() {
          @Override
          public void onFrame(String frame) {
            h.post(
                () -> {
                  if (link == Link.this) receive(frame);
                });
          }

          @Override
          public void onClose(int code, String reason) {
            h.post(
                () -> {
                  if (link != Link.this) return;
                  if (code == 4000 || code == 4007)
                    fatal("Discord rejected the connection. Check your Application ID.");
                  else
                    lost(
                        "Discord closed the connection ("
                            + code
                            + "). Check your sign-in and Application ID.");
                });
          }
        };

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
      h.post(
          () -> {
            if (link != this || stopped) return;
            try {
              pipe = IDiscordRpcService.Stub.asInterface(binder).connect(appId, "1", cb);
              if (pipe == null)
                fatal("Discord declined the connection. Check your Application ID.");
            } catch (Exception e) {
              lost("Discord couldn’t start RPC. Check your ID and Discord version.");
            }
          });
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
      h.post(
          () -> {
            if (link == this) lost("Discord stopped responding. Open Discord and retry.");
          });
    }

    @Override
    public void onNullBinding(ComponentName n) {
      onServiceDisconnected(n);
    }

    @Override
    public void onBindingDied(ComponentName n) {
      onServiceDisconnected(n);
    }
  }

  private void receive(String raw) {
    if (stopped || raw == null) return;
    try {
      JSONObject response = new JSONObject(raw);
      String cmd = response.optString("cmd"), evt = response.optString("evt");
      if (cmd.equals("DISPATCH") && evt.equals("READY") && !ready) {
        ready = true;
        h.removeCallbacks(timeout);
        flush();
        return;
      }
      if (evt.equals("ERROR") && !ready) {
        fatal("Discord rejected setup. Verify your sign-in and Application ID.");
        return;
      }
      if (!cmd.equals("SET_ACTIVITY")
          || pending == null
          || !pending.equals(response.optString("nonce"))) return;
      h.removeCallbacks(timeout);
      pending = null;
      if (evt.equals("ERROR")) {
        JSONObject d = response.optJSONObject("data");
        int code = d == null ? 0 : d.optInt("code");
        if (code == 4000 || code == 4007 || code == 50035 && basic) {
          fatal("Discord rejected this activity (" + code + "). Check your ID and settings.");
          return;
        }
        if (sent == null && target != null && code != 429) {
          lost("Discord couldn’t clear the previous activity.");
          return;
        }
        if (!basic && target != null && code != 429) {
          // A failure from a superseded app must not degrade the next one.
          if (target == sent) {
            if (target.animated
                || target.hasCover()
                || target.game != null && !target.game.icon.isEmpty()) target = target.still();
            else basic = true;
          }
          sent = null;
          flush();
          return;
        }
        fatal(
            "Discord declined the activity ("
                + code
                + "). Check your Application ID and try again.");
        return;
      }
      // A matching nonce only acknowledges the RPC. If the client also returns
      // activity fields, guard against an old title or an overridden app name.
      if (sent != null
          && sent == target
          && sent.game != null
          && !matchesGame(response.optJSONObject("data"), sent, basic)) {
        if (basic) {
          fatal("Discord returned different game text. Update Discord and try again.");
          return;
        }
        basic = true;
        replaceActivity();
        return;
      }
      accepted = sent;
      retries = 0;
      flush();
    } catch (JSONException ignored) {
      /* Only a matching SET_ACTIVITY acknowledgement is success. */
    }
  }

  private static boolean matchesGame(JSONObject data, Presence p, boolean textOnly) {
    if (data == null) return true;
    if (data.has("activity")) {
      data = data.optJSONObject("activity");
      if (data == null) return false;
    }
    if (!textOnly && data.has("name") && !p.activityName(false).equals(data.optString("name")))
      return false;
    if (data.has("details") && !p.details(textOnly).equals(data.optString("details"))) return false;
    return true;
  }

  void resendGameAsText(Presence expected) {
    if (stopped
        || !ready
        || basic
        || pending != null
        || expected == null
        || expected.game == null
        || accepted != expected
        || target != expected) return;
    basic = true;
    replaceActivity();
  }

  // Force a new activity when moving between the Roblox lobby and games, or
  // between two games. Wait for the clear ACK and keep the original start time.
  private void replaceActivity() {
    nextSend = Math.max(nextSend, SystemClock.elapsedRealtime() + 1500);
    write(null);
  }

  void set(Presence p) {
    if (target == p || stopped) return;
    target = p;
    basic = false;
    h.removeCallbacks(flushTask);
    if (p == null) {
      // A clear always supersedes any queued or unacknowledged update.
      if (ready && (pending == null || sent != null)) {
        if (sent != null || accepted != null) write(null);
        else updates.status("Ready", null, "");
      }
    } else flush();
  }

  private void flush() {
    if (!ready || stopped || pending != null) return;
    h.removeCallbacks(flushTask);
    if (target == accepted) {
      updates.status(
          target == null ? "Ready" : "Live",
          target,
          basic && target != null ? "Discord accepted text only." : "");
      return;
    }
    if (target != null
        && accepted != null
        && (target.game != null || accepted.game != null)
        && (target.game == null
            || accepted.game == null
            || target.game.universe != accepted.game.universe
            || !target.activityName(false).equals(accepted.activityName(false)))) {
      replaceActivity();
      return;
    }
    long wait = nextSend - SystemClock.elapsedRealtime();
    if (target != null && wait > 0) {
      updates.status("Updating", null, "");
      h.postDelayed(flushTask, wait);
      return;
    }
    write(target);
  }

  private void write(Presence value) {
    try {
      String nonce = UUID.randomUUID().toString();
      pending = nonce;
      sent = value;
      h.removeCallbacks(timeout);
      h.postDelayed(timeout, 12000);
      if (value != null) nextSend = SystemClock.elapsedRealtime() + 4500;
      updates.status(value == null ? "Clearing" : "Sending", null, "");
      pipe.sendFrame(frame(android.os.Process.myPid(), nonce, value, basic));
    } catch (Exception e) {
      lost("Connection interrupted. Open Discord to reconnect.");
    }
  }

  private void lost(String issue) {
    if (stopped) return;
    release();
    if (++retries > (musicSession ? 6 : 2)) {
      fatal(issue);
      return;
    }
    updates.status("Reconnecting", null, issue);
    h.postDelayed(
        this::open, musicSession ? Math.min(60000L, 2000L << (retries - 1)) : 2000L * retries);
  }

  private void fatal(String issue) {
    close();
    updates.fail(issue);
  }

  void close() {
    stopped = true;
    target = null;
    release();
  }

  private void release() {
    h.removeCallbacks(timeout);
    h.removeCallbacks(flushTask);
    Link old = link;
    link = null;
    if (pipe != null) {
      if (ready && (sent != null || accepted != null || pending != null)) {
        try {
          pipe.sendFrame(
              frame(android.os.Process.myPid(), UUID.randomUUID().toString(), null, false));
        } catch (Exception ignored) {
        }
      }
      try {
        pipe.disconnect();
      } catch (Exception ignored) {
      }
    }
    if (old != null)
      try {
        context.unbindService(old);
      } catch (RuntimeException ignored) {
      }
    ready = false;
    pipe = null;
    pending = null;
    sent = null;
    accepted = null;
  }
}
