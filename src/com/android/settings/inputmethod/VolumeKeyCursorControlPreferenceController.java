/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.inputmethod;

import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.settings.core.BasePreferenceController;

/**
 * Controls {@link Settings.System#VOLUME_KEY_CURSOR_CONTROL} handled by
 * {@link android.inputmethodservice.InputMethodService}:
 * 0 = off, 1 = volume up/down moves cursor left/right, 2 = volume up/down moves cursor right/left.
 */
public class VolumeKeyCursorControlPreferenceController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener {

    public static final String KEY = Settings.System.VOLUME_KEY_CURSOR_CONTROL;
    private static final int MODE_OFF = 0;
    private static final int MODE_LEFT_RIGHT = 1;
    private static final int MODE_RIGHT_LEFT = 2;

    public VolumeKeyCursorControlPreferenceController(
            @NonNull Context context, @NonNull String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public void updateState(@NonNull Preference preference) {
        super.updateState(preference);
        if (!(preference instanceof ListPreference listPreference)) {
            return;
        }
        final int current = sanitizeMode(Settings.System.getIntForUser(
                mContext.getContentResolver(), KEY, MODE_OFF, UserHandle.USER_CURRENT));
        listPreference.setValue(String.valueOf(current));
        listPreference.setSummary(listPreference.getEntry());
    }

    @Override
    public boolean onPreferenceChange(
            @NonNull Preference preference, @Nullable Object newValue) {
        if (!(preference instanceof ListPreference listPreference)
                || !(newValue instanceof String valueStr)) {
            return false;
        }
        final int parsed;
        try {
            parsed = Integer.parseInt(valueStr);
        } catch (NumberFormatException e) {
            return false;
        }
        if (parsed < MODE_OFF || parsed > MODE_RIGHT_LEFT) {
            return false;
        }
        Settings.System.putIntForUser(
                mContext.getContentResolver(), KEY, parsed, UserHandle.USER_CURRENT);
        final int index = listPreference.findIndexOfValue(valueStr);
        final CharSequence[] entries = listPreference.getEntries();
        if (entries != null && index >= 0 && index < entries.length) {
            listPreference.setSummary(entries[index]);
        }
        return true;
    }

    private static int sanitizeMode(int value) {
        return (value >= MODE_OFF && value <= MODE_RIGHT_LEFT) ? value : MODE_OFF;
    }
}
