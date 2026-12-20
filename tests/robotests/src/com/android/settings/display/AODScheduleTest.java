/*
 * SPDX-FileCopyrightText: ExpressiveOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.display;

import static com.google.common.truth.Truth.assertThat;
import static org.mockito.Mockito.mock;

import androidx.preference.Preference;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.lang.reflect.Method;

@RunWith(RobolectricTestRunner.class)
public class AODScheduleTest {

    @Test
    public void parseCustomTimeSetting_validAndUnpaddedTokens_normalizesToTwoDigits() {
        assertThat(AODSchedule.parseCustomTimeSetting("21:30,06:45"))
                .asList()
                .containsExactly("21:30", "06:45")
                .inOrder();
        assertThat(AODSchedule.parseCustomTimeSetting("8:5,7:0"))
                .asList()
                .containsExactly("08:05", "07:00")
                .inOrder();
    }

    @Test
    public void parseCustomTimeSetting_malformedOrOutOfRange_fallsBackToDefaults() {
        final String[] malformedInputs = new String[] {
            null,
            "",
            "20:00",
            "20:00,07:00,08:00",
            "25:00,07:00",
            "20:60,07:00",
            "-1:00,07:00",
            "bad,value",
        };
        for (String raw : malformedInputs) {
            assertThat(AODSchedule.parseCustomTimeSetting(raw))
                    .asList()
                    .containsExactly("20:00", "07:00")
                    .inOrder();
        }
    }

    @Test
    public void detachedFragment_onPreferenceClickAndUpdateTimeSummary_doNotThrowWithoutContext()
            throws Exception {
        final AODSchedule detached = new AODSchedule();
        assertThat(detached.onPreferenceClick(mock(Preference.class))).isFalse();

        final Method updateTimeSummary = AODSchedule.class.getDeclaredMethod(
                "updateTimeSummary", String[].class, int.class);
        updateTimeSummary.setAccessible(true);
        updateTimeSummary.invoke(
                detached,
                new String[] { "20:00", "07:00" },
                AODSchedulePreferenceController.MODE_TIME);
    }
}
