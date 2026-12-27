/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge.chargingcontrol

import android.content.Context
import android.os.BatteryManager
import android.os.RemoteException
import android.os.ServiceManager
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import vendor.expressiveos.health.ChargingControlSupportedMode
import vendor.expressiveos.health.ChargingLimitInfo
import vendor.expressiveos.health.IChargingControl

/**
 * Non-blocking client for ExpressiveOS's vendor.expressiveos.health.IChargingControl HAL.
 *
 * Strictly gated on ServiceManager.isDeclared + ServiceManager.checkService so devices without
 * eos_health (such as Pixel 11 models using GoogleBatteryHal directly) stay untouched and never
 * block on HAL discovery. Also coordinates mutual exclusion with stock Pixel 80% Charging
 * Optimization (Settings.Secure.CHARGE_OPTIMIZATION_MODE) so both controllers never fight over
 * charger sysfs nodes.
 */
object ChargingControlHal {

    private const val TAG = "ChargingControlHal"
    // IChargingControl.DESCRIPTOR uses runtime String.replace('$', '.') in generated AIDL,
    // so INSTANCE must be a runtime val rather than const val (avoids K2 kapt IR crash).
    private val INSTANCE = "${IChargingControl.DESCRIPTOR}/default"

    const val KEY_CHARGE_OPTIMIZATION_MODE = Settings.Secure.CHARGE_OPTIMIZATION_MODE
    const val KEY_ENABLED = "eos_charging_control_enabled"
    const val KEY_LIMIT = "eos_charging_control_limit"
    const val KEY_BYPASS = "eos_charging_control_bypass"
    const val KEY_ENABLED_BY_TILE = "eos_charging_control_enabled_by_tile"

    const val MIN_LIMIT_PERCENT = 50
    const val MAX_LIMIT_PERCENT = 95
    const val DEFAULT_LIMIT_PERCENT = 80
    const val LIMIT_STEP = 5

    private const val LIMIT_HYSTERESIS = 5
    private const val MIN_BYPASS_LEVEL_PERCENT = 20
    private const val MAX_BYPASS_LEVEL_PERCENT = 99
    private const val DEFAULT_START_PERCENT = 0
    private const val DEFAULT_STOP_PERCENT = 100

    data class ApplyResult(
        val applied: Boolean,
        val disabledStockOptimization: Boolean,
        val enabled: Boolean,
        val limitPercent: Int,
        val bypassEnabled: Boolean,
    )

    private fun getHal(): IChargingControl? {
        return try {
            if (!ServiceManager.isDeclared(INSTANCE)) {
                return null
            }
            val binder = ServiceManager.checkService(INSTANCE) ?: return null
            IChargingControl.Stub.asInterface(binder)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to query $INSTANCE", e)
            null
        }
    }

    fun getSupportedMode(): Int {
        val hal = getHal() ?: return 0
        return try {
            hal.supportedMode
        } catch (e: RemoteException) {
            Log.w(TAG, "getSupportedMode failed", e)
            0
        } catch (e: RuntimeException) {
            Log.w(TAG, "getSupportedMode failed", e)
            0
        }
    }

    fun isSupported(): Boolean {
        val mode = getSupportedMode()
        return (mode and (
            ChargingControlSupportedMode.LIMIT or
                ChargingControlSupportedMode.TOGGLE or
                ChargingControlSupportedMode.BYPASS
            )) != 0
    }

    fun supportsLimit(mode: Int = getSupportedMode()): Boolean =
        (mode and ChargingControlSupportedMode.LIMIT) != 0

    fun supportsToggle(mode: Int = getSupportedMode()): Boolean =
        (mode and ChargingControlSupportedMode.TOGGLE) != 0

    fun supportsHardwareBypass(mode: Int = getSupportedMode()): Boolean =
        (mode and ChargingControlSupportedMode.BYPASS) != 0

    fun supportsBypass(mode: Int = getSupportedMode()): Boolean =
        supportsHardwareBypass(mode) || supportsToggle(mode) || supportsLimit(mode)

    fun isStockChargingOptimizationActive(context: Context): Boolean {
        return Settings.Secure.getIntForUser(
            context.contentResolver,
            KEY_CHARGE_OPTIMIZATION_MODE,
            0,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    fun isEnabled(context: Context): Boolean {
        return Settings.Secure.getIntForUser(
            context.contentResolver,
            KEY_ENABLED,
            0,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    fun getLimitPercent(context: Context): Int {
        val raw = Settings.Secure.getIntForUser(
            context.contentResolver,
            KEY_LIMIT,
            DEFAULT_LIMIT_PERCENT,
            UserHandle.USER_CURRENT,
        )
        return clampLimit(raw)
    }

    fun isBypassEnabled(context: Context): Boolean {
        return Settings.Secure.getIntForUser(
            context.contentResolver,
            KEY_BYPASS,
            0,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    fun isEnabledByTile(context: Context): Boolean {
        return Settings.Secure.getIntForUser(
            context.contentResolver,
            KEY_ENABLED_BY_TILE,
            0,
            UserHandle.USER_CURRENT,
        ) != 0
    }

    fun clampLimit(percent: Int): Int {
        val clamped = percent.coerceIn(MIN_LIMIT_PERCENT, MAX_LIMIT_PERCENT)
        val steps = (clamped - MIN_LIMIT_PERCENT + LIMIT_STEP / 2) / LIMIT_STEP
        return (MIN_LIMIT_PERCENT + steps * LIMIT_STEP).coerceIn(MIN_LIMIT_PERCENT, MAX_LIMIT_PERCENT)
    }

    /**
     * If stock Pixel 80% Charging Optimization was turned on externally while custom Charging
     * Control was enabled, yield cleanly by clearing our settings flags without overwriting the
     * HAL limit that stock HealthService just applied.
     */
    fun reconcileWithStockOptimization(context: Context): Boolean {
        if (!isStockChargingOptimizationActive(context)) {
            return false
        }
        val wasEnabled = isEnabled(context) || isBypassEnabled(context) || isEnabledByTile(context)
        if (wasEnabled) {
            val cr = context.contentResolver
            Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
            Settings.Secure.putIntForUser(cr, KEY_ENABLED, 0, UserHandle.USER_CURRENT)
            Settings.Secure.putIntForUser(cr, KEY_BYPASS, 0, UserHandle.USER_CURRENT)
            Log.i(TAG, "Stock 80% Charging Optimization active; yielded custom Charging Control")
        }
        return wasEnabled
    }

    fun applyState(
        context: Context,
        enabled: Boolean,
        limitPercent: Int,
        bypassEnabled: Boolean,
    ): ApplyResult {
        val clampedLimit = clampLimit(limitPercent)
        val effectiveBypass = enabled && bypassEnabled
        val hal = getHal()
        val mode = if (hal != null) {
            try {
                hal.supportedMode
            } catch (e: RemoteException) {
                Log.w(TAG, "getSupportedMode failed during applyState", e)
                0
            } catch (e: RuntimeException) {
                Log.w(TAG, "getSupportedMode failed during applyState", e)
                0
            }
        } else {
            0
        }

        if (hal == null || mode == 0) {
            return ApplyResult(
                applied = false,
                disabledStockOptimization = false,
                enabled = isEnabled(context),
                limitPercent = getLimitPercent(context),
                bypassEnabled = isBypassEnabled(context),
            )
        }

        val cr = context.contentResolver
        var disabledStock = false

        if (enabled) {
            if (isStockChargingOptimizationActive(context)) {
                Settings.Secure.putIntForUser(
                    cr,
                    KEY_CHARGE_OPTIMIZATION_MODE,
                    0,
                    UserHandle.USER_CURRENT,
                )
                disabledStock = true
                Log.i(TAG, "Disabled stock 80% Charging Optimization for mutual exclusion")
            }

            val applied = try {
                if (effectiveBypass) {
                    applyBypassLocked(context, hal, mode)
                } else {
                    if (supportsHardwareBypass(mode) || supportsToggle(mode)) {
                        hal.setChargingEnabled(true)
                    }
                    if (supportsLimit(mode)) {
                        setLimit(hal, clampedLimit)
                    }
                    true
                }
            } catch (e: RemoteException) {
                Log.e(TAG, "Failed to apply enabled charging control state", e)
                false
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed to apply enabled charging control state", e)
                false
            }

            if (!applied) {
                if (disabledStock) {
                    Settings.Secure.putIntForUser(
                        cr,
                        KEY_CHARGE_OPTIMIZATION_MODE,
                        1,
                        UserHandle.USER_CURRENT,
                    )
                }
                return ApplyResult(
                    applied = false,
                    disabledStockOptimization = false,
                    enabled = isEnabled(context),
                    limitPercent = getLimitPercent(context),
                    bypassEnabled = isBypassEnabled(context),
                )
            }

            Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
            Settings.Secure.putIntForUser(cr, KEY_ENABLED, 1, UserHandle.USER_CURRENT)
            Settings.Secure.putIntForUser(cr, KEY_LIMIT, clampedLimit, UserHandle.USER_CURRENT)
            Settings.Secure.putIntForUser(
                cr,
                KEY_BYPASS,
                if (effectiveBypass) 1 else 0,
                UserHandle.USER_CURRENT,
            )
            return ApplyResult(
                applied = true,
                disabledStockOptimization = disabledStock,
                enabled = true,
                limitPercent = clampedLimit,
                bypassEnabled = effectiveBypass,
            )
        }

        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_ENABLED, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_BYPASS, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_LIMIT, clampedLimit, UserHandle.USER_CURRENT)

        // Do not clobber sysfs if stock 80% Charging Optimization owns the HAL now.
        if (isStockChargingOptimizationActive(context)) {
            return ApplyResult(
                applied = true,
                disabledStockOptimization = false,
                enabled = false,
                limitPercent = clampedLimit,
                bypassEnabled = false,
            )
        }

        val restored = try {
            if (supportsHardwareBypass(mode) || supportsToggle(mode)) {
                hal.setChargingEnabled(true)
            }
            if (supportsLimit(mode)) {
                val reset = ChargingLimitInfo().apply {
                    min = DEFAULT_START_PERCENT
                    max = DEFAULT_STOP_PERCENT
                }
                hal.setChargingLimit(reset)
            }
            true
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to reset charging control HAL", e)
            false
        } catch (e: RuntimeException) {
            Log.e(TAG, "Failed to reset charging control HAL", e)
            false
        }

        return ApplyResult(
            applied = restored,
            disabledStockOptimization = false,
            enabled = false,
            limitPercent = clampedLimit,
            bypassEnabled = false,
        )
    }

    /**
     * Re-applies the persisted charging limit after reboot. Transient bypass charging is cleared
     * on boot so the phone never stays stuck uncharged across restarts.
     */
    fun reapplyOnBoot(context: Context) {
        if (!isSupported()) {
            return
        }
        val cr = context.contentResolver
        val wasEnabledByTile = isEnabledByTile(context)
        Settings.Secure.putIntForUser(cr, KEY_BYPASS, 0, UserHandle.USER_CURRENT)
        Settings.Secure.putIntForUser(cr, KEY_ENABLED_BY_TILE, 0, UserHandle.USER_CURRENT)
        if (isStockChargingOptimizationActive(context)) {
            reconcileWithStockOptimization(context)
            return
        }
        if (wasEnabledByTile) {
            val result = applyState(
                context = context,
                enabled = false,
                limitPercent = getLimitPercent(context),
                bypassEnabled = false,
            )
            Log.i(TAG, "Cleared transient bypass-tile charging control state on boot applied=${result.applied}")
            return
        }
        if (!isEnabled(context)) {
            return
        }
        val limit = getLimitPercent(context)
        val result = applyState(
            context = context,
            enabled = true,
            limitPercent = limit,
            bypassEnabled = false,
        )
        Log.i(TAG, "Boot reapply charging control limit=$limit applied=${result.applied}")
    }

    private fun applyBypassLocked(context: Context, hal: IChargingControl, mode: Int): Boolean {
        if (supportsHardwareBypass(mode) || supportsToggle(mode)) {
            hal.setChargingEnabled(false)
            return true
        }
        if (supportsLimit(mode)) {
            val batteryManager = context.getSystemService(BatteryManager::class.java)
            val currentLevel = batteryManager?.getIntProperty(
                BatteryManager.BATTERY_PROPERTY_CAPACITY
            ) ?: DEFAULT_LIMIT_PERCENT
            val holdLevel = currentLevel.coerceIn(MIN_BYPASS_LEVEL_PERCENT, MAX_BYPASS_LEVEL_PERCENT)
            setLimit(hal, holdLevel)
            return true
        }
        return false
    }

    private fun setLimit(hal: IChargingControl, stopPercent: Int) {
        val boundedStop = stopPercent.coerceIn(MIN_BYPASS_LEVEL_PERCENT, DEFAULT_STOP_PERCENT)
        val startPercent = if (boundedStop >= DEFAULT_STOP_PERCENT) {
            DEFAULT_START_PERCENT
        } else {
            (boundedStop - LIMIT_HYSTERESIS).coerceAtLeast(0)
        }
        val limit = ChargingLimitInfo().apply {
            min = startPercent
            max = boundedStop
        }
        hal.setChargingLimit(limit)
    }
}
