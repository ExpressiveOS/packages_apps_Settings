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

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.Context;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceScreen;

import com.android.settings.backup.BackupSettingsHelper.BackupTransportOption;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.Arrays;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
public class BackupProviderPreferenceControllerTest {

    private static final String GMS_TRANSPORT =
            "com.google.android.gms/.backup.BackupTransportService";
    private static final String SEEDVAULT_TRANSPORT =
            "com.stevesoltys.seedvault/.transport.ConfigurableBackupTransport";

    private Context mContext;
    @Mock private BackupSettingsHelper mHelper;
    @Mock private PreferenceScreen mScreen;
    @Mock private Runnable mOnProviderChanged;

    private ListPreference mPreference;
    private BackupProviderPreferenceController mController;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mContext = RuntimeEnvironment.application;
        mPreference = new ListPreference(mContext);
        mPreference.setKey(BackupProviderPreferenceController.KEY_BACKUP_PROVIDER);
        when(mScreen.findPreference(BackupProviderPreferenceController.KEY_BACKUP_PROVIDER))
                .thenReturn(mPreference);
        mController = new BackupProviderPreferenceController(
                mContext, mHelper, mOnProviderChanged);
    }

    @Test
    public void isAvailable_singleTransport_returnsFalseAndHidesPreference() {
        when(mHelper.hasMultipleBackupTransports()).thenReturn(false);

        assertThat(mController.isAvailable()).isFalse();
        mController.displayPreference(mScreen);
        assertThat(mPreference.isVisible()).isFalse();
    }

    @Test
    public void displayPreference_multipleTransports_populatesEntriesAndCurrentValue() {
        when(mHelper.hasMultipleBackupTransports()).thenReturn(true);
        when(mHelper.getAvailableBackupTransports()).thenReturn(Arrays.asList(
                new BackupTransportOption(GMS_TRANSPORT, "Google One"),
                new BackupTransportOption(SEEDVAULT_TRANSPORT, "Seedvault")));
        when(mHelper.getCurrentTransport()).thenReturn(GMS_TRANSPORT);

        assertThat(mController.isAvailable()).isTrue();
        mController.displayPreference(mScreen);

        assertThat(mPreference.isVisible()).isTrue();
        assertThat(mPreference.getEntries()).asList().containsExactly("Google One", "Seedvault");
        assertThat(mPreference.getEntryValues()).asList()
                .containsExactly(GMS_TRANSPORT, SEEDVAULT_TRANSPORT);
        assertThat(mPreference.getValue()).isEqualTo(GMS_TRANSPORT);
        assertThat(mPreference.getSummary().toString()).isEqualTo("Google One");
    }

    @Test
    public void onPreferenceChange_switchesTransportAndInvokesCallback() {
        when(mHelper.getCurrentTransport()).thenReturn(GMS_TRANSPORT);
        when(mHelper.selectBackupTransport(SEEDVAULT_TRANSPORT)).thenReturn(true);
        when(mHelper.getAvailableBackupTransports()).thenReturn(Arrays.asList(
                new BackupTransportOption(GMS_TRANSPORT, "Google One"),
                new BackupTransportOption(SEEDVAULT_TRANSPORT, "Seedvault")));

        boolean handled = mController.onPreferenceChange(mPreference, SEEDVAULT_TRANSPORT);

        assertThat(handled).isTrue();
        verify(mHelper).selectBackupTransport(SEEDVAULT_TRANSPORT);
        verify(mOnProviderChanged).run();
        assertThat(mPreference.getValue()).isEqualTo(SEEDVAULT_TRANSPORT);
        assertThat(mPreference.getSummary().toString()).isEqualTo("Seedvault");
    }

    @Test
    public void onPreferenceChange_sameTransport_isNoOp() {
        when(mHelper.getCurrentTransport()).thenReturn(GMS_TRANSPORT);

        boolean handled = mController.onPreferenceChange(mPreference, GMS_TRANSPORT);

        assertThat(handled).isFalse();
        verify(mHelper, never()).selectBackupTransport(GMS_TRANSPORT);
        verify(mOnProviderChanged, never()).run();
    }

    @Test
    public void updateState_singleTransportRemaining_hidesPreference() {
        when(mHelper.getAvailableBackupTransports()).thenReturn(Collections.singletonList(
                new BackupTransportOption(SEEDVAULT_TRANSPORT, "Seedvault")));

        mController.updateState(mPreference);

        assertThat(mPreference.isVisible()).isFalse();
    }
}
