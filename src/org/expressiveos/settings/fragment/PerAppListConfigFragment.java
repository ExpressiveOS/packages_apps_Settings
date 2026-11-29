/*
 * Copyright (C) 2023-2024 The Nameless-AOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.expressiveos.settings.fragment;

import android.content.Context;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.Preference.OnPreferenceChangeListener;

import java.util.List;

import org.expressiveos.settings.widget.AppListPreference;

public abstract class PerAppListConfigFragment extends BasePerAppConfigFragment {

    @Override
    protected Object loadAppState(AppData appData) {
        return getCurrentValue(appData.packageName, appData.uid);
    }

    @Override
    protected Preference createAppPreference(Context prefContext, AppData appData) {
        final ListPreference pref = new AppListPreference(prefContext);
        pref.setIcon(appData.icon != null ? appData.icon : getIcon(appData.packageName));
        pref.setTitle(appData.label);
        pref.setDialogTitle(appData.label);

        final List<String> entriesList = getEntries();
        final List<Integer> valuesList = getValues();
        final int size = (entriesList != null && valuesList != null)
                ? Math.min(entriesList.size(), valuesList.size())
                : 0;

        CharSequence[] entries = new CharSequence[size];
        CharSequence[] values = new CharSequence[size];
        for (int i = 0; i < size; ++i) {
            entries[i] = entriesList.get(i);
            values[i] = String.valueOf(valuesList.get(i));
        }
        pref.setEntries(entries);
        pref.setEntryValues(values);

        final int currentValue = appData.preloadedState instanceof Integer
                ? (Integer) appData.preloadedState
                : getCurrentValue(appData.packageName, appData.uid);
        final String value = String.valueOf(currentValue);
        CharSequence summary = size > 0 ? entries[0] : "";
        for (int i = 0; i < size; ++i) {
            if (values[i].equals(value)) {
                summary = entries[i];
                break;
            }
        }
        pref.setValue(value);
        pref.setSummary(summary);

        pref.setOnPreferenceChangeListener(new OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                final String newValueStr = String.valueOf(newValue);
                final int parsedValue;
                try {
                    parsedValue = Integer.parseInt(newValueStr);
                } catch (NumberFormatException e) {
                    return false;
                }
                onValueChanged(appData.packageName, appData.uid, parsedValue);
                CharSequence[] prefEntries = pref.getEntries();
                CharSequence[] prefValues = pref.getEntryValues();
                if (prefEntries != null && prefValues != null && prefEntries.length > 0) {
                    final int count = Math.min(prefEntries.length, prefValues.length);
                    CharSequence nextSummary = prefEntries[0];
                    for (int i = 0; i < count; ++i) {
                        if (prefValues[i].equals(newValueStr)) {
                            nextSummary = prefEntries[i];
                            break;
                        }
                    }
                    pref.setSummary(nextSummary);
                }
                return true;
            }
        });

        return pref;
    }

    protected abstract List<String> getEntries();

    protected abstract List<Integer> getValues();

    protected abstract int getCurrentValue(String packageName, int uid);

    protected abstract void onValueChanged(String packageName, int uid, int value);
}
