/*
 * Copyright (C) 2021 Yet Another AOSP Project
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

package com.android.settings.display;

import static com.android.settings.display.AODSchedulePreferenceController.MODE_DISABLED;
import static com.android.settings.display.AODSchedulePreferenceController.MODE_NIGHT;
import static com.android.settings.display.AODSchedulePreferenceController.MODE_TIME;
import static com.android.settings.display.AODSchedulePreferenceController.MODE_MIXED_SUNSET;
import static com.android.settings.display.AODSchedulePreferenceController.MODE_MIXED_SUNRISE;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.format.DateFormat;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.time.format.DateTimeFormatter;
import java.time.LocalTime;
import java.util.Locale;

@SearchIndexable
public class AODSchedule extends SettingsPreferenceFragment implements
        Preference.OnPreferenceClickListener, Preference.OnPreferenceChangeListener {

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.always_on_display_schedule);

    private static final String MODE_KEY = Settings.Secure.DOZE_ALWAYS_ON_AUTO_MODE;
    private static final String DEFAULT_SINCE = "20:00";
    private static final String DEFAULT_TILL = "07:00";
    private static final String SINCE_PREF_KEY = "doze_always_on_auto_since";
    private static final String TILL_PREF_KEY = "doze_always_on_auto_till";

    private ListPreference mModePref;
    private Preference mSincePref;
    private Preference mTillPref;

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.always_on_display_schedule;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.EXPRESSIVE_STUDIO;
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);

        mSincePref = findPreference(SINCE_PREF_KEY);
        mSincePref.setOnPreferenceClickListener(this);
        mTillPref = findPreference(TILL_PREF_KEY);
        mTillPref.setOnPreferenceClickListener(this);

        final int mode = Settings.Secure.getIntForUser(getActivity().getContentResolver(),
                MODE_KEY, MODE_DISABLED, UserHandle.USER_CURRENT);
        mModePref = findPreference(MODE_KEY);
        mModePref.setValue(String.valueOf(mode));
        mModePref.setSummary(mModePref.getEntry());
        mModePref.setOnPreferenceChangeListener(this);

        updateTimeEnablement(mode);
        updateTimeSummary(mode);
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object objValue) {
        final Activity activity = getActivity();
        if (activity == null) return false;
        final int value = Integer.parseInt((String) objValue);
        final int index = mModePref.findIndexOfValue((String) objValue);
        final CharSequence[] entries = mModePref.getEntries();
        if (entries != null && index >= 0 && index < entries.length) {
            mModePref.setSummary(entries[index]);
        }
        Settings.Secure.putIntForUser(activity.getContentResolver(),
                MODE_KEY, value, UserHandle.USER_CURRENT);
        updateTimeEnablement(value);
        updateTimeSummary(value);
        return true;
    }

    @Override
    public boolean onPreferenceClick(Preference preference) {
        final Context context = getContext();
        if (context == null) return false;
        final String[] times = getCustomTimeSetting();
        final boolean isSince = preference == mSincePref;
        final int hour, minute;
        if (isSince) {
            final String[] sinceValues = times[0].split(":", 0);
            hour = Integer.parseInt(sinceValues[0]);
            minute = Integer.parseInt(sinceValues[1]);
        } else {
            final String[] tillValues = times[1].split(":", 0);
            hour = Integer.parseInt(tillValues[0]);
            minute = Integer.parseInt(tillValues[1]);
        }
        final TimePickerDialog.OnTimeSetListener listener = (view, hourOfDay, minute1) ->
                updateTimeSetting(isSince, hourOfDay, minute1);
        final TimePickerDialog dialog = new TimePickerDialog(context, listener,
                hour, minute, DateFormat.is24HourFormat(context));
        dialog.show();
        return true;
    }

    @VisibleForTesting
    static String[] parseCustomTimeSetting(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return new String[] { DEFAULT_SINCE, DEFAULT_TILL };
        }
        final String[] parts = value.split(",", 0);
        if (parts.length != 2) {
            return new String[] { DEFAULT_SINCE, DEFAULT_TILL };
        }
        final String since = normalizeTimeToken(parts[0]);
        final String till = normalizeTimeToken(parts[1]);
        if (since == null || till == null) {
            return new String[] { DEFAULT_SINCE, DEFAULT_TILL };
        }
        return new String[] { since, till };
    }

    @Nullable
    private static String normalizeTimeToken(@Nullable String token) {
        if (token == null) return null;
        final String[] hm = token.trim().split(":", 0);
        if (hm.length != 2) return null;
        try {
            final int hour = Integer.parseInt(hm[0].trim());
            final int minute = Integer.parseInt(hm[1].trim());
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) {
                return null;
            }
            return String.format(Locale.US, "%02d:%02d", hour, minute);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String[] getCustomTimeSetting() {
        final Activity activity = getActivity();
        if (activity == null) {
            return new String[] { DEFAULT_SINCE, DEFAULT_TILL };
        }
        final String value = Settings.Secure.getStringForUser(activity.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON_AUTO_TIME, UserHandle.USER_CURRENT);
        return parseCustomTimeSetting(value);
    }

    private void updateTimeEnablement(int mode) {
        mSincePref.setEnabled(mode == MODE_TIME || mode == MODE_MIXED_SUNRISE);
        mTillPref.setEnabled(mode == MODE_TIME || mode == MODE_MIXED_SUNSET);
    }

    private void updateTimeSummary(int mode) {
        updateTimeSummary(getCustomTimeSetting(), mode);
    }

    private void updateTimeSummary(String[] times, int mode) {
        if (mode == MODE_DISABLED) {
            mSincePref.setSummary("-");
            mTillPref.setSummary("-");
            return;
        }

        if (mode == MODE_NIGHT) {
            mSincePref.setSummary(R.string.always_on_display_schedule_sunset);
            mTillPref.setSummary(R.string.always_on_display_schedule_sunrise);
            return;
        }

        final Context context = getContext();
        if (context == null) return;
        final String outputFormat = DateFormat.is24HourFormat(context) ? "HH:mm" : "hh:mm a";
        final DateTimeFormatter outputFormatter = DateTimeFormatter.ofPattern(outputFormat);
        final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm");
        final LocalTime sinceDT = LocalTime.parse(times[0], formatter);
        final LocalTime tillDT = LocalTime.parse(times[1], formatter);

        if (mode == MODE_MIXED_SUNSET) {
            mSincePref.setSummary(R.string.always_on_display_schedule_sunset);
            mTillPref.setSummary(tillDT.format(outputFormatter));
        } else if (mode == MODE_MIXED_SUNRISE) {
            mTillPref.setSummary(R.string.always_on_display_schedule_sunrise);
            mSincePref.setSummary(sinceDT.format(outputFormatter));
        } else {
            mSincePref.setSummary(sinceDT.format(outputFormatter));
            mTillPref.setSummary(tillDT.format(outputFormatter));
        }
    }

    private void updateTimeSetting(boolean since, int hour, int minute) {
        final Activity activity = getActivity();
        if (activity == null) return;
        final String[] times = getCustomTimeSetting();
        times[since ? 0 : 1] = String.format(Locale.US, "%02d:%02d", hour, minute);
        Settings.Secure.putStringForUser(activity.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON_AUTO_TIME,
                times[0] + "," + times[1], UserHandle.USER_CURRENT);
        updateTimeSummary(times, Integer.parseInt(mModePref.getValue()));
    }
}
