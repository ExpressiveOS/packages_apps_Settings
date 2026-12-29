/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge.chargingcontrol

import android.content.Context
import android.os.UserHandle
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowServiceManager
import vendor.expressiveos.health.ChargingControlSupportedMode
import vendor.expressiveos.health.ChargingLimitInfo
import vendor.expressiveos.health.IChargingControl

@RunWith(AndroidJUnit4::class)
class ChargingControlHalTest {

    @Rule
    @JvmField
    val perTestTimeout: Timeout = Timeout(30, TimeUnit.SECONDS)

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ShadowServiceManager.setServiceDeclaredOrNot(HEALTH_SERVICE, false)
        clearSettings()
    }

    @After
    fun tearDown() {
        ShadowServiceManager.setServiceDeclaredOrNot(HEALTH_SERVICE, false)
        clearSettings()
    }

    private fun registerHal(hal: FakeChargingControl) {
        ShadowServiceManager.addBinderService(HEALTH_SERVICE, IChargingControl::class.java, hal)
        ShadowServiceManager.setServiceDeclaredOrNot(HEALTH_SERVICE, true)
    }

    private fun clearSettings() {
        val cr = context.contentResolver
        Settings.Secure.putIntForUser(
            cr,
            ChargingControlHal.KEY_CHARGE_OPTIMIZATION_MODE,
            0,
            UserHandle.USER_CURRENT,
        )
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_ENABLED, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_LIMIT, 80, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_BYPASS, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
    }

    @Test
    fun bypassOnlyHal_disablingBypassAndControlBothReenableCharging() {
        val hal = FakeChargingControl(supportedMode = ChargingControlSupportedMode.BYPASS)
        registerHal(hal)

        val enableResult = ChargingControlHal.applyState(
            context = context,
            enabled = true,
            limitPercent = 80,
            bypassEnabled = true,
        )
        assertThat(enableResult.applied).isTrue()
        assertThat(hal.chargingEnabledState).isFalse()

        // Disabling bypass while keeping control enabled must re-enable charging on BYPASS-only HALs.
        val disableBypassResult = ChargingControlHal.applyState(
            context = context,
            enabled = true,
            limitPercent = 80,
            bypassEnabled = false,
        )
        assertThat(disableBypassResult.applied).isTrue()
        assertThat(hal.chargingEnabledState).isTrue()

        // Re-enable bypass, then turn control completely OFF -> must also re-enable charging.
        ChargingControlHal.applyState(context, enabled = true, limitPercent = 80, bypassEnabled = true)
        assertThat(hal.chargingEnabledState).isFalse()

        val disableAllResult = ChargingControlHal.applyState(
            context = context,
            enabled = false,
            limitPercent = 80,
            bypassEnabled = false,
        )
        assertThat(disableAllResult.applied).isTrue()
        assertThat(hal.chargingEnabledState).isTrue()
    }

    @Test
    fun reapplyOnBoot_afterTileOnlyBypass_disablesControlInsteadOfApplyingLimit() {
        val hal = FakeChargingControl(supportedMode = ChargingControlSupportedMode.LIMIT).apply {
            limitMin = 63
            limitMax = 68
        }
        registerHal(hal)
        val cr = context.contentResolver
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_ENABLED, 1, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_BYPASS, 1, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_LIMIT, 80, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 1, UserHandle.USER_CURRENT)

        ChargingControlHal.reapplyOnBoot(context)

        assertThat(ChargingControlHal.isEnabled(context)).isFalse()
        assertThat(ChargingControlHal.isBypassEnabled(context)).isFalse()
        assertThat(
            Settings.Secure.getIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
        ).isEqualTo(0)
        assertThat(hal.limitMax).isEqualTo(100)
        assertThat(hal.limitMin).isEqualTo(0)
    }

    @Test
    fun reapplyOnBoot_afterUserSettingsLimit_clearsBypassAndReappliesLimit() {
        val hal = FakeChargingControl(supportedMode = ChargingControlSupportedMode.LIMIT)
        registerHal(hal)
        val cr = context.contentResolver
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_ENABLED, 1, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_BYPASS, 1, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, ChargingControlHal.KEY_LIMIT, 85, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)

        ChargingControlHal.reapplyOnBoot(context)

        assertThat(ChargingControlHal.isEnabled(context)).isTrue()
        assertThat(ChargingControlHal.isBypassEnabled(context)).isFalse()
        assertThat(hal.limitMax).isEqualTo(85)
        assertThat(hal.limitMin).isEqualTo(80)
    }

    @Test
    fun applyStateFromSettings_clearsEnabledByTileFlag() {
        val hal = FakeChargingControl(supportedMode = ChargingControlSupportedMode.LIMIT)
        registerHal(hal)
        val cr = context.contentResolver
        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 1, UserHandle.USER_CURRENT)

        val result = ChargingControlHal.applyState(
            context = context,
            enabled = true,
            limitPercent = 80,
            bypassEnabled = false,
        )

        assertThat(result.applied).isTrue()
        assertThat(
            Settings.Secure.getIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
        ).isEqualTo(0)
    }

    private class FakeChargingControl(
        private val supportedMode: Int,
    ) : IChargingControl.Stub() {
        var chargingEnabledState: Boolean = true
        var limitMin: Int = 0
        var limitMax: Int = 100

        override fun getChargingEnabled(): Boolean = chargingEnabledState

        override fun setChargingEnabled(enabled: Boolean) {
            chargingEnabledState = enabled
        }

        override fun getChargingDeadline(): Long = 0L

        override fun setChargingDeadline(deadline: Long) {}

        override fun getChargingLimit(): ChargingLimitInfo =
            ChargingLimitInfo().apply {
                min = limitMin
                max = limitMax
            }

        override fun setChargingLimit(limit: ChargingLimitInfo) {
            limitMin = limit.min
            limitMax = limit.max
        }

        override fun getSupportedMode(): Int = supportedMode

        override fun getInterfaceVersion(): Int = IChargingControl.VERSION

        override fun getInterfaceHash(): String = IChargingControl.HASH
    }

    companion object {
        private val HEALTH_SERVICE = "${IChargingControl.DESCRIPTOR}/default"
        private const val KEY_ENABLED_BY_TILE = "eos_charging_control_enabled_by_tile"
    }
}
