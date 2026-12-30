package de.pixdel.ssarecomp;

import android.util.Log;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.util.ArrayList;

/**
 * Core of Light for Android: one game, started by the launcher (de.pixdel.coreoflight.Bridge.startGame) in its own
 * process (":game"). The same class for every game: the four Android ports share this Java side (their native code
 * calls de.pixdel.ssarecomp.SSAActivity and SecondScreen by name), so it lives here once. Taken from SSARecomp-Android's
 * SSAActivity; what differs: the game's libraries come from its package folder in the app's files/ (loaded by path,
 * not from the APK), and its folders come from the launcher's intent instead of GameStorage.
 *
 * Intent extras: "game" (ssa, giants, swapforce, trapteam), "libs" (the folder with libmain.so and the libraries next
 * to it), "rom" (the disc's files), "userdata" (Documents/Skylanders/<game>: saves and settings; its parent holds the
 * figures every game shares), "config" (the game's settings file), "argv" (the launcher's arguments) and
 * "args" (more arguments by hand, separated by spaces).
 */
public class SSAActivity extends SDLActivity {
    private static final String TAG = "CoreOfLightGame";

    /** Always landscape, never turned (the owner's wish, 2026-11-29). */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    private String extra(String name) {
        return getIntent() != null ? getIntent().getStringExtra(name) : null;
    }

    private File libs() {
        String libs = extra("libs");
        return libs != null ? new File(libs) : new File(getApplicationInfo().nativeLibraryDir);
    }

    @Override
    protected void onCreate(android.os.Bundle savedInstanceState) {
        // In Core of Light without a game (its launcher brought a game forward that was just ending): nothing to run.
        // It would load the launcher's own library and come back again and again.
        if (extra("libs") == null && getPackageName().equals("de.pixdel.coreoflight")) {
            Log.w(TAG, "no game to run: closed");
            finishAndRemoveTask();
            android.os.Process.killProcess(android.os.Process.myPid());
            return;
        }
        super.onCreate(savedInstanceState);
        // No background behind Android's bars: the hidden status bar's was drawn over the game as a black strip, 55 rows
        // high on the Ayn Thor.
        // (Without the flag Android takes black, whatever the colour says.)
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        getWindow().setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        hideBars();
        preferDisplayRate(displayRate());
        if (secondScreenWanted()) secondScreen = new SecondScreen(this);
        watchDriver();
        if (mLayout != null) {
            mLayout.addView(new TouchOverlayView(this), new android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * Android's bars hidden, the game behind them. SDL asks for that only once: back from another app or from standby
     * the status bar stood over the picture (Ayn Thor). By Sheppple (SkylandersCoreOfLight-Android #1).
     */
    private void hideBars() {
        if (android.os.Build.VERSION.SDK_INT < 30) return;  // SDL's own flags
        android.view.Window window = getWindow();
        window.setDecorFitsSystemWindows(false);
        android.view.WindowInsetsController bars = window.getDecorView().getWindowInsetsController();
        if (bars == null) return;
        bars.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        bars.hide(android.view.WindowInsets.Type.systemBars());
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    // The portal on a second screen (the Ayn Thor's lower one), SecondScreen.java.
    private SecondScreen secondScreen;

    private boolean resumed;

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (secondScreen != null) secondScreen.start();
    }

    /**
     * The game's settings menu turned second_screen_portal on or off (skylanders-portal portal_menu.cpp): the portal
     * comes up on the second screen, or lets go of it so another app can use it. Any thread.
     */
    public void setSecondScreen(boolean on) {
        runOnUiThread(() -> {
            if (on && secondScreen == null) {
                secondScreen = new SecondScreen(this);
                if (resumed) secondScreen.start();
            } else if (!on && secondScreen != null) {
                secondScreen.stop();
                secondScreen = null;
            }
        });
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (secondScreen != null) secondScreen.stop();
        super.onPause();
    }

    private File config() {
        String c = extra("config");
        return c != null ? new File(c) : new File(getFilesDir(), "game.toml");
    }

    /** second_screen_portal = false in the game's settings (or the extra arguments) turns it off. */
    private boolean secondScreenWanted() {
        java.util.regex.Pattern off = java.util.regex.Pattern.compile("second_screen_portal[ \\t]*=[ \\t]*false");
        String extra = extra("args");
        if (extra != null && off.matcher(extra.replace("--", "")).find()) return false;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(config()))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (off.matcher(line).find()) return false;
            }
        } catch (java.io.IOException ignored) {
        }
        return true;
    }

    /**
     * The display's rate for this start: android_display_rate from the extra arguments or the settings file (0 = the
     * system's). Not set: 60, or 120 when the game's frame rate limit is above 60, as the picture could not show more.
     */
    private int displayRate() {
        int rate = number("android_display_rate", -1);
        if (rate >= 0) return rate;
        return number("frame_rate_limit", 60) > 60 ? 120 : 60;
    }

    /** A number setting from the extra arguments, else the settings file, else {@code fallback}. */
    private int number(String name, int fallback) {
        String extra = extra("args");
        if (extra != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("--" + name + "=(\\d{1,6})").matcher(extra);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        java.util.regex.Pattern line = java.util.regex.Pattern.compile("^\\s*" + name + "\\s*=\\s*\"?(\\d{1,6})");
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(config()))) {
            for (String l; (l = r.readLine()) != null; ) {
                java.util.regex.Matcher m = line.matcher(l);
                if (m.find()) return Integer.parseInt(m.group(1));
            }
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    private void preferDisplayRate(int rate) {
        if (rate <= 0) return;
        try {
            android.view.Display display = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode current = display.getMode();
            android.view.Display.Mode best = null;
            for (android.view.Display.Mode mode : display.getSupportedModes()) {
                if (mode.getPhysicalWidth() != current.getPhysicalWidth()
                        || mode.getPhysicalHeight() != current.getPhysicalHeight()) {
                    continue;
                }
                if (Math.abs(mode.getRefreshRate() - rate) < 1.0f) best = mode;
            }
            if (best != null) {
                android.view.WindowManager.LayoutParams params = getWindow().getAttributes();
                params.preferredDisplayModeId = best.getModeId();
                getWindow().setAttributes(params);
            }
        } catch (Throwable t) {
            Log.w(TAG, "no " + rate + " Hz display mode: " + t);
        }
    }

    // The game's libraries from its package folder, by path, in the order their dependencies need (a library's
    // DT_NEEDED is found among the loaded ones by its name). The GPU plugin and the driver hooks next to libmain.so
    // are opened by the game itself from that folder.
    private static final String[] LIBRARIES = {"c++_shared", "SDL3", "rexruntime", "main"};

    @Override
    protected String[] getLibraries() {
        return LIBRARIES;
    }

    @Override
    public void loadLibraries() {
        File dir = libs();
        for (String name : LIBRARIES) {
            File f = new File(dir, "lib" + name + ".so");
            if (f.isFile()) {
                System.load(f.getAbsolutePath());
            } else if (name.equals("c++_shared")) {
                System.loadLibrary(name);  // the launcher's own copy
            } else if (!name.equals("rexruntime")) {
                throw new UnsatisfiedLinkError("missing " + f);
            }
        }
    }

    @Override
    protected String getMainSharedObject() {
        return new File(libs(), "libmain.so").getAbsolutePath();
    }

    @Override
    protected String[] getArguments() {
        ArrayList<String> args = new ArrayList<>();
        String rom = extra("rom"), userData = extra("userdata");
        if (rom != null) args.add("--game_data_root=" + rom);
        if (userData != null) {
            new File(userData).mkdirs();
            args.add("--user_data_root=" + userData);
        }
        args.add("--config_file=" + config().getAbsolutePath());
        // The game asks for the rate on its own surface too (rexglue, 60 by default): the same one.
        if (displayRate() > 60) args.add("--android_display_rate=" + displayRate());
        // No gpu_backend here: the settings file chooses the renderer (Standard or New Vulkan), both run on Vulkan.
        // Mesa Turnip (MIT) for Adreno GPUs (Qualcomm's own driver draws the 3D scene flat): the one Core of Light
        // downloaded or took from a file into files/drivers (src/drivers.h). The game says it if it doesn't load.
        File driver = driverFile();
        if (driver != null) args.add("--vulkan_driver_custom=" + driver.getAbsolutePath());
        // The launcher's arguments, each whole ("argv": a profile's name holds spaces), then more by hand ("args").
        String[] argv = getIntent() != null ? getIntent().getStringArrayExtra("argv") : null;
        if (argv != null) java.util.Collections.addAll(args, argv);
        String extra = extra("args");
        if (extra != null && !extra.trim().isEmpty()) {
            for (String a : extra.trim().split("[ \\t]+")) args.add(a);
        }
        Log.i(TAG, "arguments: " + args);
        return args.toArray(new String[0]);
    }

    /** The driver Core of Light installed into files/drivers (src/drivers.h), on an Adreno with Android 11+; else null. */
    private File driverFile() {
        if (!isAdreno() || android.os.Build.VERSION.SDK_INT < 30) return null;
        File[] custom = new File(getFilesDir(), "drivers").listFiles((d, n) -> n.endsWith(".so"));
        return custom != null && custom.length > 0 ? custom[0] : null;
    }

    private final long startedAt = System.currentTimeMillis();

    /**
     * Whether the driver really loaded, seen from here, so that a game package from before the game said it itself
     * (rexglue's ReportAndroidDriver) says it too: the game copies the driver to files/gpu_driver and loads it from
     * there when it makes its Vulkan instance, in its first seconds. Loaded: the note load_failed.txt goes. Not loaded
     * after 45 s in front: the note is written and the player told, unless the game did both on this start already.
     * Nothing when the game is set to the system's driver or only lists its settings (--settings_schema).
     */
    private void watchDriver() {
        final File driver = driverFile();
        if (driver == null || argsHold("settings_schema") || argsHold("vulkan_driver=")) return;
        final String choice = configValue("vulkan_driver_choice");
        if ("system".equals(choice)) return;
        final File note = new File(driver.getParentFile(), "load_failed.txt");
        final String mapped = "/gpu_driver/" + driver.getName();
        Thread watch = new Thread(() -> {
            int seen = 0;
            while (seen < 45) {
                if (driverMapped(mapped)) {
                    if (note.delete()) Log.i(TAG, "driver: " + driver.getName() + " loaded, its old note removed");
                    return;
                }
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                if (resumed) seen++;
            }
            if (note.isFile() && note.lastModified() >= startedAt - 2000) return;  // the game said it itself
            String name = driverName(driver);
            Log.e(TAG, "driver: " + name + " isn't loaded after 45 s; the game runs on the system's");
            try (java.io.FileWriter out = new java.io.FileWriter(note)) {
                out.write(name + "\nnot loaded (seen by Core of Light)\n");
            } catch (java.io.IOException e) {
                Log.w(TAG, "driver: no note: " + e);
            }
            final boolean german = gameIsGerman();
            final String title = german ? "Grafiktreiber l\u00E4dt nicht" : "Graphics driver doesn't load";
            final String text = german
                    ? "Der Grafiktreiber \u201E" + name + "\u201C l\u00E4dt auf diesem Ger\u00E4t nicht. Das Spiel "
                      + "l\u00E4uft jetzt mit dem Treiber des Systems, der es fehlerhaft zeichnen kann.\n\nW\u00E4hle in "
                      + "Core of Light unter Launcher-Einstellungen \u2192 Grafiktreiber einen anderen."
                    : "The graphics driver \u201C" + name + "\u201D doesn't load on this device. The game now runs on "
                      + "the system's driver, which can draw it wrong.\n\nChoose another one in Core of Light: "
                      + "Launcher settings \u2192 Graphics driver.";
            runOnUiThread(() -> {
                if (isFinishing()) return;
                try {
                    new android.app.AlertDialog.Builder(this).setTitle(title).setMessage(text)
                            .setPositiveButton("OK", null).show();
                } catch (Throwable t) {
                    Log.w(TAG, "driver: no dialog: " + t);
                }
            });
        }, "driver-watch");
        watch.setDaemon(true);
        watch.start();
    }

    private static boolean driverMapped(String suffix) {
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader("/proc/self/maps"))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.endsWith(suffix)) return true;
            }
        } catch (java.io.IOException ignored) {
        }
        return false;
    }

    /** The name Core of Light gave the driver (driver.txt beside it, e.g. "Turnip T30"), else its file's. */
    private static String driverName(File driver) {
        try (java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.FileReader(new File(driver.getParentFile(), "driver.txt")))) {
            String name = r.readLine();
            if (name != null && !name.trim().isEmpty()) return name.trim();
        } catch (java.io.IOException ignored) {
        }
        String file = driver.getName();
        return file.endsWith(".so") ? file.substring(0, file.length() - 3) : file;
    }

    /** Whether the launcher's or the extra arguments hold this text. */
    private boolean argsHold(String text) {
        String[] argv = getIntent() != null ? getIntent().getStringArrayExtra("argv") : null;
        if (argv != null) {
            for (String a : argv) {
                if (a != null && a.contains(text)) return true;
            }
        }
        String extra = extra("args");
        return extra != null && extra.contains(text);
    }

    /** A setting's value from the game's settings file (key = "value" or key = value), else null. */
    private String configValue(String key) {
        java.util.regex.Pattern line = java.util.regex.Pattern.compile(
                "^\\s*" + key + "\\s*=\\s*\"?([^\"#]*?)\"?\\s*(#.*)?$");
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(config()))) {
            for (String l; (l = r.readLine()) != null; ) {
                java.util.regex.Matcher m = line.matcher(l);
                if (m.find()) return m.group(1).trim();
            }
        } catch (java.io.IOException ignored) {
        }
        return null;
    }

    /** The game's language as its menus have it (user_language 3 = German, or language = german), else the device's. */
    boolean gameIsGerman() {
        String user = configValue("user_language"), language = configValue("language");
        if ("3".equals(user) || "german".equals(language)) return true;
        if ((user == null || user.isEmpty()) && (language == null || language.isEmpty() || "auto".equals(language))) {
            return "de".equals(java.util.Locale.getDefault().getLanguage());
        }
        return false;
    }

    /** Called by the game (settings menu "quit"): back to the launcher, and this process ends. */
    public void quitGame() {
        Log.i(TAG, "quitting");
        runOnUiThread(() -> {
            finishAndRemoveTask();
            android.content.Intent launcher = new android.content.Intent();
            launcher.setClassName(getPackageName(), "de.pixdel.coreoflight.CoreOfLightActivity");
            launcher.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            launcher.putExtra("game_ended", true);  // CoreOfLightActivity: not brought back while this process ends
            try {
                startActivity(launcher);
            } catch (Throwable ignored) {
            }
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                    () -> android.os.Process.killProcess(android.os.Process.myPid()), 300);
        });
    }

    private static native void nativeBackPressed();
    private static native void nativeSurfaceDestroyed();
    private static native void nativeSurfaceCreated();

    private static final class SSASurface extends org.libsdl.app.SDLSurface {
        SSASurface(android.content.Context context) {
            super(context);
        }

        @Override
        public void surfaceCreated(android.view.SurfaceHolder holder) {
            super.surfaceCreated(holder);
            try {
                nativeSurfaceCreated();
            } catch (UnsatisfiedLinkError e) {
                Log.w(TAG, "nativeSurfaceCreated: " + e);
            }
        }

        @Override
        public void surfaceDestroyed(android.view.SurfaceHolder holder) {
            try {
                nativeSurfaceDestroyed();
            } catch (UnsatisfiedLinkError e) {
                Log.w(TAG, "nativeSurfaceDestroyed: " + e);
            }
            super.surfaceDestroyed(holder);
        }
    }

    @Override
    protected org.libsdl.app.SDLSurface createSDLSurface(android.content.Context context) {
        return new SSASurface(context);
    }

    /** Android's Back opens the game's settings menu (or closes it) instead of leaving the game. */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
            int source = event.getSource();
            boolean pad = (source & android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD
                    || (source & android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK;
            if (!pad) {
                if (event.getAction() == android.view.KeyEvent.ACTION_UP && !event.isCanceled()) onBackPressed();
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        try {
            nativeBackPressed();
        } catch (UnsatisfiedLinkError e) {
            super.onBackPressed();
        }
    }

    private static boolean isAdreno() {
        String soc = android.os.Build.VERSION.SDK_INT >= 31 ? android.os.Build.SOC_MANUFACTURER : "";
        String hw = android.os.Build.HARDWARE + " " + android.os.Build.BOARD;
        return soc.equalsIgnoreCase("QTI") || soc.toLowerCase(java.util.Locale.ROOT).contains("qualcomm")
                || hw.toLowerCase(java.util.Locale.ROOT).matches(".*(qcom|qualcomm|sm\\d|kalama|pineapple|sun|taro|lahaina).*");
    }

    /** Called by the game (settings menu): starts it again in a new process, with the same intent. */
    public void restartGame() {
        android.content.Intent intent = new android.content.Intent(this, RestartActivity.class);
        intent.putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid());
        intent.putExtra(RestartActivity.EXTRA_GAME_INTENT, new android.content.Intent(getIntent()));
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        Log.i(TAG, "restarting");
        android.os.Process.killProcess(android.os.Process.myPid());
    }
}
