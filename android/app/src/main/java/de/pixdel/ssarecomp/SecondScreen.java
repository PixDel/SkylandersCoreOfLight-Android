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
 * The portal on a second screen (the Ayn Thor's lower one), in the portal menu's look: the games as tabs, their
 * elements as the game's own symbols below, and the Skylanders of that game and element as pictures. A tap puts
 * one on the portal for player 1, as the portal menu's quick swap does; the one on the portal now is framed, and its
 * game and element are where the screen starts. The list and pictures come from the game (skylanders-portal
 * portal_menu.cpp "Second screen").
 *
 * The window never takes the focus (FLAG_NOT_FOCUSABLE): a controller keeps playing the game on the main screen
 * while the second one is tapped. Off with second_screen_portal = false.
 */
final class SecondScreen {
    private static final String TAG = "SSARecomp";

    private static native String nativeSecondScreenFigures();
    private static native String nativeSecondScreenOnPortal();
    private static native void nativeSwapToFigures(int[] figures);
    private static native int[] nativeFigurePicture(int id, int variant);
    private static native int[] nativeArtPicture(String key);

    // The portal menu's colours (skylanders-portal menu_draw.cpp).
    private static final int BACKGROUND = Color.rgb(8, 12, 34);
    private static final int PANEL = Color.rgb(24, 32, 70);
    private static final int PANEL_EDGE = Color.rgb(60, 80, 140);
    private static final int GOLD = Color.rgb(255, 214, 90);
    private static final int DIM = Color.rgb(170, 182, 220);
    private static final String[] ELEMENT_ORDER = {"element:magic", "element:earth", "element:water", "element:fire",
            "element:tech", "element:undead", "element:life", "element:air", "element:light", "element:dark"};

    private static final class Figure {
        int id, variant;
        int bottomId = -1, bottomVariant;  // a swapper's own bottom half
        String game, name, element, key;
        Bitmap picture;
    }

    private final SSAActivity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DisplayManager displays;
    private Presentation presentation;
    private final List<Figure> figures = new ArrayList<>();
    private final List<Figure> shown = new ArrayList<>();
    private final Map<String, Bitmap> elementPictures = new HashMap<>();
    private final Set<String> onPortal = new HashSet<>();
    private String game, element;
    private boolean placedOnce;  // the tabs followed the figure on the portal once
    private Adapter adapter;
    private TextView status;
    private LinearLayout gameTabs, elementTabs;
    private boolean running;
    // Swappers: "combine" picks a top first (combineTop), then another swapper's bottom.
    private boolean combine;
    private Figure combineTop;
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
            root.setBackgroundColor(BACKGROUND);
            root.setPadding(dp(10), dp(8), dp(10), dp(8));

            LinearLayout header = new LinearLayout(c);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView title = new TextView(c);
            title.setText(activity.getString(R.string.second_screen_heading));
            title.setTextColor(GOLD);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            header.addView(title);
            status = new TextView(c);
            status.setTextColor(DIM);
            status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            status.setGravity(Gravity.END);
            status.setText(activity.getString(R.string.second_screen_waiting));
            header.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            combineButton = new TextView(c);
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
            updateCombine();
            root.addView(header);

            HorizontalScrollView gameScroll = new HorizontalScrollView(c);
            gameScroll.setHorizontalScrollBarEnabled(false);
            gameTabs = new LinearLayout(c);
            gameScroll.addView(gameTabs);
            LinearLayout.LayoutParams gameParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            gameParams.topMargin = dp(6);
            root.addView(gameScroll, gameParams);

            HorizontalScrollView elementScroll = new HorizontalScrollView(c);
            elementScroll.setHorizontalScrollBarEnabled(false);
            elementTabs = new LinearLayout(c);
            elementScroll.addView(elementTabs);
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
            grid.setBackground(rounded(Color.rgb(14, 20, 50), PANEL_EDGE, 14, 1));
            adapter = new Adapter(c);
            grid.setAdapter(adapter);
            grid.setOnItemClickListener((parent, view, position, id) -> {
                tapped(shown.get(position));
            });
            LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            gridParams.topMargin = dp(8);
            root.addView(grid, gridParams);

            presentation.setContentView(root);
            presentation.show();
            if (!figures.isEmpty()) rebuildTabs();
            Log.i(TAG, "second screen: portal on display " + display.getDisplayId() + " (" + display.getName() + ")");
        } catch (RuntimeException e) {
            Log.w(TAG, "second screen: could not show the portal", e);
            presentation = null;
        }
    }

    private void tapped(Figure f) {
        int[] put;
        if (combine && f.bottomId >= 0) {
            if (combineTop == null) {
                combineTop = f;  // the top; the bottom comes with the next tap
                updateCombine();
                if (adapter != null) adapter.notifyDataSetChanged();
                return;
            }
            put = new int[] {combineTop.id, combineTop.variant, f.bottomId, f.bottomVariant};
            Log.i(TAG, "second screen: " + combineTop.name + " top, " + f.name + " bottom");
            combineTop = null;
            updateCombine();
        } else if (f.bottomId >= 0) {
            put = new int[] {f.id, f.variant, f.bottomId, f.bottomVariant};
            Log.i(TAG, "second screen: " + f.name);
        } else {
            put = new int[] {f.id, f.variant};
            Log.i(TAG, "second screen: " + f.name);
        }
        try {
            nativeSwapToFigures(put);
        } catch (UnsatisfiedLinkError e) {
            Log.w(TAG, "second screen: the game isn't loaded yet");
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void updateCombine() {
        if (combineButton == null) return;
        boolean any = false;
        for (Figure f : figures) any |= f.bottomId >= 0;
        combineButton.setVisibility(any ? View.VISIBLE : View.GONE);
        if (status != null) status.setVisibility(combine ? View.INVISIBLE : View.VISIBLE);  // room for the button's text
        combineButton.setText(!combine ? activity.getString(R.string.second_screen_combine)
                : combineTop == null ? activity.getString(R.string.second_screen_combine_top)
                : activity.getString(R.string.second_screen_combine_bottom, combineTop.name));
        combineButton.setTextColor(combine ? Color.rgb(30, 24, 8) : Color.WHITE);
        combineButton.setBackground(rounded(combine ? GOLD : PANEL, combine ? GOLD : PANEL_EDGE, 18, 1));
    }

    private void dismiss() {
        if (presentation == null) return;
        try {
            presentation.dismiss();
        } catch (RuntimeException ignored) {
        }
        presentation = null;
        adapter = null;
        status = null;
        gameTabs = null;
        elementTabs = null;
        combineButton = null;
    }

    // Every second: the list once the game has it, the pictures as they come, what is on the portal now.
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!running) return;
            try {
                if (figures.isEmpty()) loadFigures();
                else loadPictures();
                Set<String> now = new HashSet<>();
                for (String key : nativeSecondScreenOnPortal().trim().split(" ")) {
                    if (!key.isEmpty()) now.add(key);
                }
                if (!now.equals(onPortal)) {
                    onPortal.clear();
                    onPortal.addAll(now);
                    followPortal();
                    if (adapter != null) adapter.notifyDataSetChanged();
                }
            } catch (UnsatisfiedLinkError ignored) {
                // libmain not loaded yet
            }
            handler.postDelayed(this, 1000);
        }
    };

    private void loadFigures() {
        String text = nativeSecondScreenFigures();
        List<Figure> list = new ArrayList<>();
        for (String line : text.split("\n")) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 5) continue;
            Figure f = new Figure();
            try {
                f.id = Integer.parseInt(parts[0]);
                f.variant = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                continue;
            }
            f.game = parts[2];
            f.name = parts[3];
            f.element = parts[4];
            if (parts.length >= 6 && parts[5].contains(":")) {
                try {
                    String[] b = parts[5].split(":");
                    f.bottomId = Integer.parseInt(b[0]);
                    f.bottomVariant = Integer.parseInt(b[1]);
                } catch (NumberFormatException ignored) {
                }
            }
            f.key = f.id + "-" + f.variant;
            list.add(f);
        }
        if (list.isEmpty()) return;
        figures.addAll(list);
        game = figures.get(0).game;
        element = null;
        if (status != null) status.setText(activity.getString(R.string.second_screen_title));
        rebuildTabs();
        updateCombine();
        Log.i(TAG, "second screen: " + list.size() + " Skylanders");
    }

    // The tabs follow the figure on the portal the first time it is known (where the player starts).
    private void followPortal() {
        if (placedOnce) return;
        for (Figure f : figures) {
            if (onPortal.contains(f.key)) {
                placedOnce = true;
                game = f.game;
                element = f.element;
                rebuildTabs();
                return;
            }
        }
    }

    private List<String> games() {
        List<String> out = new ArrayList<>();
        for (Figure f : figures) if (!out.contains(f.game)) out.add(f.game);
        return out;
    }

    private List<String> elements(String inGame) {
        Set<String> present = new HashSet<>();
        for (Figure f : figures) if (f.game.equals(inGame)) present.add(f.element);
        List<String> out = new ArrayList<>();
        for (String e : ELEMENT_ORDER) if (present.contains(e)) out.add(e);
        for (String e : present) if (!out.contains(e)) out.add(e);
        return out;
    }

    private void rebuildTabs() {
        if (gameTabs == null || elementTabs == null) return;
        Context c = gameTabs.getContext();
        List<String> games = games();
        if (game == null || !games.contains(game)) game = games.isEmpty() ? null : games.get(0);
        gameTabs.removeAllViews();
        if (games.size() > 1) {
            for (String g : games) {
                TextView tab = new TextView(c);
                tab.setText(g.equals("Traps") ? activity.getString(R.string.second_screen_traps) : g);
                boolean on = g.equals(game);
                tab.setTextColor(on ? Color.rgb(30, 24, 8) : Color.WHITE);
                tab.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tab.setPadding(dp(16), dp(8), dp(16), dp(8));
                tab.setBackground(rounded(on ? GOLD : PANEL, on ? GOLD : PANEL_EDGE, 20, 1));
                tab.setOnClickListener(v -> {
                    game = g;
                    element = null;
                    rebuildTabs();
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p.rightMargin = dp(8);
                gameTabs.addView(tab, p);
            }
        }
        List<String> elements = elements(game);
        if (element == null || !elements.contains(element)) element = elements.isEmpty() ? null : elements.get(0);
        elementTabs.removeAllViews();
        for (String e : elements) {
            ImageView icon = new ImageView(c);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setPadding(dp(6), dp(6), dp(6), dp(6));
            Bitmap picture = elementPictures.get(e);
            if (picture != null) icon.setImageBitmap(picture);
            boolean on = e.equals(element);
            icon.setBackground(rounded(on ? Color.rgb(70, 60, 20) : PANEL, on ? GOLD : PANEL_EDGE, 30, on ? 3 : 1));
            icon.setOnClickListener(v -> {
                element = e;
                rebuildTabs();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(58));
            p.rightMargin = dp(8);
            elementTabs.addView(icon, p);
        }
        shown.clear();
        for (Figure f : figures) {
            if (f.game.equals(game) && f.element.equals(element)) shown.add(f);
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

    // The pictures from the game, the shown ones first, a few each second (the game loads them in the background).
    private void loadPictures() {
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
        if (changed) rebuildTabs();
        List<Figure> order = new ArrayList<>(shown);
        for (Figure f : figures) if (!order.contains(f)) order.add(f);
        boolean pictures = false;
        asked = 0;
        for (Figure f : order) {
            if (f.picture != null) continue;
            if (++asked > 8) break;
            f.picture = toBitmap(nativeFigurePicture(f.id, f.variant), dp(100) * 2);
            pictures |= f.picture != null;
        }
        if (pictures && adapter != null) adapter.notifyDataSetChanged();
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
            TextView name;
            if (cell == null) {
                cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(6), dp(6), dp(6), dp(6));
                image = new ImageView(context);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                cell.addView(image, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(100)));
                name = new TextView(context);
                name.setTextColor(Color.WHITE);
                name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                name.setGravity(Gravity.CENTER);
                name.setMaxLines(2);
                cell.addView(name);
            } else {
                image = (ImageView) cell.getChildAt(0);
                name = (TextView) cell.getChildAt(1);
            }
            Figure f = shown.get(position);
            image.setImageBitmap(f.picture);
            name.setText(f.name);
            boolean on = onPortal.contains(f.key) || f == combineTop;
            cell.setBackground(rounded(on ? Color.rgb(70, 60, 20) : PANEL, on ? GOLD : PANEL_EDGE, 12, on ? 3 : 1));
            name.setTextColor(on ? GOLD : Color.WHITE);
            return cell;
        }
    }
}
