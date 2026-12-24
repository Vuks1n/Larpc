package app.larp.rpc;

import static android.view.ViewGroup.LayoutParams.*;
import static app.larp.rpc.Rules.Entry;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.util.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;

abstract class Ui extends Activity {
  static final int BG = 0xff0e0e13,
      PANEL = 0xff1a1a23,
      SOFT = 0xff24242f,
      EDGE = 0xff30303d,
      FG = 0xfffafafd,
      DIM = 0xffaaaaba,
      MUTED = 0xff9292a4,
      LIME = 0xffbcfb76,
      INK = 0xff151b11,
      RED = 0xffff9a9f,
      VIOLET = 0xffb7affe;
  static final int F = MATCH_PARENT, W = WRAP_CONTENT;
  final Map<Integer, Typeface> fonts = new HashMap<>();
  final LruCache<String, Bitmap> bitmaps = new LruCache<>(92);
  final Set<String> missing = new HashSet<>();
  final Handler main = new Handler(Looper.getMainLooper());
  SharedPreferences prefs;
  Dialog dialog;
  LinearLayout sheet, footer;
  float density;

  int dp(float v) {
    return Math.round(v * density);
  }

  int height(int value) {
    return value <= 0 ? value : dp(value);
  }

  @Override
  public void onCreate(Bundle b) {
    super.onCreate(b);
    density = getResources().getDisplayMetrics().density;
    prefs = Data.prefs(this);
    for (int w : new int[] {400, 500, 600, 700, 800})
      fonts.put(w, Typeface.createFromAsset(getAssets(), "fonts/dm-sans-" + w + ".ttf"));
    fonts.put(900, Typeface.createFromAsset(getAssets(), "fonts/space-grotesk-700.ttf"));
  }

  void edge(Window w, View v) {
    if (Build.VERSION.SDK_INT >= 30) {
      w.setDecorFitsSystemWindows(false);
      v.setOnApplyWindowInsetsListener(
          (view, in) -> {
            Insets i =
                in.getInsets(
                    WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout()
                        | WindowInsets.Type.ime());
            view.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
          });
    }
  }

  LinearLayout row() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.HORIZONTAL);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  LinearLayout col() {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  void pad(View v, int x, int y) {
    pad(v, x, y, x, y);
  }

  void pad(View v, int l, int t, int r, int b) {
    v.setPadding(dp(l), dp(t), dp(r), dp(b));
  }

  <T extends View> T add(LinearLayout l, T v, int width, int h) {
    return add(l, v, width, h, 0);
  }

  <T extends View> T add(LinearLayout l, T v, int width, int h, float weight) {
    l.addView(v, new LinearLayout.LayoutParams(height(width), height(h), weight));
    return v;
  }

  <T extends View> T append(LinearLayout l, T v) {
    return add(l, v, F, W);
  }

  <T extends View> T fit(LinearLayout l, T v) {
    return add(l, v, W, W);
  }

  <T extends View> T grow(LinearLayout l, T v) {
    return add(l, v, 0, W, 1);
  }

  View space(LinearLayout l, int n) {
    return l.getOrientation() == LinearLayout.HORIZONTAL
        ? add(l, new Space(this), n, 1)
        : add(l, new Space(this), 1, n);
  }

  void flex(LinearLayout l) {
    add(l, new Space(this), 0, 1, 1);
  }

  GradientDrawable bg(int color, int r) {
    return bg(color, r, 0);
  }

  GradientDrawable bg(int color, int r, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(r));
    if (border != 0) d.setStroke(Math.max(1, dp(.8f)), border);
    return d;
  }

  void press(View v, int c, int r, int border, Runnable action) {
    v.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(c == LIME ? 0x35000000 : 0x23ffffff),
            bg(c, r, border),
            bg(FG, r)));
    v.setOnClickListener(clicked -> action.run());
    v.setFocusable(true);
  }

  void tap(View v, Runnable action) {
    press(v, 0, 14, 0, action);
  }

  TextView text(String s, float size, int weight, int color) {
    TextView t = new TextView(this);
    t.setIncludeFontPadding(false);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setTypeface(fonts.get(weight));
    t.setGravity(Gravity.CENTER_VERTICAL);
    t.setLineSpacing(0, 1.08f);
    t.setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE);
    t.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE);
    if (size >= 18) t.setLetterSpacing(-.035f);
    else if (size >= 14) t.setLetterSpacing(-.012f);
    return t;
  }

  TextView single(TextView t) {
    t.setMaxLines(1);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  TextView body(LinearLayout l, String s) {
    TextView t = text(s, 14, 400, DIM);
    t.setLineSpacing(dp(2), 1.12f);
    return append(l, t);
  }

  TextView title(LinearLayout l, String s) {
    return append(l, text(s, 21, 700, FG));
  }

  TextView label(LinearLayout l, String s) {
    TextView t = text(s, 13, 600, DIM);
    pad(t, 1, 0, 1, 9);
    return append(l, t);
  }

  void divider(LinearLayout l, int left) {
    View d = new View(this);
    d.setBackgroundColor(0x18ffffff);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(F, Math.max(1, dp(.55f)));
    p.leftMargin = dp(left);
    l.addView(d, p);
  }

  Bitmap bitmap(String name) {
    if (missing.contains(name)) return null;
    Bitmap bmp = bitmaps.get(name);
    if (bmp != null) return bmp;
    try (InputStream in = getAssets().open(name + ".png")) {
      bmp = BitmapFactory.decodeStream(in);
      if (bmp != null) bitmaps.put(name, bmp);
      return bmp;
    } catch (IOException ex) {
      missing.add(name);
      return null;
    }
  }

  ImageView img(String name) {
    ImageView i = new ImageView(this);
    Bitmap b = bitmap(name);
    if (b != null) i.setImageBitmap(b);
    i.setScaleType(ImageView.ScaleType.FIT_CENTER);
    return i;
  }

  ImageView glyph(String name, int color) {
    ImageView i = img("icons/ui_" + name);
    i.setColorFilter(color, PorterDuff.Mode.SRC_IN);
    return i;
  }

  ImageView icon(LinearLayout l, String name, int size, int tint) {
    return add(l, glyph(name, tint), size, size);
  }

  View appIcon(Entry e, int size) {
    ImageView image = img("icons/" + e.id);
    if (image.getDrawable() != null) return image;
    if (e.launchable != null)
      try {
        image.setImageDrawable(getPackageManager().getApplicationIcon(e.launchable));
        return image;
      } catch (Exception ignored) {
      }
    Bitmap game = bitmap("icons/game_" + e.id);
    if (game != null) {
      image.setImageBitmap(game);
      return image;
    }
    int[] colors = {0xff513fae, 0xff96355c, 0xff0b6260, 0xff4a3e83, 0xff355691, 0xff85402f};
    int c = colors[Math.floorMod(e.id.hashCode(), colors.length)];
    image = glyph(e.game ? "gamepad-2" : "app-window", FG);
    image.setBackground(bg(c, Math.round(size * .26f)));
    pad(image, Math.round(size * .19f), Math.round(size * .19f));
    return image;
  }

  LinearLayout button(String title, String symbol, int color, int tint, Runnable fn) {
    LinearLayout b = row();
    b.setGravity(Gravity.CENTER);
    b.setMinimumHeight(dp(52));
    pad(b, 14, 12);
    if (symbol != null) {
      icon(b, symbol, 21, tint);
      space(b, 9);
    }
    if (title != null) {
      TextView t = text(title, 16, 700, tint);
      t.setGravity(Gravity.CENTER);
      fit(b, t);
    }
    press(b, color, 16, 0, fn);
    return b;
  }

  LinearLayout primary(String title, String icon, Runnable fn) {
    return button(title, icon, LIME, INK, fn);
  }

  LinearLayout secondary(String title, String icon, Runnable fn) {
    return button(title, icon, SOFT, FG, fn);
  }

  ImageView circle(
      String description, String id, int tint, int size, int inset, int color, Runnable fn) {
    ImageView v = glyph(id, tint);
    v.setContentDescription(description);
    press(v, color, size / 2, 0, fn);
    pad(v, inset, inset);
    return v;
  }

  LinearLayout section(LinearLayout l) {
    LinearLayout s = col();
    s.setBackground(bg(PANEL, 19));
    return append(l, s);
  }

  ScrollView scroll() {
    ScrollView s = new ScrollView(this);
    s.setVerticalScrollBarEnabled(false);
    s.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
    return s;
  }

  LinearLayout scrolling(LinearLayout parent) {
    ScrollView s = add(parent, scroll(), F, 0, 1);
    LinearLayout content = col();
    s.addView(content, new FrameLayout.LayoutParams(F, W));
    pad(content, 20, 0, 20, 24);
    return content;
  }

  LinearLayout item(LinearLayout list, String symbol, String name, String hint, Runnable fn) {
    LinearLayout r = row();
    pad(r, 16, 15);
    if (symbol != null) {
      icon(r, symbol, 21, DIM);
      space(r, 14);
    }
    LinearLayout txt = grow(r, col());
    append(txt, text(name, 15.5f, 600, FG));
    if (hint != null && !hint.isEmpty()) {
      space(txt, 4);
      append(txt, text(hint, 13, 400, DIM));
    }
    space(r, 10);
    if (fn != null) {
      icon(r, "chevron-right", 17, MUTED);
      tap(r, fn);
    }
    return append(list, r);
  }

  interface Changed {
    void value(boolean on);
  }

  final class Toggle extends CompoundButton {
    final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF rect = new RectF();

    Toggle(String label, boolean on, Changed fn) {
      super(Ui.this);
      setBackground(null);
      setButtonDrawable((Drawable) null);
      setContentDescription(label);
      setChecked(on);
      setClickable(true);
      setFocusable(true);
      setOnCheckedChangeListener(
          (b, v) -> {
            invalidate();
            fn.value(v);
          });
    }

    @Override
    public CharSequence getAccessibilityClassName() {
      return "android.widget.Switch";
    }

    @Override
    protected void onDraw(Canvas c) {
      float x = getWidth() / 2f, y = getHeight() / 2f;
      rect.set(x - dp(21), y - dp(12), x + dp(21), y + dp(12));
      paint.setColor(isChecked() ? LIME : 0xff41414d);
      c.drawRoundRect(rect, dp(20), dp(20), paint);
      paint.setColor(isChecked() ? INK : 0xffd0d0db);
      c.drawCircle(x + dp(isChecked() ? 9 : -9), y, dp(8.5f), paint);
    }
  }

  void setting(LinearLayout list, String icon, String name, String hint, String key, boolean def) {
    LinearLayout r = item(list, icon, name, hint, null);
    pad(r, 16, 9, 10, 9);
    Toggle sw =
        add(
            r,
            new Toggle(
                name, prefs.getBoolean(key, def), b -> prefs.edit().putBoolean(key, b).apply()),
            52,
            48);
    tap(r, sw::performClick);
  }

  EditText field(String hint, String value, int max) {
    EditText t = new EditText(this);
    t.setSingleLine(true);
    t.setTextColor(FG);
    t.setHintTextColor(MUTED);
    t.setHint(hint);
    t.setTypeface(fonts.get(500));
    t.setTextSize(15);
    t.setMinimumHeight(dp(51));
    t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    t.setFilters(new InputFilter[] {new InputFilter.LengthFilter(max)});
    t.setText(value);
    t.setBackground(bg(BG, 14, EDGE));
    pad(t, 14, 10);
    t.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    return t;
  }

  interface Typed {
    void value(String s);
  }

  void watch(EditText t, Typed on) {
    t.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {}

          public void afterTextChanged(Editable s) {
            on.value(s.toString());
          }
        });
  }

  void toast(String msg) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
  }

  void hideKeyboard() {
    View v = getCurrentFocus();
    if (v != null)
      getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
  }

  void dismiss() {
    if (dialog != null) {
      dialog.dismiss();
      dialog = null;
      sheet = null;
      footer = null;
    }
  }

  void panel(String name) {
    hideKeyboard();
    dismiss();
    Dialog d = new Dialog(this, android.R.style.Theme_Material_Dialog_NoActionBar);
    dialog = d;
    d.setCanceledOnTouchOutside(true);
    Window w = d.getWindow();
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setGravity(Gravity.BOTTOM);
    w.setDimAmount(.65f);
    w.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    w.setWindowAnimations(android.R.style.Animation_Dialog);
    LinearLayout shell = col();
    shell.setBackground(bg(PANEL, 26));
    LinearLayout header = row();
    pad(header, 20, 12, 14, 10);
    grow(header, text(name, 22, 700, FG));
    add(header, circle("Close", "x", DIM, 40, 10, SOFT, this::dismiss), 40, 40);
    append(shell, header);
    ScrollView sc = add(shell, scroll(), F, W, 1);
    sheet = col();
    sc.addView(sheet, new FrameLayout.LayoutParams(F, W));
    pad(sheet, 20, 5, 20, 24);
    footer = append(shell, col());
    d.setContentView(shell);
    d.show();
    int max = Math.min(getResources().getDisplayMetrics().widthPixels, dp(560));
    w.setLayout(max, W);
  }

  void sticky(View action) {
    pad(sheet, 20, 5, 20, 8);
    pad(footer, 20, 10, 20, 20);
    append(footer, action);
  }

  void openLink(String url) {
    try {
      startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
    } catch (Exception e) {
      toast("No app could open this link.");
    }
  }

  void helpBox(LinearLayout l, String icon, String line, int tint) {
    LinearLayout box = row();
    box.setBackground(bg(0x0FFFFFFF, 14));
    pad(box, 14, 13);
    icon(box, icon, 20, tint);
    space(box, 11);
    TextView t = text(line, 13, 500, FG);
    t.setLineSpacing(dp(1.5f), 1.1f);
    grow(box, t);
    append(l, box);
  }

  @Override
  protected void onDestroy() {
    dismiss();
    main.removeCallbacksAndMessages(null);
    super.onDestroy();
  }
}
