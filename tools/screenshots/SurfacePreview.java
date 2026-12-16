package com.onedatamonitor.capture;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;

/** Same-signature instrumentation installed only on the CI emulator. */
public final class SurfacePreview extends Instrumentation {
    private String page;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        page = args.getString("page", "wall");
        start();
    }

    @Override public void onStart() {
        boolean limit = "limit".equals(page);
        boolean contributors = "contributors".equals(page);
        boolean donate = "donate".equals(page);
        boolean session = "custom_session".equals(page);
        String target = (limit || contributors || donate || session) ? "ContainerActivity" : "WallOfThanksActivity";
        Intent intent = new Intent().setClassName(getTargetContext().getPackageName(),
            "com.drnoob.datamonitor.ui.activities." + target);
        if (limit) intent.putExtra("GENERAL_FRAGMENT_ID", 170);
        if (contributors) intent.putExtra("GENERAL_FRAGMENT_ID", 290);
        if (donate) intent.putExtra("GENERAL_FRAGMENT_ID", 140);
        if (session) intent.putExtra("GENERAL_FRAGMENT_ID", 310);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = startActivitySync(intent);
        Bundle evidence = new Bundle();
        evidence.putString("activity", activity.getComponentName().flattenToShortString());
        sendStatus(1, evidence);
        // Keep the app and this activity alive while the capture driver verifies the real UI.
        SystemClock.sleep(120000);
        finish(Activity.RESULT_OK, evidence);
    }
}
