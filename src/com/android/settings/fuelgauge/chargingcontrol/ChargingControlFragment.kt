/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge.chargingcontrol

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.Utils
import com.android.settings.search.BaseSearchIndexProvider
import com.android.settingslib.search.SearchIndexable
import com.android.settingslib.widget.BannerMessagePreference
import com.android.settingslib.widget.BannerMessagePreference.AttentionLevel
import com.android.settingslib.widget.MainSwitchPreference
import com.android.settingslib.widget.SliderPreference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Custom Charging Control settings fragment backed by vendor.expressiveos.health.IChargingControl.
 *
 * Enforces mutual exclusion with Pixel's stock 80% Charging Optimization
 * (Settings.Secure.CHARGE_OPTIMIZATION_MODE) via live observation and explicit user notice so both
 * controllers never fight over charger sysfs nodes.
 */
@SearchIndexable
class ChargingControlFragment : SettingsPreferenceFragment() {

    private var conflictBanner: BannerMessagePreference? = null
    private var mainSwitch: MainSwitchPreference? = null
    private var limitSlider: SliderPreference? = null
    private var bypassSwitch: SwitchPreferenceCompat? = null

    private var supportedMode: Int = 0
    private var recentlyDisabledStockOptimization: Boolean = false
    private var isApplyingState: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val halExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "EosChargingControlUi").apply { isDaemon = true }
    }

    private val chargingSettingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (isApplyingState) return
            val ctx = context ?: return
            if (ChargingControlHal.isStockChargingOptimizationActive(ctx)) {
                recentlyDisabledStockOptimization = false
                ChargingControlHal.reconcileWithStockOptimization(ctx)
            }
            refreshUi()
        }
    }

    override fun getPreferenceScreenResId(): Int = R.xml.charging_control_settings

    override fun getMetricsCategory(): Int = MetricsEvent.EXPRESSIVE_STUDIO

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)

        supportedMode = ChargingControlHal.getSupportedMode()
        if (supportedMode == 0) {
            finish()
            return
        }

        conflictBanner = findPreference(KEY_CONFLICT_BANNER)
        mainSwitch = findPreference(KEY_MAIN_SWITCH)
        limitSlider = findPreference(KEY_LIMIT_SLIDER)
        bypassSwitch = findPreference(KEY_BYPASS_SWITCH)

        limitSlider?.apply {
            max = ChargingControlHal.MAX_LIMIT_PERCENT / ChargingControlHal.LIMIT_STEP
            min = ChargingControlHal.MIN_LIMIT_PERCENT / ChargingControlHal.LIMIT_STEP
            setSliderIncrement(1)
            setTickVisible(true)
            setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_TICKS)
            setUpdatesContinuously(false)
            isVisible = ChargingControlHal.supportsLimit(supportedMode)
            onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                val step = newValue as? Int ?: return@OnPreferenceChangeListener false
                val targetPercent = ChargingControlHal.clampLimit(step * ChargingControlHal.LIMIT_STEP)
                applyChargingStateAsync(
                    enabled = mainSwitch?.isChecked == true,
                    limitPercent = targetPercent,
                    bypassEnabled = bypassSwitch?.isChecked == true,
                )
                true
            }
        }

        bypassSwitch?.apply {
            isVisible = ChargingControlHal.supportsBypass(supportedMode)
            summary = if (ChargingControlHal.supportsHardwareBypass(supportedMode)
                || ChargingControlHal.supportsToggle(supportedMode)
            ) {
                getString(R.string.charging_control_bypass_summary)
            } else {
                getString(R.string.charging_control_bypass_limit_summary)
            }
            onPreferenceChangeListener = Preference.OnPreferenceChangeListener { _, newValue ->
                val targetBypass = newValue as? Boolean ?: return@OnPreferenceChangeListener false
                val ctx = context ?: return@OnPreferenceChangeListener false
                applyChargingStateAsync(
                    enabled = mainSwitch?.isChecked == true,
                    limitPercent = ChargingControlHal.getLimitPercent(ctx),
                    bypassEnabled = targetBypass,
                )
                true
            }
        }

        mainSwitch?.onPreferenceChangeListener =
            Preference.OnPreferenceChangeListener { _, newValue ->
                val targetEnabled = newValue as? Boolean ?: return@OnPreferenceChangeListener false
                val ctx = context ?: return@OnPreferenceChangeListener false
                val limit = ChargingControlHal.getLimitPercent(ctx)
                val bypass = targetEnabled && ChargingControlHal.isBypassEnabled(ctx)
                applyChargingStateAsync(
                    enabled = targetEnabled,
                    limitPercent = limit,
                    bypassEnabled = bypass,
                )
                true
            }
    }

    override fun onStart() {
        super.onStart()
        val ctx = context ?: return
        val cr = ctx.contentResolver
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ChargingControlHal.KEY_CHARGE_OPTIMIZATION_MODE),
            false,
            chargingSettingsObserver,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ChargingControlHal.KEY_ENABLED),
            false,
            chargingSettingsObserver,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ChargingControlHal.KEY_LIMIT),
            false,
            chargingSettingsObserver,
        )
        cr.registerContentObserver(
            Settings.Secure.getUriFor(ChargingControlHal.KEY_BYPASS),
            false,
            chargingSettingsObserver,
        )
        ChargingControlHal.reconcileWithStockOptimization(ctx)
        refreshUi()
    }

    override fun onStop() {
        context?.contentResolver?.unregisterContentObserver(chargingSettingsObserver)
        super.onStop()
    }

    override fun onDestroy() {
        halExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun applyChargingStateAsync(
        enabled: Boolean,
        limitPercent: Int,
        bypassEnabled: Boolean,
    ) {
        val appContext = context?.applicationContext ?: return
        isApplyingState = true
        setControlsEnabled(false)
        halExecutor.execute {
            val result = try {
                ChargingControlHal.applyState(
                    context = appContext,
                    enabled = enabled,
                    limitPercent = limitPercent,
                    bypassEnabled = bypassEnabled,
                )
            } catch (e: RuntimeException) {
                ChargingControlHal.ApplyResult(
                    applied = false,
                    disabledStockOptimization = false,
                    enabled = ChargingControlHal.isEnabled(appContext),
                    limitPercent = ChargingControlHal.getLimitPercent(appContext),
                    bypassEnabled = ChargingControlHal.isBypassEnabled(appContext),
                )
            }
            mainHandler.post {
                isApplyingState = false
                if (!isAdded || context == null) return@post
                if (result.disabledStockOptimization) {
                    recentlyDisabledStockOptimization = true
                } else if (!result.enabled) {
                    recentlyDisabledStockOptimization = false
                }
                if (!result.applied) {
                    Toast.makeText(
                        appContext,
                        R.string.charging_control_apply_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                refreshUi()
            }
        }
    }

    private fun setControlsEnabled(enabled: Boolean) {
        mainSwitch?.isEnabled = enabled
        limitSlider?.isEnabled = enabled
        bypassSwitch?.isEnabled = enabled
    }

    private fun refreshUi() {
        val ctx = context ?: return
        val stockActive = ChargingControlHal.isStockChargingOptimizationActive(ctx)
        val enabled = !stockActive && ChargingControlHal.isEnabled(ctx)
        val limit = ChargingControlHal.getLimitPercent(ctx)
        val bypass = enabled && ChargingControlHal.isBypassEnabled(ctx)

        conflictBanner?.apply {
            when {
                stockActive -> {
                    isVisible = true
                    setAttentionLevel(AttentionLevel.MEDIUM)
                    title = getString(R.string.charging_control_conflict_stock_active_title)
                    summary = getString(R.string.charging_control_conflict_stock_active_summary)
                }
                recentlyDisabledStockOptimization && enabled -> {
                    isVisible = true
                    setAttentionLevel(AttentionLevel.NORMAL)
                    title = getString(R.string.charging_control_conflict_stock_disabled_title)
                    summary = getString(R.string.charging_control_conflict_stock_disabled_summary)
                }
                else -> {
                    isVisible = false
                }
            }
        }

        mainSwitch?.apply {
            isEnabled = true
            isChecked = enabled
        }

        limitSlider?.apply {
            isVisible = ChargingControlHal.supportsLimit(supportedMode)
            isEnabled = enabled && !bypass
            value = limit / ChargingControlHal.LIMIT_STEP
            title = getString(
                R.string.charging_control_limit_title,
                Utils.formatPercentage(limit),
            )
        }

        bypassSwitch?.apply {
            isVisible = ChargingControlHal.supportsBypass(supportedMode)
            isEnabled = enabled
            isChecked = bypass
        }
    }

    companion object {
        private const val KEY_CONFLICT_BANNER = "charging_control_conflict_banner"
        private const val KEY_MAIN_SWITCH = "charging_control_enabled"
        private const val KEY_LIMIT_SLIDER = "charging_control_limit"
        private const val KEY_BYPASS_SWITCH = "charging_control_bypass"

        @JvmField
        val SEARCH_INDEX_DATA_PROVIDER: BaseSearchIndexProvider =
            object : BaseSearchIndexProvider(R.xml.charging_control_settings) {
                override fun isPageSearchEnabled(context: Context): Boolean =
                    ChargingControlHal.isSupported()
            }
    }
}
