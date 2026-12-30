/*
 * Copyright (C) 2026 ExpressiveOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.applications;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;
import android.text.TextUtils;
import android.util.Log;

import androidx.preference.Preference;

import com.android.settings.core.BasePreferenceController;

public class SandboxPreferenceController extends BasePreferenceController {

    private static final String TAG = "SandboxPreferenceController";
    static final String SANDBOX_PACKAGE = "com.android.axion.sandbox";
    static final String SANDBOX_ACTIVITY = "com.android.axion.sandbox.MainActivity";

    public SandboxPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    private Intent createSandboxIntent() {
        Intent intent = new Intent("com.android.axion.sandbox.action.OPEN_SANDBOX");
        intent.setComponent(new ComponentName(SANDBOX_PACKAGE, SANDBOX_ACTIVITY));
        return intent;
    }

    @Override
    public int getAvailabilityStatus() {
        return mContext.getPackageManager().resolveActivity(createSandboxIntent(), 0) != null
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public boolean handlePreferenceTreeClick(Preference preference) {
        if (!TextUtils.equals(preference.getKey(), getPreferenceKey())) {
            return false;
        }

        try {
            mContext.startActivityAsUser(createSandboxIntent(), UserHandle.CURRENT);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Unable to launch Sandbox", e);
            return false;
        }
    }
}
