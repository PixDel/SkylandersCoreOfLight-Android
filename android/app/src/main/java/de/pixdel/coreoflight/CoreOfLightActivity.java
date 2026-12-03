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
        if (!Bridge.allFilesAccess()) askForStorage();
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
