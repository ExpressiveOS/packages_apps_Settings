/*
 * Copyright (C) 2020 The LineageOS Project
 * Copyright (C) 2022-2024 Nameless-AOSP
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

package org.expressiveos.settings.display.refreshrate;

import static android.provider.Settings.System.EXTREME_REFRESH_RATE;

import android.content.Context;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.internal.util.expressiveos.DisplayRefreshRateHelper;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

import java.util.ArrayList;
import java.util.List;

public class MinRefreshRatePreferenceController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener {

    private final ArrayList<Integer> mSupportedList;
    private final DisplayRefreshRateHelper mHelper;

    private ListPreference mListPreference;

    public MinRefreshRatePreferenceController(Context context, String key) {
        super(context, key);

        mHelper = DisplayRefreshRateHelper.getInstance(context);
        mSupportedList = mHelper != null ? mHelper.getSupportedRefreshRateList() : new ArrayList<>();
    }

    @Override
    public int getAvailabilityStatus() {
        return (mSupportedList != null && mSupportedList.size() > 1)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);

        mListPreference = screen.findPreference(getPreferenceKey());
        if (mListPreference == null) {
            return;
        }

        final List<String> entries = new ArrayList<>();
        final List<String> values = new ArrayList<>();

        // No floor: the display picks any rate it supports (down to 1 Hz on variable-refresh panels)
        entries.add(mContext.getString(R.string.min_refresh_rate_adaptive));
        values.add(String.valueOf(DisplayRefreshRateHelper.ADAPTIVE_REFRESH_RATE));

        for (int i = 0; i < mSupportedList.size(); ++i) {
            final String refreshRate = String.valueOf(mSupportedList.get(i));
            entries.add(refreshRate + " Hz");
            values.add(refreshRate);
        }

        mListPreference.setEntries(entries.toArray(new String[0]));
        mListPreference.setEntryValues(values.toArray(new String[0]));
    }

    @Override
    public void updateState(Preference preference) {
        final ListPreference listPref = (preference instanceof ListPreference)
                ? (ListPreference) preference : mListPreference;
        if (listPref == null || mHelper == null) {
            return;
        }

        final int minRefreshRate = mHelper.getMinimumRefreshRate();
        final String refreshRate = String.valueOf(minRefreshRate);
        final int index = listPref.findIndexOfValue(refreshRate);
        final CharSequence[] entries = listPref.getEntries();
        if (index != -1 && entries != null && index < entries.length) {
            listPref.setValueIndex(index);
            listPref.setSummary(entries[index]);
        } else {
            listPref.setSummary(refreshRate + " Hz");
        }

        final boolean extremeMode = Settings.System.getIntForUser(
                mContext.getContentResolver(), EXTREME_REFRESH_RATE,
                0, UserHandle.USER_CURRENT) != 0;
        listPref.setEnabled(!extremeMode);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (mHelper == null) {
            return false;
        }
        final int minRefreshRate;
        try {
            minRefreshRate = Integer.parseInt(String.valueOf(newValue));
        } catch (NumberFormatException e) {
            return false;
        }
        mHelper.setMinimumRefreshRate(minRefreshRate);
        if (minRefreshRate != DisplayRefreshRateHelper.ADAPTIVE_REFRESH_RATE
                && mHelper.getPeakRefreshRate() < minRefreshRate) {
            mHelper.setPeakRefreshRate(minRefreshRate);
        }
        updateState(preference);
        return true;
    }
}
