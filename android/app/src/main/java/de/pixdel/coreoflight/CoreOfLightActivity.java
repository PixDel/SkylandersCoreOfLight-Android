package de.pixdel.coreoflight;

import android.app.AlertDialog;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.util.Log;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Core of Light for Android: tsapZ's launcher (Dear ImGui on SDL3 and OpenGL ES 3, libmain.so built from the same
 * sources as on Windows and Linux) in this app's own process. The games run in the ":game" process
 * (de.pixdel.ssarecomp.SSAActivity).
 */
public class CoreOfLightActivity extends SDLActivity {
    private static final String TAG = "CoreOfLight";

    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // The launcher's own folder is files/ (platform.cpp SelfExePath): its fonts come from the APK's assets.
        copyAssets("fonts", new File(getFilesDir(), "fonts"));
        super.onCreate(savedInstanceState);
        bottomScreen = new BottomScreen(this);
        bottomScreen.select(Bridge.bottomKey, Bridge.bottomRom, Bridge.bottomPictures);
        if (!Bridge.allFilesAccess()) askForStorage();
    }

    // The selected game's videos on the second screen (BottomScreen.java), chosen by the launcher (Bridge.bottomVideos).
    static BottomScreen bottomScreen;

    @Override
    protected void onPause() {
        super.onPause();
        if (bottomScreen != null) bottomScreen.pause();
    }

    // The game said it ends (its menu's "quit" starts this activity with this extra): it is not brought back.
    static final String EXTRA_GAME_ENDED = "game_ended";
    private long gameEndedAt;

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_GAME_ENDED, false)) {
            gameEndedAt = android.os.SystemClock.elapsedRealtime();
        }
    }

    /**
     * Back to the launcher (its icon, the recent apps) while a game runs: the game instead. The launcher draws nothing
     * while a game runs (as on a desktop, where it is hidden), and it must not start a second one.
     */
    @Override
    protected void onResume() {
        super.onResume();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_GAME_ENDED, false) && gameEndedAt == 0) {
            gameEndedAt = android.os.SystemClock.elapsedRealtime();
        }
        long now = android.os.SystemClock.elapsedRealtime();
        boolean ending = gameEndedAt != 0 && now - gameEndedAt < 5000;
        if (!ending && !Bridge.settingsRunRecently() && Bridge.gameRunning()) Bridge.showGame();
        if (bottomScreen != null) bottomScreen.resume();
    }

    /**
     * Android's Back (the gesture, or the key on devices that send it here) goes one step back in the launcher, like
     * Escape or B: main.cpp turns the key into Escape. SDL_ANDROID_TRAP_BACK_BUTTON (main.cpp) keeps SDL from closing
     * the app on it.
     */
    @Override
    public void onBackPressed() {
        SDLActivity.onNativeKeyDown(android.view.KeyEvent.KEYCODE_BACK);
        SDLActivity.onNativeKeyUp(android.view.KeyEvent.KEYCODE_BACK);
    }

    @Override
    protected String[] getLibraries() {
        return new String[] {"c++_shared", "SDL3", "main"};
    }

    /** Documents/Skylanders (figures and saves of every game) needs "All files access". */
    private void askForStorage() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.all_files_title)
                .setMessage(R.string.all_files_text)
                .setPositiveButton(android.R.string.ok, (d, w) -> Bridge.askAllFilesAccess())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void copyAssets(String dir, File target) {
        AssetManager assets = getAssets();
        try {
            String[] names = assets.list(dir);
            if (names == null) return;
            target.mkdirs();
            for (String name : names) {
                File out = new File(target, name);
                if (out.isFile()) continue;
                try (InputStream in = assets.open(dir + "/" + name); OutputStream o = new FileOutputStream(out)) {
                    byte[] buffer = new byte[1 << 16];
                    for (int n; (n = in.read(buffer)) > 0; ) o.write(buffer, 0, n);
                }
            }
        } catch (IOException e) {
            Log.w(TAG, "assets " + dir + ": " + e);
        }
    }
}
