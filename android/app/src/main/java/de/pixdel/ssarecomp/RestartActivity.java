package de.pixdel.ssarecomp;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;

/**
 * The game's settings menu "restart" (from SSARecomp-Android): in its own process (":restart"), waits until the game's
 * process has ended, then starts the game again with the intent it had (Core of Light's extras).
 */
public class RestartActivity extends Activity {
    static final String EXTRA_PID = "pid";
    static final String EXTRA_GAME_INTENT = "game_intent";
    private static final String TAG = "CoreOfLightGame";
    private static final long WAIT_MS = 5000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final int pid = getIntent().getIntExtra(EXTRA_PID, 0);
        final Intent game = getIntent().getParcelableExtra(EXTRA_GAME_INTENT);
        final long start = System.currentTimeMillis();
        final Handler handler = new Handler(Looper.getMainLooper());
        handler.post(new Runnable() {
            @Override
            public void run() {
                boolean alive = pid != 0 && new File("/proc/" + pid).exists();
                if (alive && System.currentTimeMillis() - start < WAIT_MS) {
                    handler.postDelayed(this, 50);
                    return;
                }
                Intent intent = game != null ? new Intent(game) : new Intent();
                intent.setClass(RestartActivity.this, SSAActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                Log.i(TAG, "restart: opening the game again");
                startActivity(intent);
                finish();
                overridePendingTransition(0, 0);
                handler.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 500);
            }
        });
    }
}
