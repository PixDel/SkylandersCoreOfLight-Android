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
        super.onCreate(savedInstanceState);
        preferDisplayRate(displayRate());
        if (secondScreenWanted()) secondScreen = new SecondScreen(this);
        if (mLayout != null) {
            mLayout.addView(new TouchOverlayView(this), new android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        }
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

    /** android_display_rate from the extra arguments or the settings file; 60 when not set, 0 = the system's. */
    private int displayRate() {
        java.util.regex.Pattern arg = java.util.regex.Pattern.compile("--android_display_rate=(\\d+)");
        String extra = extra("args");
        if (extra != null) {
            java.util.regex.Matcher m = arg.matcher(extra);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        java.util.regex.Pattern line = java.util.regex.Pattern.compile("^\\s*android_display_rate\\s*=\\s*(\\d+)");
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(config()))) {
            for (String l; (l = r.readLine()) != null; ) {
                java.util.regex.Matcher m = line.matcher(l);
                if (m.find()) return Integer.parseInt(m.group(1));
            }
        } catch (Throwable ignored) {
        }
        return 60;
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
        args.add("--gpu_backend=vulkan");
        // Mesa Turnip (MIT) for Adreno GPUs, once in the app (Qualcomm's own driver draws the 3D scene flat).
        File bundled = new File(getApplicationInfo().nativeLibraryDir, "libvulkan_turnip.so");
        if (bundled.isFile() && isAdreno() && android.os.Build.VERSION.SDK_INT >= 30) {
            args.add("--vulkan_driver_bundled=" + bundled.getAbsolutePath());
        }
        File drivers = new File(getFilesDir(), "drivers");
        File[] custom = drivers.listFiles((d, n) -> n.endsWith(".so"));
        if (custom != null && custom.length > 0) args.add("--vulkan_driver_custom=" + custom[0].getAbsolutePath());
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
