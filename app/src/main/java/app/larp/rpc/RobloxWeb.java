package app.larp.rpc;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.*;
import android.webkit.*;
import java.io.*;
import java.util.function.Consumer;
import org.json.*;

/**
 * An opt-in WebView session for the signed-in user's Roblox presence. This reader is separate from
 * the interactive login screen. No cookie extraction or native JS interface. Use and close on the
 * main thread.
 */
final class RobloxWeb {
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Context context;
  private WebView page;
  private Consumer<Roblox.Snapshot> callback;
  private boolean ready;
  private String script;
  private int generation;

  RobloxWeb(Context c) {
    context = c.getApplicationContext();
  }

  static void configure(WebView view) {
    WebSettings s = view.getSettings();
    s.setAllowFileAccess(false);
    s.setAllowContentAccess(false);
    s.setAllowFileAccessFromFileURLs(false);
    s.setAllowUniversalAccessFromFileURLs(false);
    s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
    s.setJavaScriptCanOpenWindowsAutomatically(false);
    s.setSupportMultipleWindows(false);
    s.setGeolocationEnabled(false);
    s.setMediaPlaybackRequiresUserGesture(true);
    s.setDomStorageEnabled(true);
    s.setJavaScriptEnabled(true);
    s.setSaveFormData(false);
    s.setCacheMode(WebSettings.LOAD_NO_CACHE);
    CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);
  }

  static void erase() {
    try {
      CookieManager cookies = CookieManager.getInstance();
      cookies.removeAllCookies(removed -> cookies.flush());
      WebStorage.getInstance().deleteAllData();
    } catch (RuntimeException ignored) {
      /* Android WebView unavailable. */
    }
  }

  static class SafeClient extends WebViewClient {
    @Override
    public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
      return r.isForMainFrame() && !Roblox.allowedPage(r.getUrl().toString(), false);
    }

    @Override
    public boolean shouldOverrideUrlLoading(WebView w, String url) {
      return !Roblox.allowedPage(url, false);
    }
  }

  void read(Consumer<Roblox.Snapshot> cb) {
    if (callback != null) throw new IllegalStateException("Already reading");
    callback = cb;
    int serial = ++generation;
    main.postDelayed(
        () -> {
          if (generation == serial) fail();
        },
        22000);
    try {
      if (ready && page != null && Roblox.allowedPage(page.getUrl(), true)) {
        query(serial);
        return;
      }
      release();
      if (script == null) {
        StringBuilder text = new StringBuilder();
        try (BufferedReader br =
            new BufferedReader(
                new InputStreamReader(context.getAssets().open("roblox-presence.js"), "UTF-8"))) {
          String line;
          while ((line = br.readLine()) != null) text.append(line).append('\n');
        }
        script = text.toString();
      }
      page = new WebView(context);
      configure(page);
      page.getSettings().setBlockNetworkImage(true);
      page.setWebViewClient(
          new SafeClient() {
            @Override
            public void onPageStarted(WebView w, String url, Bitmap favicon) {
              if (w == page) ready = false;
            }

            @Override
            public void onPageFinished(WebView w, String url) {
              if (w != page || callback == null || ready || generation != serial) return;
              if (!Roblox.allowedPage(url, true) || !Roblox.allowedPage(w.getUrl(), true)) {
                fail();
                return;
              }
              ready = true;
              query(serial);
            }

            @Override
            public void onReceivedError(WebView w, WebResourceRequest r, WebResourceError error) {
              if (w == page && r.isForMainFrame()) fail();
            }

            @Override
            public boolean onRenderProcessGone(WebView w, RenderProcessGoneDetail detail) {
              if (w == page) fail();
              return true;
            }
          });
      page.loadUrl(Roblox.HOME);
    } catch (Exception problem) {
      fail();
    }
  }

  private void query(int serial) {
    if (page == null
        || generation != serial
        || callback == null
        || !Roblox.allowedPage(page.getUrl(), true)) return;
    page.evaluateJavascript(
        script,
        started -> {
          if (generation != serial || callback == null) return;
          if (!"true".equals(started)) fail();
          else main.postDelayed(() -> collect(serial), 280);
        });
  }

  private void collect(int serial) {
    if (generation != serial || callback == null) return;
    if (page == null || !ready || !Roblox.allowedPage(page.getUrl(), true)) {
      fail();
      return;
    }
    page.evaluateJavascript(
        "window.larpPresence || null",
        value -> {
          if (generation != serial || callback == null) return;
          if ("null".equals(value)) {
            main.postDelayed(() -> collect(serial), 300);
            return;
          }
          if (value == null || value.length() > 500) {
            fail();
            return;
          }
          try {
            complete(new Roblox.Snapshot(new JSONObject(value)));
          } catch (JSONException bad) {
            fail();
          }
        });
  }

  private void fail() {
    release();
    complete(null);
  }

  private void complete(Roblox.Snapshot result) {
    ++generation;
    main.removeCallbacksAndMessages(null);
    Consumer<Roblox.Snapshot> recipient = callback;
    callback = null;
    if (recipient != null) recipient.accept(result);
  }

  private void release() {
    WebView old = page;
    page = null;
    ready = false;
    if (old != null) {
      old.stopLoading();
      old.destroy();
    }
  }

  void close() {
    callback = null;
    ++generation;
    main.removeCallbacksAndMessages(null);
    release();
  }
}
