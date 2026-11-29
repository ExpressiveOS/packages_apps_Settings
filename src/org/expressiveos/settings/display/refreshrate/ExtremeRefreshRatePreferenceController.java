/*
 * Copyright (C) 2023-2024 The Nameless-AOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.expressiveos.settings.display.refreshrate;

import static android.provider.Settings.System.EXTREME_REFRESH_RATE;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.UserHandle;
import android.provider.Settings;

import com.android.internal.util.expressiveos.DisplayRefreshRateHelper;
import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.expressiveos.display.RefreshRateManager;

public class ExtremeRefreshRatePreferenceController extends TogglePreferenceController {

    private final RefreshRateManager mRefreshRateManager;
    private final DisplayRefreshRateHelper mHelper;

    public ExtremeRefreshRatePreferenceController(Context context, String key) {
        super(context, key);
        mRefreshRateManager = context.getSystemService(RefreshRateManager.class);
        mHelper = DisplayRefreshRateHelper.getInstance(context);
    }

    @Override
    public int getAvailabilityStatus() {
        return (mRefreshRateManager != null
                && mHelper != null
                && mHelper.getSupportedRefreshRateList().size() > 1)
                ? AVAILABLE
                : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public boolean isChecked() {
        return Settings.System.getIntForUser(mContext.getContentResolver(),
                EXTREME_REFRESH_RATE, 0, UserHandle.USER_CURRENT) == 1;
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        if (mRefreshRateManager == null) {
            return false;
        }
        if (!isChecked) {
            mRefreshRateManager.setExtremeRefreshRateEnabled(false);
            return true;
        }

        final Activity activity = findActivity(mContext);
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(activity.getText(R.string.confirm_before_enable_title))
                .setMessage(activity.getText(R.string.extreme_refresh_rate_warning))
                .setPositiveButton(R.string.okay, (dialog, which) ->
                        mRefreshRateManager.setExtremeRefreshRateEnabled(true))
                .setNegativeButton(R.string.cancel, null)
                .show();
        return isChecked();
    }

    private static Activity findActivity(Context context) {
        Context current = context;
        while (current instanceof ContextWrapper) {
            if (current instanceof Activity) {
                return (Activity) current;
            }
            current = ((ContextWrapper) current).getBaseContext();
        }
        return null;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
    }
}
