package de.pixdel.ssarecomp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;

/**
 * Draws the on-screen controls over the game. The touches themselves go to the game (the
 * native touch driver handles them); this view only shows the state the driver reports, polled
 * once per display frame. Drawn by Android, it costs the game's renderer nothing (an ImGui
 * overlay made every game frame wait for a UI-thread repaint).
 *
 * The look: dark glass with a coloured rim for A B X Y (filled with their colour while held),
 * pills for the shoulders and triggers, small round icons along the top, two soft sticks and a d-pad.
 * While the controls are being arranged (flag 32), the game dims and "Done" / "Buttons" / "Default" show
 * in the middle; "Buttons" opens chips that show or hide each control.
 */
public class TouchOverlayView extends View implements Choreographer.FrameCallback {
    private static native void nativeSetViewSize(int width, int height);
    private static native int nativeGetState(float[] out);

    // Order matches the native controls: A B X Y LB RB LT RT Back Start Menu Portal Eye.
    private static final String[] LABELS = {
        "A", "B", "X", "Y", "LB", "RB", "LT", "RT", "Back", "Start", "Menu", "Portal", ""
    };
    private static final int[] COLORS = {
        Color.rgb(78, 200, 100), Color.rgb(240, 84, 84), Color.rgb(74, 144, 255),
        Color.rgb(255, 200, 60), Color.rgb(230, 234, 245), Color.rgb(230, 234, 245),
        Color.rgb(230, 234, 245), Color.rgb(230, 234, 245), Color.rgb(230, 234, 245),
        Color.rgb(230, 234, 245), Color.rgb(184, 160, 255), Color.rgb(255, 170, 70),
        Color.rgb(230, 234, 245)
    };
    private static final int GLASS = Color.rgb(16, 22, 40);
    private static final int EYE = 12, MENU = 10, PORTAL = 11, BACK = 8, START = 9;
    private static final int TAIL = 8 + 3 * 13;  // the stick's resting place, then the two pills

    // What a game library with a right stick adds (nativeGetState): offsets into the state.
    private static final int EXTRA = TAIL + 8;
    private static final int SHOWN = EXTRA, DPAD_HELD = EXTRA + 1, CHOOSING = EXTRA + 2, L3 = EXTRA + 3, R3 = EXTRA + 6,
                             DPAD = EXTRA + 9, RIGHT = EXTRA + 12, RIGHT_KNOB = EXTRA + 15, CHOOSE_PILL = EXTRA + 18,
                             BACK_PILL = EXTRA + 21, CHIPS = EXTRA + 24, END = EXTRA + 30;
    private static final int BIT_L3 = 13, BIT_R3 = 14, BIT_DPAD = 15, BIT_STICK = 16, BIT_RIGHT = 17;
    // The chips, as the native side orders them (kChips), four in a row: the control each one shows or hides.
    private static final int[] CHIP_CONTROLS = {0, 1, 2, 3, 4, 5, 6, 7, BIT_L3, BIT_R3, BIT_DPAD, PORTAL, BACK, START,
                                                BIT_STICK, BIT_RIGHT};
    private static final String[] CHIP_EN = {"A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "D-pad", "Portal",
                                             "Back", "Start", "Left stick", "Right stick"};
    private static final String[] CHIP_DE = {"A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "Steuerkreuz",
                                             "Portal", "Back", "Start", "Linker Stick", "Rechter Stick"};

    private final float[] state = new float[END];
    private final float[] last = new float[state.length];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final boolean german = "de".equals(java.util.Locale.getDefault().getLanguage());
    private boolean nativeReady = false;

    public TouchOverlayView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setWillNotDraw(false);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        dash.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        try {
            nativeSetViewSize(w, h);
            nativeReady = true;
        } catch (UnsatisfiedLinkError e) {
            nativeReady = false;  // the game library isn't loaded yet; retried each frame
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!nativeReady && getWidth() > 0) {
            onSizeChanged(getWidth(), getHeight(), 0, 0);
        }
        if (nativeReady) {
            try {
                nativeGetState(state);
                if (!java.util.Arrays.equals(state, last)) {
                    System.arraycopy(state, 0, last, 0, state.length);
                    invalidate();
                }
            } catch (UnsatisfiedLinkError e) {
                nativeReady = false;
            }
        }
        Choreographer.getInstance().postFrameCallback(this);
    }

    // Never consume touches: they belong to the game (SDL's surface below this view).
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false;
    }

    private float opacity = 0.45f;

    // A colour at `a` of the chosen opacity (touch_controls_opacity scales everything but the arranging screen).
    private int alpha(int color, float a) {
        int al = Math.max(0, Math.min(255, Math.round(a * opacity * 255f)));
        return (color & 0x00FFFFFF) | (al << 24);
    }

    private void label(Canvas canvas, String s, float x, float y, float size, int color) {
        text.setTextSize(size);
        text.setColor(color);
        canvas.drawText(s, x, y - (text.descent() + text.ascent()) / 2f, text);
    }

    // A round glass button: a soft shadow, the dark glass, a rim; filled with `accent` while held.
    private void roundButton(Canvas canvas, float x, float y, float r, int accent, boolean held, boolean coloredRim) {
        float rr = held ? r * 0.94f : r;
        fill.setShader(null);
        fill.setColor(alpha(Color.BLACK, 0.35f));
        canvas.drawCircle(x, y + r * 0.07f, rr, fill);
        fill.setColor(held ? alpha(accent, 1.4f) : alpha(GLASS, 1.2f));
        canvas.drawCircle(x, y, rr, fill);
        // A faint light on the upper half: glass.
        fill.setColor(Color.WHITE);  // opaque: a shader is drawn with the paint's alpha
        fill.setShader(new RadialGradient(x, y - rr * 0.55f, rr * 1.1f, alpha(Color.WHITE, held ? 0.25f : 0.35f),
                                          Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, rr, fill);
        fill.setShader(null);
        stroke.setStrokeWidth(Math.max(2f, r * (coloredRim ? 0.1f : 0.06f)));
        stroke.setColor(coloredRim ? alpha(accent, held ? 2f : 1.6f) : alpha(Color.WHITE, held ? 1.6f : 0.9f));
        canvas.drawCircle(x, y, rr - stroke.getStrokeWidth() * 0.5f, stroke);
    }

    // A pill (shoulders, triggers): wide, with its label.
    private void pill(Canvas canvas, float x, float y, float r, String s, boolean held, boolean trigger) {
        float w = r * 1.3f, h = r * (trigger ? 0.82f : 0.7f);
        if (held) { w *= 0.96f; h *= 0.94f; }
        rect.set(x - w, y - h + r * 0.06f, x + w, y + h + r * 0.06f);
        fill.setShader(null);
        fill.setColor(alpha(Color.BLACK, 0.35f));
        canvas.drawRoundRect(rect, h, h, fill);
        rect.set(x - w, y - h, x + w, y + h);
        fill.setColor(held ? alpha(Color.rgb(230, 234, 245), 1.5f) : alpha(GLASS, 1.2f));
        canvas.drawRoundRect(rect, h, h, fill);
        stroke.setStrokeWidth(Math.max(2f, r * 0.06f));
        stroke.setColor(alpha(Color.WHITE, held ? 1.6f : 0.9f));
        canvas.drawRoundRect(rect, h, h, stroke);
        label(canvas, s, x, y, r * 0.62f, held ? alpha(GLASS, 2f) : alpha(Color.WHITE, 2f));
    }

    // The settings menu's icon: a gear.
    private void gear(Canvas canvas, float x, float y, float r, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(r * 0.16f);
        canvas.drawCircle(x, y, r * 0.36f, stroke);
        stroke.setStrokeWidth(r * 0.2f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            canvas.drawLine(x + c * r * 0.5f, y + s * r * 0.5f, x + c * r * 0.66f, y + s * r * 0.66f, stroke);
        }
    }

    // The portal's icon: a glowing ring with a figure base on it.
    private void portal(Canvas canvas, float x, float y, float r, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(r * 0.14f);
        rect.set(x - r * 0.62f, y - r * 0.12f, x + r * 0.62f, y + r * 0.42f);
        canvas.drawOval(rect, stroke);
        fill.setShader(null);
        fill.setColor(color);
        rect.set(x - r * 0.22f, y - r * 0.5f, x + r * 0.22f, y + r * 0.16f);
        canvas.drawRoundRect(rect, r * 0.1f, r * 0.1f, fill);
    }

    // Back: two overlapping squares; Start: three lines (as on the controller's own buttons).
    private void backIcon(Canvas canvas, float x, float y, float r, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(r * 0.13f);
        rect.set(x - r * 0.42f, y - r * 0.38f, x + r * 0.14f, y + r * 0.14f);
        canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, stroke);
        rect.set(x - r * 0.14f, y - r * 0.12f, x + r * 0.42f, y + r * 0.4f);
        canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, stroke);
    }

    private void startIcon(Canvas canvas, float x, float y, float r, int color) {
        stroke.setColor(color);
        stroke.setStrokeWidth(r * 0.13f);
        for (int i = -1; i <= 1; i++) {
            canvas.drawLine(x - r * 0.4f, y + i * r * 0.3f, x + r * 0.4f, y + i * r * 0.3f, stroke);
        }
    }

    private void editOutline(Canvas canvas, float x, float y, float r) {
        dash.setColor(Color.argb(220, 255, 255, 255));
        dash.setStrokeWidth(Math.max(2f, r * 0.06f));
        dash.setPathEffect(new DashPathEffect(new float[] {r * 0.25f, r * 0.18f}, 0));
        canvas.drawCircle(x, y, r * 1.18f, dash);
    }

    // A stick: a soft ring at its place and the knob under the thumb (inside the ring), with a letter for the right one.
    private void stick(Canvas canvas, float bx, float by, float sr, float kx, float ky, boolean active, String letter) {
        float dx = kx - bx, dy = ky - by;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len > sr && len > 0) {
            kx = bx + dx / len * sr;
            ky = by + dy / len * sr;
        }
        float a = active ? 1.0f : 0.7f;
        fill.setColor(Color.WHITE);  // opaque: a shader is drawn with the paint's alpha
        fill.setShader(new RadialGradient(bx, by, sr, new int[] {alpha(GLASS, 0.5f * a), alpha(GLASS, 1.1f * a),
                                                               alpha(GLASS, 1.4f * a)},
                                          new float[] {0f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(bx, by, sr, fill);
        fill.setShader(null);
        stroke.setStrokeWidth(Math.max(2f, sr * 0.035f));
        stroke.setColor(alpha(Color.WHITE, 0.9f * a));
        canvas.drawCircle(bx, by, sr, stroke);
        // Four small marks: the directions.
        fill.setColor(alpha(Color.WHITE, 0.9f * a));
        for (int i = 0; i < 4; i++) {
            double an = i * Math.PI / 2;
            float cx = bx + (float) Math.cos(an) * sr * 0.8f, cy = by + (float) Math.sin(an) * sr * 0.8f;
            canvas.drawCircle(cx, cy, sr * 0.04f, fill);
        }
        float kr = sr * 0.42f;
        fill.setColor(alpha(Color.BLACK, 0.4f));
        canvas.drawCircle(kx, ky + kr * 0.12f, kr, fill);
        fill.setColor(Color.WHITE);  // opaque: a shader is drawn with the paint's alpha
        fill.setShader(new RadialGradient(kx - kr * 0.3f, ky - kr * 0.35f, kr * 1.4f,
                                          alpha(Color.WHITE, active ? 3f : 2.4f),
                                          alpha(Color.rgb(150, 160, 185), active ? 3f : 2.4f),
                                          Shader.TileMode.CLAMP));
        canvas.drawCircle(kx, ky, kr, fill);
        fill.setShader(null);
        stroke.setStrokeWidth(Math.max(2f, kr * 0.08f));
        stroke.setColor(alpha(Color.WHITE, 2.4f));
        canvas.drawCircle(kx, ky, kr, stroke);
        if (letter != null) label(canvas, letter, kx, ky, kr * 0.95f, alpha(GLASS, 2.2f));
    }

    // The d-pad: a glass cross with an arrow on each arm, the held ones lit (1 up, 2 down, 4 left, 8 right).
    private void dpad(Canvas canvas, float x, float y, float r, int heldDirections) {
        float w = r * 0.34f, round = r * 0.14f;
        path.reset();
        path.addRoundRect(new RectF(x - w, y - r, x + w, y + r), round, round, Path.Direction.CW);
        Path across = new Path();
        across.addRoundRect(new RectF(x - r, y - w, x + r, y + w), round, round, Path.Direction.CW);
        path.op(across, Path.Op.UNION);
        fill.setShader(null);
        fill.setColor(alpha(GLASS, 1.2f));
        canvas.drawPath(path, fill);
        stroke.setStrokeWidth(Math.max(2f, r * 0.04f));
        stroke.setColor(alpha(Color.WHITE, 0.9f));
        canvas.drawPath(path, stroke);
        int[] bits = {1, 8, 2, 4};  // up, right, down, left: a quarter turn each
        for (int i = 0; i < 4; i++) {
            boolean on = (heldDirections & bits[i]) != 0;
            canvas.save();
            canvas.rotate(i * 90f, x, y);
            if (on) {
                fill.setColor(alpha(Color.rgb(230, 234, 245), 1.2f));
                rect.set(x - w, y - r, x + w, y - w);
                canvas.drawRoundRect(rect, round, round, fill);
            }
            path.reset();
            path.moveTo(x, y - r * 0.82f);
            path.lineTo(x - r * 0.17f, y - r * 0.56f);
            path.lineTo(x + r * 0.17f, y - r * 0.56f);
            path.close();
            fill.setColor(on ? alpha(GLASS, 2.2f) : alpha(Color.WHITE, 1.8f));
            canvas.drawPath(path, fill);
            canvas.restore();
        }
    }

    // Which controls are shown: a chip for each, bright with a tick while it is.
    private void chips(Canvas canvas, int shown, boolean german) {
        canvas.drawColor(Color.argb(190, 8, 12, 24));
        float w = last[CHIPS + 4], h = last[CHIPS + 5];
        label(canvas, german ? "Antippen, was zu sehen sein soll" : "Tap what you want to see", getWidth() * 0.5f,
              last[CHIPS + 1] - h * 2.6f, h * 0.85f, Color.WHITE);
        for (int i = 0; i < CHIP_CONTROLS.length; i++) {
            float x = last[CHIPS] + last[CHIPS + 2] * (i % 4), y = last[CHIPS + 1] + last[CHIPS + 3] * (i / 4);
            boolean on = (shown & (1 << CHIP_CONTROLS[i])) != 0;
            rect.set(x - w, y - h, x + w, y + h);
            fill.setShader(null);
            fill.setColor(on ? Color.argb(240, 52, 92, 190) : Color.argb(200, 34, 40, 60));
            canvas.drawRoundRect(rect, h, h, fill);
            stroke.setStrokeWidth(Math.max(2f, h * 0.07f));
            stroke.setColor(on ? Color.WHITE : Color.argb(110, 255, 255, 255));
            canvas.drawRoundRect(rect, h, h, stroke);
            String name = (german ? CHIP_DE : CHIP_EN)[i];
            float size = h * 0.72f;
            text.setTextSize(size);
            float room = w * 1.3f, wide = text.measureText(name);
            if (wide > room) size *= room / wide;
            label(canvas, name, x + h * 0.25f, y, size, on ? Color.WHITE : Color.argb(150, 255, 255, 255));
            if (on) {
                stroke.setStrokeWidth(Math.max(3f, h * 0.13f));
                float tx = x - w + h * 0.62f;
                canvas.drawLine(tx - h * 0.22f, y, tx - h * 0.04f, y + h * 0.2f, stroke);
                canvas.drawLine(tx - h * 0.04f, y + h * 0.2f, tx + h * 0.28f, y - h * 0.22f, stroke);
            }
        }
        editPill(canvas, last[BACK_PILL], last[BACK_PILL + 1], last[BACK_PILL + 2], german ? "Weiter" : "OK",
                 Color.argb(235, 60, 160, 80));
    }

    private void editPill(Canvas canvas, float x, float y, float r, String s, int color) {
        rect.set(x - r * 2.6f, y - r * 1.3f, x + r * 2.6f, y + r * 1.3f);
        fill.setShader(null);
        fill.setColor(color);
        canvas.drawRoundRect(rect, r * 1.3f, r * 1.3f, fill);
        stroke.setColor(Color.argb(230, 255, 255, 255));
        stroke.setStrokeWidth(Math.max(2f, r * 0.08f));
        canvas.drawRoundRect(rect, r * 1.3f, r * 1.3f, stroke);
        label(canvas, s, x, y, r * 0.95f, Color.WHITE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int flags = (int) last[0];
        if ((flags & 1) == 0) return;
        int held = (int) last[1];
        boolean editing = (flags & 32) != 0;
        // Arranging: everything clearly visible, whatever the opacity setting.
        opacity = editing ? 0.75f : (last[2] > 0 ? last[2] : 0.45f);
        if (editing) canvas.drawColor(Color.argb(110, 0, 0, 0));

        // The eye: shows / hides the controls.
        float ex = last[8 + 3 * EYE], ey = last[9 + 3 * EYE], er = last[10 + 3 * EYE];
        boolean hidden = (flags & 4) != 0;
        if (!editing) {
            roundButton(canvas, ex, ey, er, Color.WHITE, false, false);
            stroke.setColor(alpha(Color.WHITE, hidden ? 1.2f : 1.8f));
            stroke.setStrokeWidth(Math.max(2f, er * 0.1f));
            rect.set(ex - er * 0.6f, ey - er * 0.34f, ex + er * 0.6f, ey + er * 0.34f);
            canvas.drawOval(rect, stroke);
            fill.setShader(null);
            fill.setColor(alpha(Color.WHITE, 1.8f));
            canvas.drawCircle(ex, ey, er * 0.17f, fill);
            if (hidden) canvas.drawLine(ex - er * 0.6f, ey - er * 0.6f, ex + er * 0.6f, ey + er * 0.6f, stroke);
        }
        if ((flags & 2) == 0) return;
        // touch_controls = menu: only the Menu and Portal buttons (the rest is on a controller).
        boolean menuOnly = (flags & 16) != 0;
        // A game library from before the right stick says nothing about what is shown: all it has.
        int shown = last[CHIPS + 4] > 0 ? (int) last[SHOWN] : (1 << EYE) - 1 | 1 << BIT_STICK;

        for (int c = 0; c < EYE; c++) {
            if (menuOnly && c != MENU && c != PORTAL || (shown & (1 << c)) == 0) continue;
            float x = last[8 + 3 * c], y = last[9 + 3 * c], r = last[10 + 3 * c];
            boolean isHeld = !editing && (held & (1 << c)) != 0;
            if (editing) editOutline(canvas, x, y, c >= 4 && c <= 7 ? r * 1.15f : r);
            if (c <= 3) {
                roundButton(canvas, x, y, r, COLORS[c], isHeld, true);
                label(canvas, LABELS[c], x, y, r * 0.95f, isHeld ? alpha(Color.WHITE, 2.2f) : alpha(COLORS[c], 2.2f));
            } else if (c <= 7) {
                pill(canvas, x, y, r, LABELS[c], isHeld, c >= 6);
            } else {
                roundButton(canvas, x, y, r, COLORS[c], isHeld, c == MENU || c == PORTAL);
                int ic = isHeld ? alpha(Color.WHITE, 2.2f) : alpha(COLORS[c], 2f);
                if (c == MENU) gear(canvas, x, y, r, ic);
                else if (c == PORTAL) portal(canvas, x, y, r, ic);
                else if (c == BACK) backIcon(canvas, x, y, r, ic);
                else if (c == START) startIcon(canvas, x, y, r, ic);
            }
        }

        if (!menuOnly) {
            for (int i = 0; i < 2; i++) {  // L3, R3: the sticks pressed
                int bit = i == 0 ? BIT_L3 : BIT_R3, at = i == 0 ? L3 : R3;
                if ((shown & (1 << bit)) == 0) continue;
                boolean isHeld = !editing && (held & (1 << bit)) != 0;
                float x = last[at], y = last[at + 1], r = last[at + 2];
                if (editing) editOutline(canvas, x, y, r);
                roundButton(canvas, x, y, r, Color.rgb(230, 234, 245), isHeld, false);
                label(canvas, i == 0 ? "L3" : "R3", x, y, r * 0.8f, isHeld ? alpha(GLASS, 2.2f) : alpha(Color.WHITE, 2f));
            }
            if ((shown & (1 << BIT_DPAD)) != 0) {
                if (editing) editOutline(canvas, last[DPAD], last[DPAD + 1], last[DPAD + 2] * 0.95f);
                dpad(canvas, last[DPAD], last[DPAD + 1], last[DPAD + 2], editing ? 0 : (int) last[DPAD_HELD]);
            }
            if ((shown & (1 << BIT_STICK)) != 0) {
                boolean active = !editing && (flags & 8) != 0;
                float sr = last[7];
                // Held: the ring where the game library has it (its place; an older library's follows the thumb).
                float bx = active ? last[3] : last[TAIL], by = active ? last[4] : last[TAIL + 1];
                if (bx <= 0 && by <= 0) {  // an older game library: its default place
                    bx = 2.0f * sr;
                    by = getHeight() - 2.0f * sr;
                }
                if (editing) editOutline(canvas, bx, by, sr * 0.9f);
                if (sr > 0) stick(canvas, bx, by, sr, active ? last[5] : bx, active ? last[6] : by, active, null);
            }
            if ((shown & (1 << BIT_RIGHT)) != 0 && last[RIGHT + 2] > 0) {
                boolean active = !editing && last[RIGHT_KNOB + 2] != 0;
                float bx = last[RIGHT], by = last[RIGHT + 1], sr = last[RIGHT + 2];
                if (editing) editOutline(canvas, bx, by, sr * 0.9f);
                stick(canvas, bx, by, sr, active ? last[RIGHT_KNOB] : bx, active ? last[RIGHT_KNOB + 1] : by, active, "R");
            }
        }

        if (editing) {
            // The game's menu language when the game says it (flag 64), else the device's.
            boolean german = this.german || (flags & 64) != 0;
            if (last[CHOOSING] != 0) {
                chips(canvas, shown, german);
                return;
            }
            float dx = last[TAIL + 2], dy = last[TAIL + 3], dr = last[TAIL + 4];
            float fx = last[TAIL + 5], fy = last[TAIL + 6], fr = last[TAIL + 7];
            label(canvas, german ? "Tasten und Sticks an ihren Platz ziehen" : "Drag the buttons and the sticks into place",
                  getWidth() * 0.5f, dy - dr * 3.4f, dr * 0.9f, Color.WHITE);
            editPill(canvas, dx, dy, dr, german ? "Fertig" : "Done", Color.argb(235, 60, 160, 80));
            if (last[CHOOSE_PILL + 2] > 0) {
                editPill(canvas, last[CHOOSE_PILL], last[CHOOSE_PILL + 1], last[CHOOSE_PILL + 2],
                         german ? "Tasten" : "Buttons", Color.argb(235, 52, 92, 190));
            }
            editPill(canvas, fx, fy, fr, german ? "Standard" : "Default", Color.argb(235, 70, 80, 110));
        }
    }
}
