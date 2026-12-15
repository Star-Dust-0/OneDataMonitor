package com.onedatamonitor.capture;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;

/** Same-signature instrumentation installed only on the CI emulator. */
public final class SurfacePreview extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        Intent intent = new Intent().setClassName(getTargetContext().getPackageName(),
            "com.drnoob.datamonitor.ui.activities.WallOfThanksActivity");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = startActivitySync(intent);
        Bundle evidence = new Bundle();
        evidence.putString("activity", activity.getComponentName().flattenToShortString());
        sendStatus(1, evidence);
        // Keep the app and this activity alive while the capture driver verifies the real UI.
        SystemClock.sleep(30000);
        finish(Activity.RESULT_OK, evidence);
    }
}
