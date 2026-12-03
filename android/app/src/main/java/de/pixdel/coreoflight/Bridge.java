package de.pixdel.coreoflight;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.util.List;

/**
 * What the launcher's native side (src/android/android_jni.cpp) asks of Android: folders, the storage permission and
 * starting a game. Static methods, called from SDL's thread and the launcher's own threads.
 */
public final class Bridge {
    private static final String TAG = "CoreOfLight";

    private Bridge() {}

    private static Context context() {
        return org.libsdl.app.SDL.getContext();
    }

    public static String filesDir() {
        return context().getFilesDir().getAbsolutePath();
    }

    /** The device's language as a tag ("de-DE"). */
    public static String language() {
        return java.util.Locale.getDefault().toLanguageTag();
    }

    public static String cacheDir() {
        return context().getCacheDir().getAbsolutePath();
    }

    /** The device's shared storage (/storage/emulated/0): Documents/Skylanders lives there. */
    public static String sharedStorage() {
        return Environment.getExternalStorageDirectory().getAbsolutePath();
    }

    /** The first mounted microSD card's root (/storage/XXXX-XXXX), or "". */
    public static String sdCard() {
        File[] dirs = context().getExternalFilesDirs(null);
        for (int i = 1; i < dirs.length; ++i) {
            File d = dirs[i];
            if (d == null || !Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(d))) continue;
            String path = d.getAbsolutePath();
            int at = path.indexOf("/Android/data/");
            if (at > 0) return path.substring(0, at);
        }
        return "";
    }

    public static boolean allFilesAccess() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager();
    }

    /** Android's page for "All files access" for this app. */
    public static void askAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        Context c = context();
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            Intent i = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        }
    }

    /** Starts a game (de.pixdel.ssarecomp.SSAActivity in the ":game" process); "" when started, else why not. */
    public static String startGame(String key, String libs, String rom, String userData, String config, String[] args) {
        Context c = context();
        if (!new File(libs, "libmain.so").isFile()) return "the game's package is not installed (" + libs + ")";
        Intent i = new Intent();
        i.setClassName(c.getPackageName(), "de.pixdel.ssarecomp.SSAActivity");
        i.putExtra("game", key);
        i.putExtra("libs", libs);
        i.putExtra("rom", rom);
        i.putExtra("userdata", userData);
        i.putExtra("config", config);
        // As a list: an argument may hold spaces (the profile's name in --user_name).
        if (args != null && args.length > 0) i.putExtra("argv", args);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
        } catch (Throwable t) {
            Log.e(TAG, "startGame: " + t);
            return t.toString();
        }
        Log.i(TAG, "started " + key + " from " + libs);
        return "";
    }

    /** A game's process (":game") is running. */
    public static boolean gameRunning() {
        Context c = context();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> list = am != null ? am.getRunningAppProcesses() : null;
        if (list == null) return false;
        String game = c.getPackageName() + ":game";
        for (ActivityManager.RunningAppProcessInfo p : list) {
            if (game.equals(p.processName)) return true;
        }
        return false;
    }
}
