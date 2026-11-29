package com.google.android.settings.biometrics.face;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import androidx.fragment.app.FragmentActivity;

import com.android.settings.R;
import com.android.settings.biometrics.face.FaceEnrollEnrolling;

public class FaceEnrollActivityDirector extends FragmentActivity {
    private static final String TAG = "FaceEnrollDirector";
    private static final String KEY_FIRST_TIME = "first_time";

    private Intent mExtras;
    private boolean mFirstTime = true;

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        mExtras = getIntent();
        if (bundle != null) {
            mFirstTime = bundle.getBoolean(KEY_FIRST_TIME, true);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(KEY_FIRST_TIME, mFirstTime);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == 4) {
            Intent intent2 = mExtras != null ? new Intent(mExtras) : new Intent();
            intent2.putExtra("accessibility_diversity", false);
            intent2.putExtra("from_multi_timeout", true);
            startEnrollActivity(intent2);
        } else if (resultCode == 5) {
            startEnrollActivity(mExtras);
        } else {
            setResult(resultCode, data);
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mFirstTime) {
            mFirstTime = false;
            startEnrollActivity(mExtras);
        }
    }

    private void startEnrollActivity(Intent intent) {
        boolean trafficLight =
                getResources().getBoolean(R.bool.config_face_enroll_use_traffic_light);
        Intent enrollIntent = null;
        if (trafficLight) {
            String packageName = getString(R.string.config_face_enroll_traffic_light_package);
            if (!TextUtils.isEmpty(packageName)) {
                enrollIntent = new Intent(
                        "com.google.android.settings.future.biometrics.faceenroll.action.ENROLL");
                enrollIntent.setPackage(packageName);
            } else {
                Log.w(TAG, "Traffic-light face enroll package is empty; falling back to AOSP flow");
            }
        }
        if (enrollIntent != null) {
            if (intent != null) {
                enrollIntent.putExtras(intent);
            }
            try {
                startActivityForResult(enrollIntent, 1);
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                Log.w(TAG, "Traffic-light face enroll activity unavailable; falling back", e);
            }
        }

        Intent fallbackIntent = new Intent(this, FaceEnrollEnrolling.class);
        if (intent != null) {
            fallbackIntent.putExtras(intent);
        }
        try {
            startActivityForResult(fallbackIntent, 1);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.e(TAG, "Unable to launch face enrollment activity", e);
            setResult(RESULT_CANCELED);
            finish();
        }
    }
}
