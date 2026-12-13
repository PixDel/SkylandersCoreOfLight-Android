package de.pixdel.coreoflight;

import android.app.ActivityManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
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

    /** The second screen's video plays with its sound: the launcher's title music pauses (android_jni.cpp). */
    static native void videoSound(boolean on);

    static volatile String bottomKey = "", bottomRom = "";
    static volatile String[] bottomPictures = new String[0];
    static volatile boolean bottomGerman;  // the launcher's language

    /**
     * The game the launcher has selected ("ssa", its rom folder), "" for none: its videos on the second screen, or
     * where none can be played its Skylanders' pictures (a file, its name, the next file, ...).
     */
    public static void bottomVideos(String key, String rom, String[] pictures, boolean german) {
        bottomGerman = german;
        bottomKey = key;
        bottomRom = rom;
        bottomPictures = pictures != null ? pictures : new String[0];
        BottomScreen screen = CoreOfLightActivity.bottomScreen;
        if (screen != null) screen.select(key, rom, bottomPictures);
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
        boolean settingsRun = false;
        if (args != null) {
            for (String a : args) {
                if (a != null && a.startsWith("--settings_schema")) settingsRun = true;
            }
        }
        // A run that only writes a game's settings list (after an update) ends by itself within seconds: waited for.
        // Brought to the front instead, its activity would come back in a new process that knows no game.
        if (settingsRunRecently()) endSettingsRun(8000);
        // One game at a time: the game's activity is a single instance, a second start would land in the running one.
        if (gameRunning()) {
            if (!settingsRun) showGame();
            return "a game is already running";
        }
        settingsRunAt = settingsRun ? android.os.SystemClock.elapsedRealtime() : 0;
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

    private static volatile long settingsRunAt;

    /** Waits until the settings list's run has ended; one that hangs is ended after `ms`. */
    private static void endSettingsRun(long ms) {
        long until = android.os.SystemClock.elapsedRealtime() + ms;
        while (gameRunning() && android.os.SystemClock.elapsedRealtime() < until) android.os.SystemClock.sleep(50);
        int pid = gamePid();
        if (pid == 0) return;
        Log.w(TAG, "the settings list's run hangs: ended");
        android.os.Process.killProcess(pid);
        for (int i = 0; i < 40 && gameRunning(); ++i) android.os.SystemClock.sleep(50);
    }

    /** A game was started only for its settings list in the last 40 s (and no game since). */
    static boolean settingsRunRecently() {
        return settingsRunAt != 0 && android.os.SystemClock.elapsedRealtime() - settingsRunAt < 40000;
    }

    /**
     * Brings the running game to the front; false when none runs. The game's activity is a single instance: starting it
     * again only brings the running one forward (its task is not in the recent apps list, which shares the launcher's
     * affinity, so ActivityManager.getAppTasks doesn't see it).
     */
    public static boolean showGame() {
        if (settingsRunRecently() || !gameRunning()) return false;
        Context c = context();
        Intent i = new Intent();
        i.setClassName(c.getPackageName(), "de.pixdel.ssarecomp.SSAActivity");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try {
            c.startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "showGame: " + t);
            return false;
        }
        Log.i(TAG, "showGame: the running game to the front");
        return true;
    }

    /** The app's versionName ("0.1.0"). */
    public static String appVersion() {
        Context c = context();
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    private static final String INSTALL_STATUS = "de.pixdel.coreoflight.INSTALL_STATUS";
    private static boolean installReceiver;

    /**
     * Installs a downloaded APK of this app with Android's package installer (it asks the player first). "" when
     * handed over, "allow" when installs from this app must be allowed first (that settings page opens), else why not.
     */
    public static String installApk(String path) {
        Context c = context();
        File apk = new File(path);
        if (!apk.isFile()) return "no such file: " + path;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !c.getPackageManager().canRequestPackageInstalls()) {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                c.startActivity(i);
            } catch (Throwable ignored) {
            }
            return "allow";
        }
        synchronized (Bridge.class) {
            if (!installReceiver) {
                // The installer's answer: when it needs the player's yes, its own screen comes up.
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                            if (confirm != null) {
                                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                context.startActivity(confirm);
                            }
                        } else if (status != PackageInstaller.STATUS_SUCCESS) {
                            Log.w(TAG, "update not installed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                        }
                    }
                };
                IntentFilter filter = new IntentFilter(INSTALL_STATUS);
                if (Build.VERSION.SDK_INT >= 33) {
                    c.getApplicationContext().registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    c.getApplicationContext().registerReceiver(receiver, filter);
                }
                installReceiver = true;
            }
        }
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int id = -1;
        try {
            id = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(id)) {
                try (InputStream in = new FileInputStream(apk);
                     OutputStream out = session.openWrite("update.apk", 0, apk.length())) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                    session.fsync(out);
                }
                Intent status = new Intent(INSTALL_STATUS).setPackage(c.getPackageName());
                int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                PendingIntent pending = PendingIntent.getBroadcast(c, id, status, flags);
                session.commit(pending.getIntentSender());
            }
        } catch (Throwable t) {
            Log.e(TAG, "installApk: " + t);
            if (id >= 0) {
                try {
                    installer.abandonSession(id);
                } catch (Throwable ignored) {
                }
            }
            return t.toString();
        }
        Log.i(TAG, "update handed to the package installer: " + path);
        return "";
    }

    /** A game's process (":game") is running. */
    public static boolean gameRunning() {
        return gamePid() != 0;
    }

    private static int gamePid() {
        Context c = context();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> list = am != null ? am.getRunningAppProcesses() : null;
        if (list == null) return 0;
        String game = c.getPackageName() + ":game";
        for (ActivityManager.RunningAppProcessInfo p : list) {
            if (game.equals(p.processName)) return p.pid;
        }
        return 0;
    }
}
