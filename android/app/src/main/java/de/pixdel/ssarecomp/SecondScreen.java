package de.pixdel.ssarecomp;

import android.app.Presentation;
import de.pixdel.coreoflight.R;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The portal on a second screen (the Ayn Thor's lower one), as the game's portal menu (Start + Select) has it: its
 * tabs (Recent, Favourites, one per game), a game tab's elements as the game's own symbols, and in each element
 * its characters in the menu's order. A character with several versions (Eye-Brawl, Series 2, LightCore...) is one
 * card; a tap shows its versions to pick from. A tap on a single version, or on a Recent entry, puts it on the
 * portal for player 1, as the portal menu's quick swap does; what is on the portal now is framed. A Recent entry
 * held asks to go: a tap on it then takes it out of the list, a tap anywhere else keeps it. The list and
 * pictures come from the game (skylanders-portal portal_menu.cpp "Second screen", SecondScreenLibrary).
 *
 * The window never takes the focus (FLAG_NOT_FOCUSABLE): a controller keeps playing the game on the main screen
 * while the second one is tapped. Off with second_screen_portal = false, also while the game runs
 * (SSAActivity.setSecondScreen).
 */
final class SecondScreen {
    private static final String TAG = "SSARecomp";

    private static native String nativeSecondScreenLibrary();
    private static native String nativeSecondScreenOnPortal();
    private static native void nativeSwapToFigures(int[] figures);
    private static native boolean nativeForgetRecent(int index, int[] figures);  // game packages since 2026-12-31
    private static native int[] nativeFigurePicture(int id, int variant);
    private static native int[] nativeArtPicture(String key);

    // Core of Light's look (src/launcher_style.cpp, figures_ui.cpp): a deep blue sky, tabs as plain words with the
    // chosen one gold, round portraits, a gold ring round the ones on the portal.
    private static final int SKY_TOP = Color.rgb(10, 22, 60);
    private static final int SKY_BOTTOM = Color.rgb(3, 7, 22);
    private static final int PLATE = Color.argb(175, 7, 13, 38);
    private static final int PANEL = Color.rgb(12, 23, 52);
    private static final int PANEL_EDGE = Color.rgb(92, 128, 184);
    private static final int FACE = Color.rgb(28, 47, 78);
    private static final int GOLD = Color.rgb(255, 204, 64);
    private static final int GOLD_SHADE = Color.argb(60, 255, 204, 64);
    private static final int REMOVE = Color.rgb(255, 122, 110);
    private static final int WORD = Color.rgb(206, 214, 236);
    private static final int DIM = Color.rgb(180, 190, 215);
    private static final String[] ELEMENT_ORDER = {"element:magic", "element:earth", "element:water", "element:fire",
            "element:tech", "element:undead", "element:life", "element:air", "element:light", "element:dark"};

    /** One figure (a swapper: its top with its own bottom). */
    private static final class Version {
        int id, variant;
        int bottomId = -1, bottomVariant;
        String name, key;
    }

    /** A character with its versions (the portal menu's card). */
    private static final class Character {
        String name, element;
        int lead;  // the version its card shows: the tab's game's
        final List<Version> versions = new ArrayList<>();
        Version shown() { return versions.get(Math.min(lead, versions.size() - 1)); }
    }

    /** A Recent entry: the figures that went on together. */
    private static final class Entry {
        int index;  // its place in the game's list
        int[] figures;
        String name;
        final List<String> keys = new ArrayList<>();
    }

    private static final class Row {
        String element;  // empty: the traps
        final List<Character> characters = new ArrayList<>();
    }

    private static final class Tab {
        String kind, title, game;
        final List<Row> rows = new ArrayList<>();
        final List<Entry> entries = new ArrayList<>();
        boolean recent() { return "recent".equals(kind); }
    }

    private static final Object BACK = new Object();

    private final SSAActivity activity;
    private final Context texts;  // the words in the game's language, as the portal's own (not the device's)
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DisplayManager displays;
    private Presentation presentation;
    private final List<Tab> tabs = new ArrayList<>();
    private final List<Object> shown = new ArrayList<>();  // the grid: Character, Version, Entry or BACK
    private final Map<String, Bitmap> pictures = new HashMap<>();
    private final Set<String> noPicture = new HashSet<>();
    private final Map<String, Bitmap> elementPictures = new HashMap<>();
    private final Set<String> onPortal = new HashSet<>();
    private int tab, row;
    private Character open;  // the character whose versions are shown, or null
    private Entry leaving;  // the Recent entry that was held: the next tap on it removes it
    private boolean touched;  // a finger is on the grid: no new pictures, drawing them would end a long press
    private boolean placedOnce;  // the tabs followed the figure on the portal once
    private boolean recentStale;  // Recent read again when it is shown next
    private Adapter adapter;
    private TextView status;
    private LinearLayout tabBar, elementBar;
    private HorizontalScrollView elementScroll;
    private boolean running;
    // Swappers: "combine" picks a top first (combineTop), then another swapper's bottom.
    private boolean combine;
    private Version combineTop;
    private TextView combineButton;

    private final DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { if (running) show(); }
        @Override public void onDisplayRemoved(int id) {
            if (presentation != null && presentation.getDisplay().getDisplayId() == id) dismiss();
        }
        @Override public void onDisplayChanged(int id) {}
    };

    SecondScreen(SSAActivity activity) {
        this.activity = activity;
        android.content.res.Configuration words = new android.content.res.Configuration(
                activity.getResources().getConfiguration());
        words.setLocale(activity.gameIsGerman() ? java.util.Locale.GERMAN : java.util.Locale.ENGLISH);
        this.texts = activity.createConfigurationContext(words);
        this.displays = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
    }

    void start() {
        if (running || displays == null) return;
        running = true;
        displays.registerDisplayListener(listener, handler);
        show();
        handler.postDelayed(poll, 1000);
    }

    void stop() {
        if (!running) return;
        running = false;
        handler.removeCallbacks(poll);
        if (displays != null) displays.unregisterDisplayListener(listener);
        dismiss();
    }

    private Display secondDisplay() {
        Display[] list = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        if (list.length > 0) return list[0];
        int main = activity.getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display d : displays.getDisplays()) {
            if (d.getDisplayId() != main && d.isValid()) return d;
        }
        return null;
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                activity.getResources().getDisplayMetrics());
    }

    private GradientDrawable rounded(int fill, int edge, float radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(radius));
        d.setColor(fill);
        d.setStroke(dp(stroke), edge);
        return d;
    }

    private void show() {
        if (presentation != null) return;
        Display display = secondDisplay();
        if (display == null) return;
        try {
            presentation = new Presentation(activity, display);
            presentation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            presentation.setCancelable(false);
            Context c = presentation.getContext();
            LinearLayout root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[] {SKY_TOP, SKY_BOTTOM}));
            root.setPadding(dp(10), dp(8), dp(10), dp(8));

            LinearLayout header = new LinearLayout(c);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(c);
            title.setText(texts.getString(R.string.second_screen_heading));
            title.setTextColor(GOLD);
            title.setTypeface(font(c, true));
            title.setShadowLayer(dp(2), dp(1), dp(2), Color.argb(210, 4, 8, 24));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            header.addView(title);
            status = new TextView(c);
            status.setTextColor(DIM);
            status.setTypeface(font(c, false));
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            status.setGravity(Gravity.END);
            status.setText(texts.getString(tabs.isEmpty() ? R.string.second_screen_waiting
                    : R.string.second_screen_title));
            header.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            combineButton = new TextView(c);
            combineButton.setTypeface(font(c, true));
            combineButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            combineButton.setPadding(dp(12), dp(6), dp(12), dp(6));
            combineButton.setOnClickListener(v -> {
                combine = !combine;
                combineTop = null;
                updateCombine();
                if (adapter != null) adapter.notifyDataSetChanged();
            });
            LinearLayout.LayoutParams combineParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            combineParams.leftMargin = dp(8);
            header.addView(combineButton, combineParams);
            root.addView(header);

            HorizontalScrollView tabScroll = new HorizontalScrollView(c);
            tabScroll.setHorizontalScrollBarEnabled(false);
            tabBar = new LinearLayout(c);
            tabScroll.addView(tabBar);
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tabParams.topMargin = dp(6);
            root.addView(tabScroll, tabParams);

            elementScroll = new HorizontalScrollView(c);
            elementScroll.setHorizontalScrollBarEnabled(false);
            elementBar = new LinearLayout(c);
            elementScroll.addView(elementBar);
            LinearLayout.LayoutParams elementParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elementParams.topMargin = dp(6);
            root.addView(elementScroll, elementParams);

            GridView grid = new GridView(c);
            grid.setNumColumns(GridView.AUTO_FIT);
            grid.setColumnWidth(dp(118));
            grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
            grid.setVerticalSpacing(dp(8));
            grid.setHorizontalSpacing(dp(8));
            grid.setPadding(dp(8), dp(8), dp(8), dp(8));
            grid.setBackground(rounded(PLATE, Color.TRANSPARENT, 14, 0));
            adapter = new Adapter(c);
            grid.setAdapter(adapter);
            grid.setOnItemClickListener((parent, view, position, id) -> {
                if (position < shown.size()) tapped(shown.get(position));
            });
            grid.setOnTouchListener((view, event) -> {
                int action = event.getActionMasked();
                touched = action != android.view.MotionEvent.ACTION_UP && action != android.view.MotionEvent.ACTION_CANCEL;
                return false;
            });
            grid.setOnItemLongClickListener((parent, view, position, id) -> {
                if (position >= shown.size() || !(shown.get(position) instanceof Entry)) return false;
                leaving = (Entry) shown.get(position);
                adapter.notifyDataSetChanged();
                return true;
            });
            LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            gridParams.topMargin = dp(8);
            root.addView(grid, gridParams);

            presentation.setContentView(root);
            presentation.show();
            updateCombine();
            rebuild();
            Log.i(TAG, "second screen: portal on display " + display.getDisplayId() + " (" + display.getName() + ")");
        } catch (RuntimeException e) {
            Log.w(TAG, "second screen: could not show the portal", e);
            presentation = null;
        }
    }

    private void put(int[] figures, String name) {
        Log.i(TAG, "second screen: " + name);
        try {
            nativeSwapToFigures(figures);
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "second screen: the game isn't loaded yet");
        }
        recentStale = true;
    }

    private void forget(Entry e) {
        try {
            boolean gone = nativeForgetRecent(e.index, e.figures);
            Log.i(TAG, "second screen: " + e.name + (gone ? " out of Recent" : " not removed, the list has changed"));
        } catch (UnsatisfiedLinkError error) {
            Log.w(TAG, "second screen: this game version can't remove a Recent entry");
            if (adapter != null) adapter.notifyDataSetChanged();
            if (status != null) status.setText(texts.getString(R.string.second_screen_remove_needs_update));
            return;
        }
        recentStale = true;
        reloadRecent();
    }

    private void tapped(Object item) {
        if (leaving != null) {
            Entry e = leaving;
            leaving = null;
            if (item == e) forget(e);
            else if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        if (item == BACK) {
            open = null;
            rebuild();
            return;
        }
        if (item instanceof Entry) {
            Entry e = (Entry) item;
            put(e.figures, e.name);
            return;
        }
        if (item instanceof Character) {
            Character ch = (Character) item;
            if (ch.versions.size() > 1) {
                open = ch;  // its versions to pick from
                rebuild();
                return;
            }
            item = ch.versions.get(0);
        }
        Version v = (Version) item;
        if (combine && v.bottomId >= 0) {
            if (combineTop == null) {
                combineTop = v;  // the top; the bottom comes with the next tap
                updateCombine();
                if (adapter != null) adapter.notifyDataSetChanged();
                return;
            }
            put(new int[] {combineTop.id, combineTop.variant, v.bottomId, v.bottomVariant},
                    combineTop.name + " top, " + v.name + " bottom");
            combineTop = null;
            updateCombine();
        } else if (v.bottomId >= 0) {
            put(new int[] {v.id, v.variant, v.bottomId, v.bottomVariant}, v.name);
        } else {
            put(new int[] {v.id, v.variant}, v.name);
        }
        if (open != null && !combine) {
            open = null;  // picked: back to the characters
            rebuild();
        } else if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void updateCombine() {
        if (combineButton == null) return;
        boolean any = false;
        for (Tab t : tabs) {
            for (Row r : t.rows) {
                for (Character ch : r.characters) {
                    for (Version v : ch.versions) any |= v.bottomId >= 0;
                }
            }
        }
        combineButton.setVisibility(any ? View.VISIBLE : View.GONE);
        if (status != null) status.setVisibility(combine ? View.INVISIBLE : View.VISIBLE);  // room for the button's text
        combineButton.setText(!combine ? texts.getString(R.string.second_screen_combine)
                : combineTop == null ? texts.getString(R.string.second_screen_combine_top)
                : texts.getString(R.string.second_screen_combine_bottom, combineTop.name));
        combineButton.setTextColor(combine ? Color.rgb(60, 35, 0) : Color.WHITE);
        combineButton.setBackground(rounded(combine ? GOLD : PANEL, combine ? GOLD : PANEL_EDGE, 18, 1));
    }

    private void dismiss() {
        if (presentation == null) return;
        try {
            presentation.dismiss();
        } catch (RuntimeException ignored) {
        }
        presentation = null;
        touched = false;
        adapter = null;
        status = null;
        tabBar = null;
        elementBar = null;
        elementScroll = null;
        combineButton = null;
    }

    // Every second: the list once the game has it, the pictures as they come, what is on the portal now.
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!running) return;
            boolean more = false;
            try {
                if (tabs.isEmpty()) load();
                else more = loadPictures();
                Set<String> now = new HashSet<>();
                for (String key : nativeSecondScreenOnPortal().trim().split(" ")) {
                    if (!key.isEmpty()) now.add(key);
                }
                if (!now.equals(onPortal)) {
                    onPortal.clear();
                    onPortal.addAll(now);
                    recentStale = true;
                    followPortal();
                    if (current() != null && current().recent()) reloadRecent();
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
            } catch (UnsatisfiedLinkError ignored) {
                // libmain not loaded yet
            }
            // Sooner while pictures still come (most from the picture folder, at once after a start).
            handler.postDelayed(this, more ? 250 : 1000);
        }
    };

    private static int number(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static List<Tab> parse(String text) {
        List<Tab> out = new ArrayList<>();
        Tab t = null;
        Row r = null;
        Character ch = null;
        int entries = 0;
        boolean more = false;  // a further kind of the tab before (its traps)
        for (String line : text.split("\n")) {
            String[] p = line.split("\t", -1);
            if (p.length < 2) continue;
            switch (p[0]) {
                case "T":
                    if (p.length < 4) break;
                    r = null;
                    ch = null;
                    // The portal menu's new look splits a game's figures into tabs of the same title (Skylanders,
                    // traps); here they are one tab.
                    more = t != null && t.kind.equals(p[1]) && t.title.equals(p[2]) && t.game.equals(p[3]);
                    if (more) break;
                    t = new Tab();
                    t.kind = p[1];
                    t.title = p[2];
                    t.game = p[3];
                    out.add(t);
                    break;
                case "R":
                    if (t == null) break;
                    ch = null;
                    // Traps in one row without an element; a favourite sidekick joins its element's row.
                    String element = more && "game".equals(t.kind) ? "" : p[1];
                    r = null;
                    if (more) {
                        for (Row had : t.rows) if (had.element.equals(element)) r = had;
                    }
                    if (r != null) break;
                    r = new Row();
                    r.element = element;
                    t.rows.add(r);
                    break;
                case "C":
                    if (r == null || p.length < 5) break;
                    ch = new Character();
                    ch.name = p[1];
                    ch.element = p[2];
                    ch.lead = Math.max(0, number(p[3]));
                    r.characters.add(ch);
                    break;
                case "V": {
                    if (ch == null || p.length < 5) break;
                    Version v = new Version();
                    v.id = number(p[1]);
                    v.variant = number(p[2]);
                    if (v.id < 0 || v.variant < 0) break;
                    if (p[3].contains(":")) {
                        String[] b = p[3].split(":");
                        v.bottomId = number(b[0]);
                        v.bottomVariant = number(b[1]);
                        if (v.bottomId < 0 || v.bottomVariant < 0) v.bottomId = -1;
                    }
                    v.name = p[4];
                    v.key = v.id + "-" + v.variant;
                    ch.versions.add(v);
                    break;
                }
                case "E": {
                    if (t == null || p.length < 3) break;
                    Entry e = new Entry();
                    String[] figures = p[1].split(",");
                    e.figures = new int[figures.length * 2];
                    boolean ok = figures.length > 0;
                    for (int i = 0; i < figures.length && ok; ++i) {
                        String[] f = figures[i].split(":");
                        ok = f.length == 2;
                        if (!ok) break;
                        e.figures[i * 2] = number(f[0]);
                        e.figures[i * 2 + 1] = number(f[1]);
                        ok = e.figures[i * 2] >= 0 && e.figures[i * 2 + 1] >= 0;
                        e.keys.add(f[0] + "-" + f[1]);
                    }
                    e.index = entries++;
                    if (!ok) break;
                    e.name = p[2];
                    t.entries.add(e);
                    break;
                }
                default:
                    break;
            }
        }
        // Characters without versions (none listed) go.
        for (Tab tab : out) {
            for (Row row : tab.rows) row.characters.removeIf(c -> c.versions.isEmpty());
            tab.rows.removeIf(row -> row.characters.isEmpty());
        }
        return out;
    }

    private Tab current() {
        return tab >= 0 && tab < tabs.size() ? tabs.get(tab) : null;
    }

    private void load() {
        List<Tab> list = parse(nativeSecondScreenLibrary());
        boolean any = false;
        for (Tab t : list) any |= !t.rows.isEmpty();
        if (!any) return;  // the game isn't that far yet
        tabs.clear();
        tabs.addAll(list);
        // Start on the running game's tab (the last game tab: the earlier games come first, as in the portal menu);
        // followPortal moves to the figure on the portal.
        tab = 0;
        for (int i = 0; i < tabs.size(); ++i) {
            if ("game".equals(tabs.get(i).kind)) tab = i;
        }
        row = 0;
        recentStale = false;
        if (status != null) status.setText(texts.getString(R.string.second_screen_title));
        followPortal();
        updateCombine();
        rebuild();
        int count = 0;
        for (Tab t : tabs) for (Row r : t.rows) count += r.characters.size();
        Log.i(TAG, "second screen: " + tabs.size() + " tabs, " + count + " cards");
    }

    // Recent (and the favourites) as the game has them now, the shown tab kept.
    private void reloadRecent() {
        if (!recentStale) return;
        recentStale = false;
        List<Tab> list = parse(nativeSecondScreenLibrary());
        if (list.isEmpty()) return;
        Tab was = current();
        String kind = was != null ? was.kind : null, game = was != null ? was.game : null;
        tabs.clear();
        tabs.addAll(list);
        tab = 0;
        for (int i = 0; i < tabs.size(); ++i) {
            if (tabs.get(i).kind.equals(kind) && tabs.get(i).game.equals(game)) {
                tab = i;
                break;
            }
        }
        rebuild();
    }

    // The tabs follow the figure on the portal the first time it is known (where the player starts).
    private void followPortal() {
        if (placedOnce || tabs.isEmpty() || onPortal.isEmpty()) return;
        for (int t = 0; t < tabs.size(); ++t) {
            if (!"game".equals(tabs.get(t).kind)) continue;
            List<Row> rows = tabs.get(t).rows;
            for (int r = 0; r < rows.size(); ++r) {
                for (Character ch : rows.get(r).characters) {
                    for (Version v : ch.versions) {
                        if (onPortal.contains(v.key)) {
                            placedOnce = true;
                            tab = t;
                            row = r;
                            open = null;
                            rebuild();
                            return;
                        }
                    }
                }
            }
        }
    }

    private boolean isOn(Object item) {
        if (item instanceof Version) return onPortal.contains(((Version) item).key) || item == combineTop;
        if (item instanceof Character) {
            for (Version v : ((Character) item).versions) if (isOn(v)) return true;
            return false;
        }
        if (item instanceof Entry) {
            List<String> keys = ((Entry) item).keys;
            if (keys.isEmpty()) return false;
            for (String k : keys) if (!onPortal.contains(k)) return false;
            return true;
        }
        return false;
    }

    // The launcher's own fonts (assets/fonts), the system's when they aren't there.
    private static Typeface bold, regular;

    private static Typeface font(Context c, boolean wantBold) {
        Typeface t = wantBold ? bold : regular;
        if (t != null) return t;
        try {
            t = Typeface.createFromAsset(c.getAssets(), wantBold ? "fonts/NotoSans-Bold.ttf" : "fonts/NotoSans-Regular.ttf");
        } catch (RuntimeException e) {
            t = wantBold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
        if (wantBold) bold = t; else regular = t;
        return t;
    }

    /** A tab as a plain word, the chosen one gold (launcher_style.cpp DrawPageTabs). */
    private TextView word(Context c, String text, boolean on) {
        TextView v = new TextView(c);
        v.setText(text);
        v.setTextColor(on ? GOLD : WORD);
        v.setTypeface(font(c, true));
        v.setShadowLayer(dp(1), dp(1), dp(1), Color.argb(200, 4, 8, 24));
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(8), dp(10), dp(8));
        return v;
    }

    private GradientDrawable disc(int fill, int edge, float stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (stroke > 0) d.setStroke(dp(stroke), edge);
        return d;
    }

    private void rebuild() {
        if (tabBar == null || elementBar == null) return;
        Context c = tabBar.getContext();
        if (tab >= tabs.size()) tab = 0;
        tabBar.removeAllViews();
        for (int i = 0; i < tabs.size(); ++i) {
            Tab t = tabs.get(i);
            final int index = i;
            TextView v = word(c, t.title, i == tab);
            v.setOnClickListener(x -> {
                if (tab == index && open == null) return;
                tab = index;
                row = 0;
                open = null;
                if (tabs.get(index).recent()) reloadRecent();
                rebuild();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.rightMargin = dp(8);
            tabBar.addView(v, p);
        }
        Tab t = current();
        elementBar.removeAllViews();
        shown.clear();
        leaving = null;
        if (t == null) {
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        if (row >= t.rows.size()) row = 0;
        elementScroll.setVisibility(t.recent() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < t.rows.size(); ++i) {
            String e = t.rows.get(i).element;
            final int index = i;
            boolean on = i == row;
            View v;
            if (e.isEmpty()) {
                v = word(c, texts.getString(R.string.second_screen_traps), on);
            } else {
                ImageView icon = new ImageView(c);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setPadding(dp(6), dp(6), dp(6), dp(6));
                Bitmap picture = elementPictures.get(e);
                if (picture != null) icon.setImageBitmap(picture);
                icon.setBackground(disc(on ? GOLD_SHADE : Color.argb(110, 8, 14, 36), GOLD, on ? 3 : 0));
                v = icon;
            }
            v.setOnClickListener(x -> {
                row = index;
                open = null;
                rebuild();
            });
            LinearLayout.LayoutParams p = e.isEmpty()
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(58))
                    : new LinearLayout.LayoutParams(dp(58), dp(58));
            p.rightMargin = dp(8);
            elementBar.addView(v, p);
        }
        if (t.recent()) {
            shown.addAll(t.entries);
        } else if (open != null) {
            shown.add(BACK);
            shown.addAll(open.versions);
        } else if (!t.rows.isEmpty()) {
            shown.addAll(t.rows.get(row).characters);
        }
        if (status != null && !tabs.isEmpty()) {
            status.setText(t.recent() && t.entries.isEmpty()
                    ? texts.getString(R.string.second_screen_nothing_recent)
                    : open != null ? open.name : texts.getString(R.string.second_screen_title));
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private Bitmap toBitmap(int[] data, int maxSize) {
        if (data == null || data.length < 2) return null;
        int w = data[0], h = data[1];
        if (w <= 0 || h <= 0 || data.length < 2 + w * h) return null;
        Bitmap full = Bitmap.createBitmap(data, 2, w, w, h, Bitmap.Config.ARGB_8888);
        return w > maxSize ? Bitmap.createScaledBitmap(full, maxSize, Math.max(1, maxSize * h / w), true) : full;
    }

    /** The picture an item shows: a character its tab's version, an entry its first figure. */
    private static String pictureKey(Object item) {
        if (item instanceof Version) return ((Version) item).key;
        if (item instanceof Character) return ((Character) item).shown().key;
        if (item instanceof Entry && !((Entry) item).keys.isEmpty()) return ((Entry) item).keys.get(0);
        return null;
    }

    // The pictures from the game, the shown ones first, a few each second (the game loads them in the background).
    private boolean loadPictures() {
        if (touched) return true;
        boolean changed = false;
        int asked = 0;
        for (String e : ELEMENT_ORDER) {
            if (elementPictures.containsKey(e) || asked >= 4) continue;
            ++asked;
            Bitmap b = toBitmap(nativeArtPicture(e), dp(48));
            if (b != null) {
                elementPictures.put(e, b);
                changed = true;
            }
        }
        if (changed) rebuild();
        List<String> order = new ArrayList<>();
        for (Object item : shown) {
            String k = pictureKey(item);
            if (k != null && !order.contains(k)) order.add(k);
        }
        Tab t = current();
        if (t != null) {
            for (Row r : t.rows) for (Character ch : r.characters) {
                String k = ch.shown().key;
                if (!order.contains(k)) order.add(k);
            }
        }
        boolean got = false;
        asked = 0;
        for (String k : order) {
            if (pictures.containsKey(k) || noPicture.contains(k)) continue;
            if (++asked > 8) break;
            String[] p = k.split("-");
            Bitmap b = toBitmap(nativeFigurePicture(number(p[0]), number(p[1])), dp(100) * 2);
            if (b != null) {
                pictures.put(k, b);
                got = true;
            }
        }
        if (got && adapter != null) adapter.notifyDataSetChanged();
        return got;
    }

    private final class Adapter extends BaseAdapter {
        private final Context context;

        Adapter(Context context) { this.context = context; }

        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int position) { return shown.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View convert, ViewGroup parent) {
            LinearLayout cell = convert instanceof LinearLayout ? (LinearLayout) convert : null;
            ImageView image;
            TextView name, count;
            if (cell == null) {
                cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(6), dp(6), dp(6), dp(6));
                image = new ImageView(context);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setClipToOutline(true);  // round, as its background is
                cell.addView(image, new LinearLayout.LayoutParams(dp(96), dp(96)));
                name = new TextView(context);
                name.setTypeface(font(context, true));
                name.setPadding(0, dp(4), 0, 0);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                cell.addView(name);
                count = new TextView(context);
                count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                count.setGravity(Gravity.CENTER);
                count.setTextColor(DIM);
                count.setTypeface(font(context, false));
                cell.addView(count);
            } else {
                image = (ImageView) cell.getChildAt(0);
                name = (TextView) cell.getChildAt(1);
                count = (TextView) cell.getChildAt(2);
            }
            Object item = shown.get(position);
            count.setVisibility(View.GONE);
            if (item == BACK) {
                image.setAlpha(1f);
                image.setImageBitmap(null);
                name.setText("← " + texts.getString(R.string.second_screen_back));
                name.setTextColor(Color.WHITE);
                image.setBackground(disc(PANEL, PANEL_EDGE, 1));
                image.setForeground(null);
                return cell;
            }
            String k = pictureKey(item);
            image.setImageBitmap(k != null ? pictures.get(k) : null);
            if (item instanceof Character) {
                Character ch = (Character) item;
                name.setText(ch.versions.size() > 1 ? ch.name : ch.versions.get(0).name);
                if (ch.versions.size() > 1) {
                    count.setText(texts.getString(R.string.second_screen_versions, ch.versions.size()));
                    count.setVisibility(View.VISIBLE);
                }
            } else if (item instanceof Version) {
                name.setText(((Version) item).name);
            } else if (item instanceof Entry) {
                name.setText(((Entry) item).name);
            }
            image.setAlpha(item == leaving ? 0.35f : 1f);
            if (item == leaving) {
                name.setText(texts.getString(R.string.second_screen_remove));
                name.setTextColor(REMOVE);
                image.setBackground(disc(FACE, 0, 0));
                image.setForeground(disc(Color.TRANSPARENT, REMOVE, 4));
                return cell;
            }
            boolean on = isOn(item);
            image.setBackground(disc(FACE, 0, 0));
            image.setForeground(disc(Color.TRANSPARENT, on ? GOLD : PANEL_EDGE, on ? 4 : 1));
            name.setTextColor(on ? GOLD : Color.WHITE);
            return cell;
        }
    }
}
