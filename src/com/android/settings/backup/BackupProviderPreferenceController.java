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

package com.android.settings.backup;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.core.PreferenceControllerMixin;
import com.android.settingslib.core.AbstractPreferenceController;

import java.util.List;

/**
 * Allows switching between installed user-configurable backup transports
 * (for example, Google Backup and Seedvault) when more than one is present.
 */
public class BackupProviderPreferenceController extends AbstractPreferenceController
        implements PreferenceControllerMixin, Preference.OnPreferenceChangeListener {

    static final String KEY_BACKUP_PROVIDER = "backup_provider";

    private final BackupSettingsHelper mHelper;
    @Nullable private final Runnable mOnProviderChanged;

    public BackupProviderPreferenceController(@NonNull Context context,
            @Nullable Runnable onProviderChanged) {
        this(context, new BackupSettingsHelper(context), onProviderChanged);
    }

    @VisibleForTesting
    BackupProviderPreferenceController(@NonNull Context context,
            @NonNull BackupSettingsHelper helper,
            @Nullable Runnable onProviderChanged) {
        super(context);
        mHelper = helper;
        mOnProviderChanged = onProviderChanged;
    }

    @Override
    public boolean isAvailable() {
        return mHelper.hasMultipleBackupTransports();
    }

    @Override
    public String getPreferenceKey() {
        return KEY_BACKUP_PROVIDER;
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        ListPreference preference = screen.findPreference(KEY_BACKUP_PROVIDER);
        if (preference == null) {
            return;
        }
        if (!isAvailable()) {
            preference.setVisible(false);
            return;
        }
        populatePreference(preference);
        preference.setOnPreferenceChangeListener(this);
    }

    @Override
    public void updateState(Preference preference) {
        if (preference instanceof ListPreference) {
            populatePreference((ListPreference) preference);
        }
    }

    private void populatePreference(@NonNull ListPreference preference) {
        List<BackupSettingsHelper.BackupTransportOption> options =
                mHelper.getAvailableBackupTransports();
        if (options.size() <= 1) {
            preference.setVisible(false);
            return;
        }

        CharSequence[] entries = new CharSequence[options.size()];
        CharSequence[] values = new CharSequence[options.size()];
        for (int i = 0; i < options.size(); i++) {
            entries[i] = options.get(i).label;
            values[i] = options.get(i).transportName;
        }

        preference.setVisible(true);
        preference.setEntries(entries);
        preference.setEntryValues(values);

        String current = mHelper.getCurrentTransport();
        preference.setValue(current);
        CharSequence currentLabel = findLabelForTransport(options, current);
        if (!TextUtils.isEmpty(currentLabel)) {
            preference.setSummary(currentLabel);
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (!(newValue instanceof String)) {
            return false;
        }
        String transport = (String) newValue;
        String current = mHelper.getCurrentTransport();
        if (TextUtils.equals(current, transport)) {
            return false;
        }
        if (!mHelper.selectBackupTransport(transport)) {
            return false;
        }
        if (preference instanceof ListPreference) {
            ListPreference listPreference = (ListPreference) preference;
            listPreference.setValue(transport);
            CharSequence label = findLabelForTransport(
                    mHelper.getAvailableBackupTransports(), transport);
            if (!TextUtils.isEmpty(label)) {
                listPreference.setSummary(label);
            }
        }
        if (mOnProviderChanged != null) {
            mOnProviderChanged.run();
        }
        return true;
    }

    @Nullable
    private static CharSequence findLabelForTransport(
            List<BackupSettingsHelper.BackupTransportOption> options,
            @Nullable String transport) {
        if (TextUtils.isEmpty(transport)) {
            return null;
        }
        for (BackupSettingsHelper.BackupTransportOption option : options) {
            if (TextUtils.equals(option.transportName, transport)) {
                return option.label;
            }
        }
        return null;
    }
}
