package studio;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.List;

abstract class Controls extends Activity {
  static final int DARK = 0xff121c27,
      PANEL = 0xff1b2938,
      TILE = 0xff293b4d,
      TEXT = 0xffeff5fb,
      MUTED = 0xffb4c9d8,
      MINT = 0xff75e3bc;
  static final int MATCH = -1, WRAP = -2;

  interface Action {
    void run() throws Exception;
  }

  void safe(Action a) {
    try {
      a.run();
    } catch (Exception e) {
      error(e);
    }
  }

  void error(Throwable e) {
    message(e.getMessage() == null ? "Invalid or incomplete data" : e.getMessage());
  }

  void message(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  int dp(float v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(boolean row) {
    LinearLayout l = new LinearLayout(this);
    l.setOrientation(row ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    l.setGravity(row ? Gravity.CENTER_VERTICAL : Gravity.START);
    return l;
  }

  TextView label(String s, int color, int size) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextColor(color);
    v.setTextSize(size);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setPadding(dp(8), dp(4), dp(8), dp(4));
    return v;
  }

  void tint(View v, int color) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(9));
    v.setBackground(new android.graphics.drawable.InsetDrawable(bg, dp(2)));
  }

  TextView button(String title, boolean on, Action action) {
    TextView v = label(title, on ? DARK : TEXT, 14);
    v.setTypeface(Typeface.DEFAULT_BOLD);
    v.setGravity(Gravity.CENTER);
    v.setMinWidth(dp(48));
    v.setMinHeight(dp(48));
    v.setMaxLines(2);
    v.setEllipsize(TextUtils.TruncateAt.END);
    tint(v, on ? MINT : TILE);
    v.setPadding(dp(9), 0, dp(9), 0);
    v.setOnClickListener(q -> safe(action));
    v.setOnTouchListener(
        (q, e) -> {
          q.setAlpha(e.getActionMasked() == MotionEvent.ACTION_DOWN ? .66f : 1);
          return false;
        });
    return v;
  }

  void stretch(LinearLayout row, View v) {
    row.addView(v, new LinearLayout.LayoutParams(0, dp(48), 1));
  }

  ScrollView scroll(View v) {
    ScrollView sv = new ScrollView(this);
    sv.addView(v);
    return sv;
  }

  HorizontalScrollView strip(View v) {
    HorizontalScrollView sv = new HorizontalScrollView(this);
    sv.addView(v);
    sv.setHorizontalScrollBarEnabled(false);
    return sv;
  }

  void menu(String title, List<String> options, java.util.function.IntConsumer click) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setItems(options.toArray(new String[0]), (d, i) -> safe(() -> click.accept(i)))
        .setNegativeButton("Close", null)
        .show();
  }

  void confirm(String title, String details, Action a) {
    new AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(details)
        .setNegativeButton("Cancel", null)
        .setPositiveButton("Continue", (d, i) -> safe(a))
        .show();
  }

  class Form {
    LinearLayout body = box(false);

    Form() {
      body.setPadding(dp(16), dp(8), dp(16), dp(8));
    }

    EditText field(String key, String value, boolean multiline) {
      body.addView(label(key, MINT, 13));
      EditText input = new EditText(Controls.this);
      input.setText(value);
      input.setSingleLine(!multiline);
      input.setMinHeight(dp(48));
      body.addView(input);
      return input;
    }

    EditText number(String key, Number v) {
      EditText input = field(key, v.toString(), false);
      input.setInputType(
          InputType.TYPE_CLASS_NUMBER
              | InputType.TYPE_NUMBER_FLAG_DECIMAL
              | InputType.TYPE_NUMBER_FLAG_SIGNED);
      return input;
    }

    Spinner choice(String title, List<String> options, int current) {
      body.addView(label(title, MINT, 13));
      Spinner s = new Spinner(Controls.this);
      s.setAdapter(
          new ArrayAdapter<>(
              Controls.this, android.R.layout.simple_spinner_dropdown_item, options));
      s.setSelection(Math.max(0, current));
      body.addView(s, MATCH, dp(48));
      return s;
    }

    CheckBox toggle(String title, boolean value) {
      CheckBox c = new CheckBox(Controls.this);
      c.setText(title);
      c.setChecked(value);
      body.addView(c, MATCH, dp(48));
      return c;
    }

    void show(String title, Action save) {
      AlertDialog d =
          new AlertDialog.Builder(Controls.this)
              .setTitle(title)
              .setView(scroll(body))
              .setNegativeButton("Cancel", null)
              .setPositiveButton("Apply", null)
              .show();
      d.getButton(-1)
          .setOnClickListener(
              v ->
                  safe(
                      () -> {
                        save.run();
                        d.dismiss();
                      }));
    }
  }

  static String value(EditText v) {
    return v.getText().toString();
  }

  static float decimal(EditText v) {
    return Float.parseFloat(value(v));
  }

  static int integer(EditText v) {
    return Integer.parseInt(value(v));
  }
}
