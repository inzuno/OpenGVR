package org.opengvr.core;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Activité invisible qui se ferme aussitôt : elle provoque un changement de focus. Au
 * branchement du casque, le système Samsung active son écran virtuel « MetaScreen » (noir)
 * et ne le retire que lorsqu'une activité VR reprend le focus.
 */
public class RefocusActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            finish();
            overridePendingTransition(0, 0);
        }, 150);
    }
}
