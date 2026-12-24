package app.larp.rpc;

import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;

/** Roblox hosts sign-in. This screen never evaluates scripts or reads page contents. */
public final class RobloxLogin extends Ui {
  private WebView web;
  private RobloxWeb check;
  private TextView message;
  private LinearLayout finishLink;
  private boolean linked;

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    LinearLayout root = col();
    root.setBackgroundColor(BG);
    setContentView(root);
    edge(getWindow(), root);
    LinearLayout bar = append(root, row());
    pad(bar, 16, 8);
    icon(bar, "lock-keyhole", 18, LIME);
    space(bar, 9);
    grow(bar, text("www.roblox.com", 16, 700, FG));
    add(bar, circle("Cancel", "x", DIM, 40, 9, SOFT, this::finish), 40, 40);
    try {
      web = add(root, new WebView(this), F, 0, 1);
      web.setSaveEnabled(false);
      RobloxWeb.configure(web);
      web.setWebViewClient(
          new RobloxWeb.SafeClient() {
            @Override
            public void onReceivedError(
                WebView view, WebResourceRequest r, WebResourceError error) {
              if (r.isForMainFrame())
                message.setText("Roblox couldn’t load. Check your connection or use Find a game.");
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
              toast("Update Android System WebView, then try again.");
              finish();
              return true;
            }
          });
      LinearLayout footer = append(root, col());
      pad(footer, 16, 12);
      message = append(footer, text("Sign in on Roblox, then tap Finish linking.", 13, 500, DIM));
      space(footer, 10);
      finishLink = append(footer, primary("Finish linking", "link-2", this::verify));
      web.loadUrl(Roblox.LOGIN);
    } catch (RuntimeException missing) {
      toast("Update Android System WebView or use Find a game.");
      finish();
    }
  }

  private void verify() {
    if (check != null) return;
    hideKeyboard();
    message.setText("Checking your Roblox account…");
    finishLink.setEnabled(false);
    check = new RobloxWeb(this);
    check.read(
        snapshot -> {
          if (isFinishing() || isDestroyed()) return;
          check.close();
          check = null;
          finishLink.setEnabled(true);
          if (snapshot == null || !snapshot.valid()) {
            message.setText(
                "Couldn’t confirm the account. Complete sign-in, retry or use Find a game.");
            return;
          }
          if (!snapshot.status.equals("game") && !snapshot.status.equals("idle")) {
            message.setText(
                "Roblox confirmed your account but didn’t return activity. Retry or use Find a"
                    + " game.");
            return;
          }
          prefs
              .edit()
              .putLong(Roblox.USER, snapshot.user)
              .putString(Roblox.NAME, snapshot.name)
              .putBoolean("on.roblox", true)
              .putString("selected", "roblox")
              .apply();
          linked = true;
          CookieManager.getInstance().flush();
          setResult(RESULT_OK);
          finish();
        });
  }

  @Override
  protected void onDestroy() {
    if (check != null) check.close();
    if (web != null) {
      if (web.getParent() instanceof ViewGroup) ((ViewGroup) web.getParent()).removeView(web);
      web.stopLoading();
      web.destroy();
    }
    if (!linked && !isChangingConfigurations()) RobloxWeb.erase();
    super.onDestroy();
  }
}
