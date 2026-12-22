package com.asoft.ios;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * iOS 27's display, from its card's menu: the screen iOS is drawn for and the size of its interface on it, with how
 * sharply it is drawn (HostedDisplay, HostedPrefs), on one page in the home screen's look. A choice is kept when it is
 * tapped and used by the next start; what that start will draw is always in view (a bar along the bottom, or a card
 * beside the choices on a screen from 720 dp wide, a foldable's inner one), so there is nothing to save or confirm.
 * <p>
 * The screen size is automatic or the user's own: two stops, and under the second two number fields whose size is
 * taken only once it can be used. The UI size is a row of stops; a UI size that this screen cannot use stays chosen
 * (it holds on a foldable's other screen) and keeps an outline while the one in use is filled. The sharper picture
 * (the quality's full) is a switch in the UI size's group, because it depends on it: under 100 % there is none.
 * <p>
 * A fold or an unfold recreates the page for the other screen; the two fields' text and state come along.
 */
public class HostedDisplayActivity extends Activity {
    /** The width from which the choices sit beside the head and the result, and the one from which a single column stops growing. */
    private static final int WIDE_DP = 720, COLUMN_FROM_DP = 600;
    private static final long POLL_MS = 1500;
    private static final int WELL = 0xff0a0a0c, EDGE = 0xff6e6e73, INK = 0xff0b0b0d;
    private static final String KEY_OPEN = "editor-open", KEY_W = "editor-w", KEY_H = "editor-h", KEY_TRIED = "editor-tried";

    /** A stop of a row of stops: the one a start uses, the chosen one where this screen cannot use it, one it cannot use, any other. */
    private static final int IN_USE = 0, REPLACED = 1, UNUSABLE = 2, NORMAL = 3;

    private static final String SUB = "The screen iOS 27 is drawn for and how large things are on it. What you choose is kept at once "
            + "and used the next time iOS 27 starts.",
            RUNNING = "iOS 27 is running and keeps the screen it started with. Turn it off and start it again to use what is set here.",
            SIZE_FOOT = "Automatic fits the screen in use when iOS 27 starts, so on a folding phone it fills the open or the folded "
                    + "screen. A custom size keeps its shape and is shown as large as it fits.",
            ZOOM_FOOT = "iOS measures its screen in points. A smaller UI size gives it more points on the same screen: everything is "
                    + "drawn smaller and more fits.",
            SHARP_ON = "Three pixels for each point, as an iPhone has. The phone runs warmer.",
            SHARP_OFF = "Off: two pixels for each point, scaled up. The phone stays cooler.",
            SHARP_NONE = "Only at 100 % and 125 %. Under that, iOS 27 always draws two pixels for each point.",
            TWO_COLUMNS = "Wide enough for iOS apps such as Settings to show two columns.";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            showRunning();
            ui.postDelayed(this, POLL_MS);
        }
    };

    private FrameLayout frame;
    /** The shape the page was built for (shapeOf), and whether that is the two columns. */
    private int built = -1;
    private boolean wide;
    /** The two fields of a custom size: the user is at them (their text is the user's, not the kept size's), what is in them, and whether "Use it" was tried (errors show only after that). */
    private boolean editorOpen, tried;
    private String typedW = "", typedH = "";

    private LinearLayout sizeGroup, zoomGroup;
    private TextView notice, defaults, sumMain, sumDetail, sumFallback, editorHelp, useIt;
    private View sumText;
    private Shape shape;
    private EditText widthField, heightField;
    private String shownMain = "";

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        DevNight.apply(this);
        if (saved != null) {
            editorOpen = saved.getBoolean(KEY_OPEN);
            tried = saved.getBoolean(KEY_TRIED);
            typedW = saved.getString(KEY_W, "");
            typedH = saved.getString(KEY_H, "");
        }
        // the insets (the bars, and the keyboard: adjustResize) are this frame's padding, so its children keep their own
        frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        frame.setFitsSystemWindows(true);
        setContentView(frame);
        build(getResources().getConfiguration().screenWidthDp);
        // the window's own width decides: after an unfold Android may show this page on the other screen before its
        // configuration says so (seen on a Z Fold 7: the narrow page stretched over the inner screen)
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int widthDp = Math.round((r - l) / getResources().getDisplayMetrics().density);
            if (widthDp > 0 && shapeOf(widthDp) != built) {
                frame.post(() -> {
                    build(widthDp);
                    renderAll();
                    showRunning();
                });
            }
        });
    }

    /** The page's three shapes by the window's width: one column, one column that stops growing, two columns. */
    private static int shapeOf(int widthDp) {
        return widthDp >= WIDE_DP ? 2 : widthDp >= COLUMN_FROM_DP ? 1 : 0;
    }

    private void build(int widthDp) {
        built = shapeOf(widthDp);
        wide = built == 2;
        shownMain = "";
        frame.removeAllViews();
        if (wide) {
            buildWide(frame, widthDp);
        } else {
            buildNarrow(frame, widthDp);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(KEY_OPEN, editorOpen);
        out.putBoolean(KEY_TRIED, tried);
        out.putString(KEY_W, typedW);
        out.putString(KEY_H, typedH);
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderAll();
        showRunning();
        ui.postDelayed(poll, POLL_MS);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(poll);
        super.onPause();
    }

    // -- the page

    /** One column: the head and the choices scroll, what the next start draws stays along the bottom (above the keyboard too). */
    private void buildNarrow(FrameLayout frame, int widthDp) {
        LinearLayout root = column();
        frame.addView(root, new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroll = scroll();
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout box = column();
        box.setPadding(dp(16), dp(10), dp(16), dp(28));
        scroll.addView(box, widthDp >= COLUMN_FROM_DP ? new FrameLayout.LayoutParams(dp(560), -2, Gravity.CENTER_HORIZONTAL)
                : new FrameLayout.LayoutParams(-1, -2));
        head(box);
        choices(box);
        root.addView(summaryBar(), new LinearLayout.LayoutParams(-1, -2));
    }

    /** Two columns: the head and what the next start draws on the left, the choices on the right; 920 dp at most, in the middle. */
    private void buildWide(FrameLayout frame, int widthDp) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(16), 0, dp(16), 0);
        frame.addView(root, new FrameLayout.LayoutParams(widthDp > 952 ? dp(952) : -1, -1, Gravity.CENTER_HORIZONTAL));

        ScrollView left = scroll();
        root.addView(left, new LinearLayout.LayoutParams(dp(312), -1));
        LinearLayout l = column();
        l.setPadding(0, dp(10), 0, dp(20));
        left.addView(l, new FrameLayout.LayoutParams(-1, -2));
        head(l);
        l.addView(summaryCard(), Ui.top(dp(20)));

        ScrollView right = scroll();
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1f);
        rp.leftMargin = dp(28);
        root.addView(right, rp);
        LinearLayout r = column();
        r.setPadding(0, dp(10), 0, dp(28));
        right.addView(r, new FrameLayout.LayoutParams(-1, -2));
        choices(r);
    }

    private void head(LinearLayout to) {
        TextView back = Ui.link(this, getString(R.string.common_home_back), Ui.LINK, v -> finish());
        back.setPadding(dp(4), 0, dp(12), 0);
        back.setMinHeight(dp(48));
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setContentDescription("Back to the home screen");
        to.addView(back, new LinearLayout.LayoutParams(-2, -2));

        TextView title = Ui.text(this, to, "iOS 27 display", 25, Ui.TEXT);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setLetterSpacing(-0.01f);
        title.setPadding(dp(4), dp(6), dp(4), 0);
        title.setAccessibilityHeading(true);

        TextView sub = Ui.text(this, to, SUB, 14, Ui.DIM);
        sub.setLineSpacing(dp(1.5f), 1f);
        sub.setPadding(dp(4), dp(8), dp(4), 0);

        notice = Ui.text(this, to, RUNNING, 14, Ui.ORANGE);
        notice.setLineSpacing(dp(1.5f), 1f);
        notice.setPadding(dp(16), dp(12), dp(16), dp(12));
        notice.setBackground(Ui.round(this, 0xff241b0b, 18));
        notice.setLayoutParams(Ui.top(dp(14)));
        notice.setVisibility(View.GONE);
    }

    /** The settings, each a heading and a group. A later setting that changes what these mean goes above them. */
    private void choices(LinearLayout to) {
        heading(to, "Screen size");
        sizeGroup = group(to);
        foot(to, SIZE_FOOT);
        heading(to, "UI size");
        zoomGroup = group(to);
        foot(to, ZOOM_FOOT);

        defaults = Ui.link(this, "Back to the defaults", Ui.LINK, v -> toDefaults());
        defaults.setPadding(dp(18), 0, dp(12), 0);
        defaults.setMinHeight(dp(48));
        defaults.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(14);
        to.addView(defaults, lp);
    }

    /** What the next start draws, along the bottom of a narrow screen: the screen's shape, iOS's points, and one line on the pixels. */
    private View summaryBar() {
        LinearLayout bar = column();
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        bar.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.75f))));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(0xff111113);
        row.setPadding(dp(16), dp(10), dp(16), dp(12));
        bar.addView(row, new LinearLayout.LayoutParams(-1, -2));

        shape = new Shape(this, false);
        row.addView(shape, new LinearLayout.LayoutParams(dp(40), dp(52)));
        LinearLayout col = column();
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = dp(14);
        row.addView(col, cp);
        Ui.text(this, col, "At the next start", 12, Ui.DIM).setTypeface(Ui.MEDIUM);
        sumMain = Ui.text(this, col, "", 17, Ui.TEXT);
        sumMain.setTypeface(Ui.MEDIUM);
        sumMain.setPadding(0, dp(1), 0, 0);
        sumDetail = Ui.text(this, col, "", 12.5f, Ui.DIM);
        sumDetail.setPadding(0, dp(1), 0, 0);
        sumDetail.setMaxLines(2);
        col.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sumText = col;
        return bar;
    }

    /** The same as a card, beside the choices of a wide screen: the shape large enough to show how much fits. */
    private View summaryCard() {
        LinearLayout card = column();
        card.setBackground(surface());
        card.setPadding(dp(18), dp(16), dp(18), dp(18));
        Ui.text(this, card, "At the next start", 13, Ui.DIM).setTypeface(Ui.MEDIUM);
        shape = new Shape(this, true);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(220));
        sp.topMargin = dp(16);
        sp.bottomMargin = dp(16);
        card.addView(shape, sp);
        sumMain = Ui.text(this, card, "", 22, Ui.TEXT);
        sumMain.setTypeface(Ui.MEDIUM);
        sumDetail = Ui.text(this, card, "", 13.5f, Ui.DIM);
        sumDetail.setLineSpacing(dp(1.5f), 1f);
        sumDetail.setPadding(0, dp(5), 0, 0);
        sumFallback = Ui.text(this, card, "", 13.5f, Ui.ORANGE);
        sumFallback.setLineSpacing(dp(1.5f), 1f);
        sumFallback.setPadding(0, dp(8), 0, 0);
        sumFallback.setVisibility(View.GONE);
        card.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sumText = card;
        return card;
    }

    // -- its parts, as the home screen draws them

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private ScrollView scroll() {
        ScrollView s = new ScrollView(this);
        s.setVerticalScrollBarEnabled(false);
        return s;
    }

    /** The home screen's surface of a group (MainActivity.surface). */
    private GradientDrawable surface() {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xff19191c, 0xff111113});
        g.setCornerRadius(dp(22));
        g.setStroke(Math.max(1, dp(0.75f)), Ui.LINE);
        return g;
    }

    private void heading(LinearLayout to, String s) {
        TextView t = Ui.text(this, to, s, 13, Ui.DIM);
        t.setTypeface(Ui.MEDIUM);
        t.setPadding(dp(18), dp(30), dp(18), dp(10));
        t.setAccessibilityHeading(true);
    }

    private LinearLayout group(LinearLayout to) {
        LinearLayout g = column();
        g.setBackground(surface());
        g.setClipToOutline(true);
        to.addView(g, new LinearLayout.LayoutParams(-1, -2));
        return g;
    }

    private void foot(LinearLayout to, String s) {
        TextView t = Ui.text(this, to, s, 12.5f, Ui.DIM);
        t.setLineSpacing(dp(1.5f), 1f);
        t.setPadding(dp(18), dp(10), dp(18), 0);
    }

    private void hairline(LinearLayout group, int topDp) {
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.75f)));
        lp.leftMargin = dp(18);
        lp.topMargin = dp(topDp);
        group.addView(line, lp);
    }

    /** Tells a screen reader that @v is one choice of several and whether it is the chosen one. */
    private static void radio(View v, String describe, boolean checked) {
        v.setContentDescription(describe);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(checked);
            }
        });
    }

    private static String lowerFirst(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    // -- what is set, and what a start makes of it

    private String size() {
        return HostedPrefs.displaySize(this);
    }

    private HostedDisplay.Plan plan() {
        return HostedDisplay.plan(size(), HostedPrefs.displayZoom(this), HostedPrefs.renderFast(this), HostedDisplay.panel(this));
    }

    private void renderAll() {
        renderSizes();
        renderRest();
    }

    /** Everything but the size list (which holds the two fields: a tap on a stop must not take the text being typed). */
    private void renderRest() {
        renderZoom();
        renderSummary();
        boolean usual = HostedDisplay.AUTO.equals(size()) && HostedPrefs.displayZoom(this) == HostedDisplay.ZOOM_AUTO
                && HostedPrefs.renderFast(this);
        defaults.setVisibility(usual ? View.GONE : View.VISIBLE);
    }

    private void showRunning() {
        notice.setVisibility(HostedService.running() ? View.VISIBLE : View.GONE);
    }

    private void toDefaults() {
        HostedPrefs.setDisplaySize(this, HostedDisplay.AUTO);
        HostedPrefs.setDisplayZoom(this, HostedDisplay.ZOOM_AUTO);
        HostedPrefs.setRenderFast(this, true);
        closeEditor();
        renderAll();
    }

    // -- the screen size

    /** Automatic or custom: two stops; under them the screen automatic means now, or the custom size's two fields. */
    private void renderSizes() {
        sizeGroup.removeAllViews();
        widthField = null;
        heightField = null;
        final String kept = size();
        boolean own = !HostedDisplay.AUTO.equals(kept);
        // custom is shown as soon as it is asked for; it is kept only once a size was used
        boolean custom = own || editorOpen;
        LinearLayout track = track(sizeGroup);
        stop(track, "Automatic", custom ? NORMAL : IN_USE, true, false, "Automatic", !own, v -> choose(HostedDisplay.AUTO));
        stop(track, "Custom", custom ? IN_USE : NORMAL, false, true, own ? "Custom, " + HostedDisplay.sizeName(kept) : "Custom", own,
                v -> openCustom());
        if (custom) {
            if (!editorOpen) {
                int[] k = HostedDisplay.parseSize(kept);
                typedW = String.valueOf(k[0]);
                typedH = String.valueOf(k[1]);
            }
            editor();
            return;
        }
        hairline(sizeGroup, 14);
        int[] screen = HostedDisplay.panel(this);
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(18), dp(12), dp(16), dp(12));
        r.setMinimumHeight(dp(54));
        Ui.text(this, r, "This screen", 16, Ui.TEXT).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.text(this, r, screen == null ? "Read when iOS 27 starts" : screen[0] + " × " + screen[1], 15, Ui.DIM)
                .setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        sizeGroup.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    private void choose(String size) {
        if (size.equals(size()) && !editorOpen) {
            return;
        }
        HostedPrefs.setDisplaySize(this, size);
        closeEditor();
        renderAll();
    }

    // -- a size of the user's own

    /** The two fields under the stops: width, height, "Use it", and a line that is the hint until a try fails. */
    private void editor() {
        LinearLayout ed = column();
        ed.setPadding(dp(18), dp(14), dp(16), dp(14));
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.HORIZONTAL);
        fields.setGravity(Gravity.CENTER_VERTICAL);
        ed.addView(fields, new LinearLayout.LayoutParams(-1, -2));

        widthField = field("Width", "Width in pixels", typedW, EditorInfo.IME_ACTION_NEXT);
        heightField = field("Height", "Height in pixels", typedH, EditorInfo.IME_ACTION_DONE);
        heightField.setOnEditorActionListener((v, id, e) -> {
            if (id != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            useTyped();
            return true;
        });
        fields.addView(widthField, new LinearLayout.LayoutParams(dp(96), dp(48)));
        TextView x = new TextView(this);
        x.setText("×");
        x.setTextSize(16);
        x.setTextColor(Ui.DIM);
        x.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.leftMargin = dp(10);
        xp.rightMargin = dp(10);
        fields.addView(x, xp);
        fields.addView(heightField, new LinearLayout.LayoutParams(dp(96), dp(48)));
        fields.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        useIt = Ui.capsule(this, "Use it", false, v -> useTyped());
        useIt.setMinHeight(dp(48));
        useIt.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30000000), Ui.round(this, Ui.TEXT, 24), Ui.round(this, Color.WHITE, 24)));
        fields.addView(useIt, new LinearLayout.LayoutParams(-2, -2));

        editorHelp = Ui.text(this, ed, "", 12.5f, Ui.DIM);
        editorHelp.setPadding(0, dp(8), 0, 0);
        editorHelp.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        sizeGroup.addView(ed, new LinearLayout.LayoutParams(-1, -2));

        TextWatcher typing = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                typedW = widthField.getText().toString();
                typedH = heightField.getText().toString();
                editorOpen = true;
                editorState();
            }
        };
        widthField.addTextChangedListener(typing);
        heightField.addTextChangedListener(typing);
        editorState();
    }

    private EditText field(String hint, String describe, String text, int action) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setSelection(e.getText().length());
        e.setHint(hint);
        e.setHintTextColor(Ui.DIM);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(16);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, 0, 0, 0);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setFilters(new InputFilter[] {new InputFilter.LengthFilter(4)});
        e.setSingleLine(true);
        e.setImeOptions(action);
        e.setContentDescription(describe);
        e.setOnFocusChangeListener((v, focus) -> editorState());
        return e;
    }

    private Drawable fieldEdge(boolean focused, boolean wrong) {
        GradientDrawable g = Ui.round(this, WELL, 12);
        g.setStroke(dp(wrong || focused ? 1.2f : 1f), wrong ? Ui.RED : focused ? EDGE : Ui.LINE);
        return g;
    }

    /**
     * The fields' look for what is in them: "Use it" only with both filled and a size that is not the kept one already;
     * what is wrong only after a try, then with every key.
     */
    private void editorState() {
        if (widthField == null || heightField == null) {
            return;
        }
        boolean own = !HostedDisplay.AUTO.equals(size());
        int[] typed = HostedDisplay.typedSize(typedW, typedH);
        boolean filled = !typedW.isEmpty() && !typedH.isEmpty();
        boolean news = filled && !(typed != null && HostedDisplay.sizeText(typed[0], typed[1]).equals(size()));
        useIt.setEnabled(news);
        useIt.setAlpha(news ? 1f : 0.35f);
        String wrong = tried && filled ? HostedDisplay.typedError(typedW, typedH) : null;
        editorHelp.setText(wrong != null ? wrong : own ? HostedDisplay.TYPED_HINT : HostedDisplay.TYPED_HINT + " Automatic stays until you use one.");
        editorHelp.setTextColor(wrong == null ? Ui.DIM : Ui.RED);
        widthField.setBackground(fieldEdge(widthField.hasFocus(), wrong != null));
        heightField.setBackground(fieldEdge(heightField.hasFocus(), wrong != null));
    }

    /** The Custom stop: the two fields, empty unless a custom size is kept, with the keyboard at the width. */
    private void openCustom() {
        if (widthField == null) {
            typedW = "";
            typedH = "";
            tried = false;
            editorOpen = true;
            renderSizes();
        }
        final EditText first = widthField;
        first.requestFocus();
        first.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.showSoftInput(first, InputMethodManager.SHOW_IMPLICIT);
        });
        // once the keyboard is up: the fields and the line under them into view
        first.postDelayed(() -> first.requestRectangleOnScreen(new Rect(0, -dp(76), first.getWidth(), first.getHeight() + dp(48))), 350);
    }

    private void closeEditor() {
        editorOpen = false;
        tried = false;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(getWindow().getDecorView().getWindowToken(), 0);
    }

    /** "Use it", or the keyboard's Done: the typed size becomes the kept one when it can be used, upright. */
    private void useTyped() {
        if (typedW.isEmpty() || typedH.isEmpty()) {
            return;
        }
        tried = true;
        int[] s = HostedDisplay.typedSize(typedW, typedH);
        if (s == null) {
            editorState();
            return;
        }
        boolean sideways = Integer.parseInt(typedW.trim()) > Integer.parseInt(typedH.trim());
        HostedPrefs.setDisplaySize(this, HostedDisplay.sizeText(s[0], s[1]));
        closeEditor();
        renderAll();
        if (sideways) {
            Toast.makeText(this, "Turned upright: " + s[0] + " × " + s[1], Toast.LENGTH_SHORT).show();
        }
    }

    // -- rows of stops, and the UI size with its sharper picture

    private LinearLayout track(LinearLayout group) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setBackground(Ui.round(this, WELL, 24));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.setMargins(dp(14), dp(14), dp(14), 0);
        group.addView(t, lp);
        return t;
    }

    /** One stop: the whole 48 dp cell takes the tap, its capsule is drawn 4 dp inside the track. */
    private void stop(LinearLayout track, String text, int state, boolean first, boolean last, String describe, boolean checked,
            View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(15);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(state == IN_USE ? INK : state == NORMAL ? Ui.TEXT : Ui.DIM);
        if (state == IN_USE) {
            t.setTypeface(Ui.MEDIUM);
        }
        GradientDrawable capsule = null;
        if (state == IN_USE) {
            capsule = Ui.round(this, Ui.TEXT, 20);
        } else if (state == REPLACED) {
            capsule = Ui.round(this, Color.TRANSPARENT, 20);
            capsule.setStroke(dp(1.2f), EDGE);
        }
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(state == IN_USE ? 0x30000000 : 0x28ffffff), capsule,
                Ui.round(this, Color.WHITE, 20));
        t.setBackground(new InsetDrawable(ripple, dp(first ? 4 : 2), dp(4), dp(last ? 4 : 2), dp(4)));
        t.setOnClickListener(l);
        radio(t, describe, checked);
        track.addView(t, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    private void renderZoom() {
        zoomGroup.removeAllViews();
        HostedDisplay.Plan p = plan();
        int stored = HostedPrefs.displayZoom(this);
        boolean byHand = stored != HostedDisplay.ZOOM_AUTO;
        // not chosen by hand: the size the start picks for this screen counts as the selected one
        int chosen = byHand ? stored : p.zoom;
        int[] panel = {p.panelW, p.panelH};
        LinearLayout track = track(zoomGroup);
        int[] zooms = HostedDisplay.ZOOMS;
        for (int i = 0; i < zooms.length; i++) {
            final int z = zooms[i];
            int state = z == p.zoom ? IN_USE : z == chosen ? REPLACED : !HostedDisplay.usable(panel, z) ? UNUSABLE : NORMAL;
            int[] points = HostedDisplay.pointsAt(panel, z);
            stop(track, z + " %", state, i == 0, i == zooms.length - 1,
                    z + " %, " + HostedDisplay.zoomName(z) + ", " + points[0] + " × " + points[1] + " points"
                            + (state == REPLACED ? ", chosen, not used on this screen" : ""),
                    z == chosen, v -> {
                        HostedPrefs.setDisplayZoom(this, z);
                        renderRest();
                    });
        }

        LinearLayout ends = new LinearLayout(this);
        ends.setOrientation(LinearLayout.HORIZONTAL);
        ends.setPadding(dp(24), dp(6), dp(24), 0);
        ends.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        Ui.text(this, ends, "Larger", 12.5f, Ui.DIM).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.text(this, ends, "More fits", 12.5f, Ui.DIM).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        zoomGroup.addView(ends, new LinearLayout.LayoutParams(-1, -2));
        hairline(zoomGroup, 12);

        String note = chosen != p.zoom ? chosen + " % would leave iOS too few points on this screen, so " + p.zoom + " % is used here."
                : !byHand && p.zoom < HostedDisplay.DEFAULT_ZOOM ? "100 % would give iOS under " + HostedDisplay.DEFAULT_MIN_POINTS_W
                        + " points of width on this screen, narrower than any iPhone, so " + p.zoom + " % is used until you choose one."
                : p.pointsW >= HostedDisplay.TWO_COLUMN_POINTS_W ? TWO_COLUMNS : null;
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(18), dp(12), dp(16), dp(note == null ? 12 : 8));
        r.setMinimumHeight(dp(54));
        Ui.text(this, r, HostedDisplay.zoomName(p.zoom), 16, Ui.TEXT).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.text(this, r, p.pointsW + " × " + p.pointsH + " points", 15, Ui.DIM).setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        zoomGroup.addView(r, new LinearLayout.LayoutParams(-1, -2));
        if (note != null) {
            Ui.text(this, zoomGroup, note, 13, chosen != p.zoom ? Ui.ORANGE : Ui.DIM).setPadding(dp(18), 0, dp(16), dp(14));
        }
        sharper(p);
    }

    /**
     * The sharper picture, the last row of the UI size's group: the quality's full as a switch. Under 100 % it is off
     * and cannot be tapped (two pixels a point either way), and the kept choice comes back with 100 % or 125 %.
     */
    private void sharper(HostedDisplay.Plan p) {
        hairline(zoomGroup, 0);
        final boolean can = p.zoom >= HostedDisplay.DEFAULT_ZOOM, sharp = !HostedPrefs.renderFast(this);
        String says = !can ? SHARP_NONE : sharp ? SHARP_ON : SHARP_OFF;
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(18), dp(12), dp(16), dp(13));
        r.setMinimumHeight(dp(54));
        LinearLayout col = column();
        Ui.text(this, col, HostedDisplay.SHARPER, 16, can ? Ui.TEXT : Ui.DIM);
        TextView under = Ui.text(this, col, says, 13, Ui.DIM);
        under.setLineSpacing(dp(1.5f), 1f);
        under.setPadding(0, dp(2), 0, 0);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(dp(52), dp(32));
        tp.leftMargin = dp(14);
        r.addView(new Toggle(this, can && sharp, can), tp);
        if (can) {
            TypedValue tv = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            r.setBackgroundResource(tv.resourceId);
            r.setOnClickListener(v -> {
                HostedPrefs.setRenderFast(this, sharp);
                renderRest();
            });
        }
        r.setContentDescription(HostedDisplay.SHARPER + ". " + says);
        r.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.Switch");
                info.setCheckable(true);
                info.setChecked(can && sharp);
                info.setEnabled(can);
            }
        });
        zoomGroup.addView(r, new LinearLayout.LayoutParams(-1, -2));
    }

    // -- what the next start draws

    private void renderSummary() {
        HostedDisplay.Plan p = plan();
        String size = size();
        int[] screen = HostedDisplay.panel(this);
        String main = p.pointsW + " × " + p.pointsH + " points";
        sumMain.setText(main);
        if (!shownMain.isEmpty() && !main.equals(shownMain)) {
            // the one sign that a tap changed something: the new points come up from dim
            sumMain.setAlpha(0.35f);
            sumMain.animate().alpha(1f).setDuration(200).start();
        }
        shownMain = main;
        if (wide) {
            sumDetail.setText(HostedDisplay.longDetail(p, size, screen));
            sumFallback.setText(p.fallback() ? HostedDisplay.fallbackLine(p) + "." : "");
            sumFallback.setVisibility(p.fallback() ? View.VISIBLE : View.GONE);
        } else {
            sumDetail.setText(HostedDisplay.shortDetail(p, size));
            sumDetail.setTextColor(p.fallback() ? Ui.ORANGE : Ui.DIM);
        }
        shape.show(screen != null ? screen : new int[] {p.panelW, p.panelH}, p);
        sumText.setContentDescription("At the next start: " + main + ", " + lowerFirst(HostedDisplay.shortDetail(p, size)));
    }

    /** A switch as the page draws it: light with a dark knob when on, an outline with a dim knob when off, faint when it cannot be used. */
    private static final class Toggle extends View {
        private final boolean on;
        private final float d;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Toggle(Context c, boolean on, boolean usable) {
            super(c);
            this.on = on;
            d = c.getResources().getDisplayMetrics().density;
            setAlpha(usable ? 1f : 0.4f);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), half = d * 0.6f, knob = h / 2 - 5 * d;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? Ui.TEXT : WELL);
            canvas.drawRoundRect(half, half, w - half, h - half, h / 2, h / 2, paint);
            if (!on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.2f * d);
                paint.setColor(EDGE);
                canvas.drawRoundRect(half, half, w - half, h - half, h / 2, h / 2, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(on ? INK : Ui.DIM);
            canvas.drawCircle(on ? w - h / 2 : h / 2, h / 2, knob, paint);
        }
    }

    /**
     * The next start's picture as a shape: the screen the app is on, and in it the screen iOS is drawn for (the same
     * outline when it fills it). The tall one of a wide page also draws a list in iOS's points, finer as the UI size
     * shrinks, so "more fits" is seen and not only read.
     */
    private static final class Shape extends View {
        private final boolean tall;
        private final float d;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int[] screen;
        private HostedDisplay.Plan plan;

        Shape(Context c, boolean tall) {
            super(c);
            this.tall = tall;
            d = c.getResources().getDisplayMetrics().density;
            fill.setStyle(Paint.Style.FILL);
            edge.setStyle(Paint.Style.STROKE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(int[] screen, HostedDisplay.Plan plan) {
            this.screen = screen;
            this.plan = plan;
            invalidate();
        }

        /** A @w x @h shape as large as it fits into @boxW x @boxH, around (@cx, @cy). */
        private static RectF fit(float w, float h, float boxW, float boxH, float cx, float cy) {
            float k = Math.min(boxW / w, boxH / h);
            return new RectF(cx - w * k / 2, cy - h * k / 2, cx + w * k / 2, cy + h * k / 2);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (screen == null || plan == null || getWidth() <= 2 * d || getHeight() <= 2 * d) {
                return;
            }
            RectF s = fit(screen[0], screen[1], getWidth() - 2 * d, getHeight() - 2 * d, getWidth() / 2f, getHeight() / 2f);
            RectF p = fit(plan.panelW, plan.panelH, s.width(), s.height(), s.centerX(), s.centerY());
            float r = Math.min((tall ? 12 : 4) * d, p.width() / 5);
            if (s.width() - p.width() > d / 2 || s.height() - p.height() > d / 2) {
                fill.setColor(WELL);
                canvas.drawRoundRect(s, r, r, fill);
                edge.setColor(0xff3a3a3e);
                edge.setStrokeWidth(d);
                canvas.drawRoundRect(s, r, r, edge);
            }
            fill.setColor(0xff1f1f23);
            canvas.drawRoundRect(p, r, r, fill);
            edge.setColor(Ui.TEXT);
            edge.setStrokeWidth((tall ? 1.5f : 1.25f) * d);
            canvas.drawRoundRect(p, r, r, edge);
            if (!tall) {
                return;
            }
            // a title and rows, measured in iOS's points
            float k = p.width() / plan.pointsW;
            fill.setColor(0xff48484c);
            canvas.drawRoundRect(p.left + 16 * k, p.top + 64 * k, p.left + 166 * k, p.top + 86 * k, 11 * k, 11 * k, fill);
            fill.setColor(0xff2c2c30);
            for (float y = p.top + 110 * k; y + 34 * k <= p.bottom - 20 * k; y += 44 * k) {
                canvas.drawRoundRect(p.left + 16 * k, y, p.right - 16 * k, y + 34 * k, 8 * k, 8 * k, fill);
            }
        }
    }
}
