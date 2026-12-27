package de.pixdel.coreoflight;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The second screen (the Ayn Thor's lower one) while the launcher is in front: the selected game's soul gem videos,
 * muted, one after another (Bink 1 and 2, libbinkvideo.so). A tap on the right half shows the next video, on the left
 * half the one before. A game whose videos can't be played (Giants' early Bink 2, "KB2e") shows its Skylanders'
 * pictures instead, five seconds each. A tap with two fingers turns the videos' sound on (where the video is, and
 * the launcher's title music pauses) or off again; a speaker at the top right shows which. While a game runs, its own SecondScreen (the
 * portal) has the display.
 */
final class BottomScreen {
    private static final String TAG = "CoreOfLight";

    private final CoreOfLightActivity activity;
    private final DisplayManager displays;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Presentation presentation;
    private VideoView view;
    private boolean resumed;

    private String game = "";
    private List<File> videos = new ArrayList<>();
    private final Map<String, Integer> position = new HashMap<>();  // the video each game showed last
    private int current;
    private final Map<String, String> names = new HashMap<>();  // the pictures' Skylanders
    private static final long PICTURE_MILLIS = 5000;
    private String[] fallback = new String[0];
    private volatile boolean sound;  // the videos' sound (two fingers), the title music paused meanwhile
    private boolean soundReported;

    // Looks for the videos: hundreds of files opened on the SD card. On the main thread it held up the controller's
    // events, and a stick already let go went on over the cards.
    private final java.util.concurrent.ExecutorService search = java.util.concurrent.Executors.newSingleThreadExecutor();
    private String wanted = "";

    private void usePictures() {
        for (int i = 0; i + 1 < fallback.length; i += 2) {
            File f = new File(fallback[i]);
            videos.add(f);
            names.put(f.getPath(), fallback[i + 1]);
        }
    }
    private Player player;

    private final DisplayManager.DisplayListener listener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { update(); }
        @Override public void onDisplayRemoved(int id) {
            if (presentation != null && presentation.getDisplay().getDisplayId() == id) dismiss();
        }
        @Override public void onDisplayChanged(int id) {}
    };

    BottomScreen(CoreOfLightActivity activity) {
        this.activity = activity;
        this.displays = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
    }

    void resume() {
        resumed = true;
        if (displays != null) displays.registerDisplayListener(listener, handler);
        update();
    }

    void pause() {
        resumed = false;
        if (displays != null) displays.unregisterDisplayListener(listener);
        dismiss();
    }

    /**
     * The selected game ("ssa") and its rom folder, "" for none, and its Skylanders' pictures (a file, its name, ...)
     * for when it has no videos that can be played. Any thread.
     */
    void select(String key, String rom, String[] pictures) {
        handler.post(() -> {
            if (key.equals(wanted)) return;
            wanted = key;
            search.execute(() -> {
                List<File> found = key.isEmpty() ? new ArrayList<>() : findVideos(key, new File(rom));
                handler.post(() -> {
                    if (key.equals(wanted)) selected(key, found, pictures);
                });
            });
        });
    }

    private void selected(String key, List<File> found, String[] pictures) {
        if (key.equals(game)) return;
        if (!game.isEmpty()) position.put(game, current);
        game = key;
        names.clear();
        videos = found;
        fallback = pictures;
        if (videos.isEmpty()) usePictures();
        Integer last = position.get(key);
        current = last != null && last < videos.size() ? last : 0;
        Log.i(TAG, "bottom screen: " + key + ", " + videos.size() + " videos");
        if (presentation != null) play();
        update();
    }

    private void update() {
        if (resumed && !videos.isEmpty()) show(); else dismiss();
    }

    private Display secondDisplay() {
        if (displays == null) return null;
        Display[] list = displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        if (list.length > 0) return list[0];
        int main = activity.getWindowManager().getDefaultDisplay().getDisplayId();
        for (Display d : displays.getDisplays()) {
            if (d.getDisplayId() != main && d.isValid()) return d;
        }
        return null;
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
            view = new VideoView(presentation.getContext());
            presentation.setContentView(view);
            presentation.show();
            play();
        } catch (Throwable t) {
            Log.w(TAG, "bottom screen: " + t);
            presentation = null;
            view = null;
        }
    }

    private void dismiss() {
        stopPlayer();
        reportSound(false);
        if (presentation != null) {
            try {
                presentation.dismiss();
            } catch (Throwable ignored) {
            }
        }
        presentation = null;
        view = null;
    }

    private void step(int by) {
        if (videos.isEmpty()) return;
        current = Math.floorMod(current + by, videos.size());
        play();
    }

    private void play() {
        stopPlayer();
        if (view == null || videos.isEmpty()) return;
        File file = videos.get(current);
        String name = names.get(file.getPath());
        view.setName(name != null ? name : nameOf(file), name != null);
        player = new Player(videos.get(current), view);
        player.start();
        reportSound(sound && !file.getName().endsWith(".png"));
    }

    /** Two fingers: the sound on or off, where the video is. */
    private void toggleSound() {
        sound = !sound;
        if (view != null) view.invalidate();  // its speaker symbol
        // The player turns the sound on or off at its next frame, where the video is.
        reportSound(sound && !videos.isEmpty() && !videos.get(current).getName().endsWith(".png"));
    }

    /** The launcher's title music pauses while a video plays with its sound. */
    private void reportSound(boolean on) {
        if (on == soundReported) return;
        soundReported = on;
        try {
            Bridge.videoSound(on);
        } catch (Throwable t) {
            Log.w(TAG, "bottom screen: " + t);
        }
    }

    private void stopPlayer() {
        if (player != null) player.finish();
        player = null;
    }

    /** The player ended its video (or couldn't play it): the next one. */
    private void ended(Player which, boolean failed) {
        handler.post(() -> {
            if (which != player) return;
            if (failed && videos.size() > 0) {
                videos.remove(current);
                if (videos.isEmpty() && names.isEmpty()) usePictures();  // none of the videos played
                if (videos.isEmpty()) {
                    update();
                    return;
                }
                current = current % videos.size();
                play();
            } else {
                step(1);
            }
        });
    }

    // The game's soul gem videos: its movies without the logos, intros, cutscenes and credits.
    private static final String[] NOT_SOUL_GEMS = {
        "atvi", "xpec", "credit", "tfb", "sky_", "sl_", "fmv", "intro", "outro", "logo", "toysforbob", "darkexp",
        "ending", "attract", "trailer", "legal", "vv_", "kaos"
    };

    private static List<File> findVideos(String key, File rom) {
        List<File> out = new ArrayList<>();
        File[] files;
        if (key.equals("swapforce")) {
            files = new File(rom, "archives").listFiles((d, n) -> n.toLowerCase(Locale.ROOT).startsWith("soul_gem")
                    && n.toLowerCase(Locale.ROOT).endsWith(".bk2"));
        } else if (key.equals("trapteam")) {
            // soulGem_450.mov ... soulGem_485.mov; the rest are cutscenes (FMV*, *Exp) and logos.
            files = new File(rom, "movies").listFiles((d, n) -> n.toLowerCase(Locale.ROOT).startsWith("soulgem_"));
        } else {
            files = new File(rom, "movies").listFiles((d, n) -> {
                String l = n.toLowerCase(Locale.ROOT);
                if (!l.endsWith(".bik") && !l.endsWith(".mov") && !l.endsWith(".bk2")) return false;
                for (String skip : NOT_SOUL_GEMS) if (l.startsWith(skip)) return false;
                if (l.startsWith("exp", l.lastIndexOf('.') - 3)) return false;  // Trap Team's DarkExp.mov and the like
                return true;
            });
        }
        if (files == null) return out;
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : files) if (playable(f)) out.add(f);
        return out;
    }

    /** Bink 1 ("BIK") and Bink 2 ("KB2f" and later): what the decoder plays. */
    private static boolean playable(File f) {
        byte[] head = new byte[4];
        try (InputStream in = new FileInputStream(f)) {
            if (in.read(head) != 4) return false;
            if (head[0] == 'B' && head[1] == 'I' && head[2] == 'K') return true;
            // Bink 2 from "KB2f" (Swap Force) on; Giants' "KB2e" is older than the decoder knows.
            return head[0] == 'K' && head[1] == 'B' && head[2] == '2' && head[3] >= 'f';
        } catch (Exception e) {
            return false;
        }
    }

    /** "legendarychopchop.bik" → "Legendarychopchop", "Soul_Gem_BeeTree_Mix_360.bk2" → "BeeTree". */
    private static String nameOf(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        if (n.startsWith("Soul_Gem_")) n = n.substring(9);
        n = n.replace("_Mix_360", "").replace("soulGem_", "").replace('_', ' ');
        if (n.isEmpty() || n.matches("[0-9]+")) return "";  // Trap Team's are numbered: the video shows the name
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    /** Decodes one video on its own thread into two bitmaps, the view draws the newer. */
    private final class Player extends Thread {
        private final File file;
        private final VideoView view;
        private volatile boolean stop;

        Player(File file, VideoView view) {
            super("BottomScreenVideo");
            this.file = file;
            this.view = view;
        }

        void finish() {
            stop = true;
            interrupt();
        }

        /** A playing track for 16-bit sound, two seconds of room (Bink's first frames carry sound ahead). */
        private android.media.AudioTrack audioTrack(int rate, int channels) {
            try {
                android.media.AudioTrack t = new android.media.AudioTrack.Builder()
                        .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                        .setAudioFormat(new android.media.AudioFormat.Builder()
                                .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(rate)
                                .setChannelMask(channels == 2 ? android.media.AudioFormat.CHANNEL_OUT_STEREO
                                                              : android.media.AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(rate * channels * 2 * 2)
                        .setTransferMode(android.media.AudioTrack.MODE_STREAM)
                        .build();
                // Playing as soon as a little is there: by default a stream waits for a full buffer, which put the
                // sound seconds behind the picture.
                if (android.os.Build.VERSION.SDK_INT >= 31) t.setStartThresholdInFrames(Math.max(256, rate / 50));
                t.play();
                return t;
            } catch (Throwable e) {
                Log.w(TAG, "bottom screen: no sound, " + e);
                return null;
            }
        }

        /** A picture instead of a video, for a while. */
        private void showPicture() {
            Bitmap b = android.graphics.BitmapFactory.decodeFile(file.getAbsolutePath());
            if (b == null) {
                if (!stop) ended(this, true);
                return;
            }
            view.setFrame(b);
            try {
                Thread.sleep(PICTURE_MILLIS);
            } catch (InterruptedException e) {
                return;
            }
            if (!stop) ended(this, false);
        }

        @Override
        public void run() {
            if (file.getName().endsWith(".png")) {
                showPicture();
                return;
            }
            long handle = BinkVideo.open(file.getAbsolutePath());
            if (handle == 0) {
                Log.w(TAG, "bottom screen: can't play " + file);
                if (!stop) ended(this, true);
                return;
            }
            boolean failed = false;
            android.media.AudioTrack track = null;
            try {
                int[] audio = new int[2];
                BinkVideo.audioInfo(handle, audio);
                if (audio[0] > 0) BinkVideo.sound(handle, true);
                short[] pcm = new short[Math.max(1, audio[0]) * audio[1]];  // a second
                // Decoded sound the track had no room for yet (16-bit, interleaved).
                short[] pending = new short[pcm.length * 2];
                int pendingLength = 0;
                long decoded = 0;     // samples (per channel) decoded so far: the end of `pending` in the video's time
                long trackStart = 0;  // the video's time (ns) of the track's first sample
                android.media.AudioTimestamp stamp = new android.media.AudioTimestamp();
                long audioSeen = -1, audioSeenAt = 0;
                int[] info = new int[3];
                BinkVideo.info(handle, info);
                Bitmap[] frames = {
                    Bitmap.createBitmap(info[0], info[1], Bitmap.Config.ARGB_8888),
                    Bitmap.createBitmap(info[0], info[1], Bitmap.Config.ARGB_8888)
                };
                long frameNanos = Math.max(1, info[2]) * 1000L;
                long due = SystemClock.elapsedRealtimeNanos();
                for (int i = 0; !stop; ++i) {
                    Bitmap target = frames[i & 1];
                    int got;
                    synchronized (target) {
                        got = BinkVideo.next(handle, target);
                    }
                    // The sound is always decoded (cheaply), so that turning it on goes on from this frame: what
                    // lies before the picture is dropped while it's off, the rest waits for the track.
                    if (audio[0] > 0) {
                        for (int n; (n = BinkVideo.pcm(handle, pcm)) > 0; ) {
                            if (pendingLength + n > pending.length) {
                                pending = java.util.Arrays.copyOf(pending, (pendingLength + n) * 2);
                            }
                            System.arraycopy(pcm, 0, pending, pendingLength, n);
                            pendingLength += n;
                            decoded += n / audio[1];
                        }
                        if (track != null && !sound) {
                            track.pause();
                            track.flush();
                            track.release();
                            track = null;
                        }
                        if (track == null) {
                            // Drop what lies before this frame's time.
                            long pictureSample = i * frameNanos * audio[0] / 1000000000L;
                            long pendingStart = decoded - pendingLength / audio[1];
                            int drop = (int) Math.min(pendingLength, Math.max(0, pictureSample - pendingStart) * audio[1]);
                            if (drop > 0) {
                                System.arraycopy(pending, drop, pending, 0, pendingLength - drop);
                                pendingLength -= drop;
                            }
                            if (sound) {
                                track = audioTrack(audio[0], audio[1]);
                                // The track's first sample is the video's time of the first one still waiting.
                                trackStart = (decoded - pendingLength / audio[1]) * 1000000000L / audio[0];
                            }
                        }
                        if (track != null && pendingLength > 0) {
                            int written = track.write(pending, 0, pendingLength,
                                    android.media.AudioTrack.WRITE_NON_BLOCKING);
                            if (written > 0) {
                                System.arraycopy(pending, written, pending, 0, pendingLength - written);
                                pendingLength -= written;
                            }
                        }
                    }
                    if (got <= 0) {
                        failed = got < 0 && i == 0;
                        break;
                    }
                    view.setFrame(target);
                    due += frameNanos;
                    // With sound the picture follows the sound's clock (what has been heard), so they stay together.
                    boolean followed = false;
                    while (track != null && !stop) {
                        long now = System.nanoTime();
                        long heard;
                        if (track.getTimestamp(stamp)) {
                            heard = stamp.framePosition * 1000000000L / audio[0] + (now - stamp.nanoTime);
                        } else {
                            heard = (track.getPlaybackHeadPosition() & 0xFFFFFFFFL) * 1000000000L / audio[0];
                        }
                        heard += trackStart;
                        if (heard / 1000000 != audioSeen) {
                            audioSeen = heard / 1000000;
                            audioSeenAt = now;
                        }
                        // A clock that stands (the sound not started, or stopped) for long: the wall clock instead.
                        if (now - audioSeenAt > 300000000L) break;
                        long ahead = (i + 1) * frameNanos - heard;
                        if (ahead <= 0) {
                            followed = true;
                            break;
                        }
                        Thread.sleep(Math.max(1, Math.min(ahead / 1000000, 20)));
                    }
                    if (followed) {
                        due = SystemClock.elapsedRealtimeNanos();
                        continue;
                    }
                    long wait = due - SystemClock.elapsedRealtimeNanos();
                    if (wait > 0) {
                        Thread.sleep(wait / 1000000, (int) (wait % 1000000));
                    } else if (wait < -frameNanos * 10) {
                        due = SystemClock.elapsedRealtimeNanos();  // far behind: no catching up
                    }
                }
            } catch (InterruptedException ignored) {
            } finally {
                if (track != null) {
                    track.pause();
                    track.flush();
                    track.release();
                }
                BinkVideo.close(handle);
            }
            if (!stop) ended(this, failed);
        }
    }

    /** The video fitted into the screen, black around it; taps go to the previous or next video. */
    private final class VideoView extends View {
        private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shade = new Paint();
        private volatile Bitmap frame;
        private String name = "";
        private boolean nameAlways;  // a picture's: the whole time
        private final Paint speaker = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path cone = new android.graphics.Path();
        private boolean twoFingers;  // this touch became a two-finger tap: no next or previous
        private long nameSince;
        private final Rect source = new Rect();
        private final RectF target = new RectF();

        VideoView(Context c) {
            super(c);
            setBackgroundColor(Color.BLACK);
            label.setColor(Color.rgb(255, 215, 90));
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setTextAlign(Paint.Align.CENTER);
            label.setShadowLayer(6, 0, 2, Color.BLACK);
            shade.setColor(Color.argb(110, 0, 0, 0));
        }

        void setFrame(Bitmap b) {
            frame = b;
            postInvalidateOnAnimation();
        }

        void setName(String n, boolean always) {
            name = n;
            nameAlways = always;
            nameSince = SystemClock.uptimeMillis();
            frame = null;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Bitmap b = frame;
            if (b != null) {
                synchronized (b) {
                    // A picture (a Skylander) a little smaller, above its name.
                    float room = nameAlways ? 0.8f : 1f;
                    float scale = room * Math.min(getWidth() / (float) b.getWidth(), getHeight() / (float) b.getHeight());
                    float w = b.getWidth() * scale, h = b.getHeight() * scale;
                    source.set(0, 0, b.getWidth(), b.getHeight());
                    float top = nameAlways ? getHeight() * 0.04f : (getHeight() - h) / 2;
                    target.set((getWidth() - w) / 2, top, (getWidth() + w) / 2, top + h);
                    canvas.drawBitmap(b, source, target, picture);
                }
            }
            // The Skylander's name for a moment after each change.
            long age = SystemClock.uptimeMillis() - nameSince;
            if (!nameAlways) drawSpeaker(canvas);  // videos only: the pictures have no sound
            if (nameAlways) age = 0;
            if (!name.isEmpty() && age < 3000) {
                float size = getHeight() / 16f;
                label.setTextSize(size);
                int alpha = age < 2500 ? 255 : (int) (255 * (3000 - age) / 500);
                label.setAlpha(alpha);
                shade.setAlpha(alpha * 110 / 255);
                float y = getHeight() - size * 0.9f;
                canvas.drawRect(0, y - size * 1.2f, getWidth(), y + size * 0.5f, shade);
                canvas.drawText(name, getWidth() / 2f, y, label);
                if (!nameAlways) postInvalidateDelayed(50);
            }
        }

        /** Top right: a speaker with sound waves while the sound is on, struck through while it's off. */
        private void drawSpeaker(Canvas canvas) {
            float u = getHeight() / 26f, x = getWidth() - u * 3.6f, y = u * 1.6f;
            speaker.setShadowLayer(u * 0.3f, 0, u * 0.08f, Color.BLACK);
            speaker.setColor(Color.argb(sound ? 230 : 170, 255, 255, 255));
            speaker.setStyle(Paint.Style.FILL);
            cone.reset();
            cone.moveTo(x, y - u * 0.35f);
            cone.lineTo(x + u * 0.45f, y - u * 0.35f);
            cone.lineTo(x + u * 1.05f, y - u * 0.9f);
            cone.lineTo(x + u * 1.05f, y + u * 0.9f);
            cone.lineTo(x + u * 0.45f, y + u * 0.35f);
            cone.lineTo(x, y + u * 0.35f);
            cone.close();
            canvas.drawPath(cone, speaker);
            speaker.setStyle(Paint.Style.STROKE);
            speaker.setStrokeCap(Paint.Cap.ROUND);
            speaker.setStrokeWidth(u * 0.16f);
            if (sound) {
                for (int w = 1; w <= 2; ++w) {
                    float r = u * (0.55f + 0.45f * w);
                    canvas.drawArc(x + u * 0.9f - r, y - r, x + u * 0.9f + r, y + r, -45, 90, false, speaker);
                }
            } else {
                speaker.setColor(Color.rgb(235, 80, 70));
                canvas.drawLine(x - u * 0.2f, y + u * 1.0f, x + u * 2.0f, y - u * 1.0f, speaker);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    twoFingers = false;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (!twoFingers && e.getPointerCount() == 2) {
                        twoFingers = true;
                        toggleSound();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (!twoFingers) step(e.getX() < getWidth() / 2f ? -1 : 1);
                    performClick();
                    break;
                default:
                    break;
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }
}
