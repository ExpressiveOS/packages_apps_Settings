/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge.chargingcontrol

import android.content.Context
import com.android.settings.R
import com.android.settings.Utils
import com.android.settings.core.BasePreferenceController

/**
 * Battery summary entry controller for custom Charging Control.
 *
 * Strictly hidden (UNSUPPORTED_ON_DEVICE) whenever vendor.expressiveos.health.IChargingControl
 * is not declared/available, keeping Pixel 11 devices 100% on stock GoogleBatteryHal 80% charging.
 */
class ChargingControlPreferenceController(
    context: Context,
    preferenceKey: String,
) : BasePreferenceController(context, preferenceKey) {

    override fun getAvailabilityStatus(): Int {
        return if (ChargingControlHal.isSupported()) {
            AVAILABLE
        } else {
            UNSUPPORTED_ON_DEVICE
        }
    }

    override fun getSummary(): CharSequence {
        if (ChargingControlHal.isStockChargingOptimizationActive(mContext)) {
            return mContext.getString(R.string.charging_control_summary_stock_active)
        }
        if (!ChargingControlHal.isEnabled(mContext)) {
            return mContext.getString(R.string.charging_control_summary_off)
        }
        if (ChargingControlHal.isBypassEnabled(mContext)) {
            return mContext.getString(R.string.charging_control_summary_bypass)
        }
        val limit = ChargingControlHal.getLimitPercent(mContext)
        return mContext.getString(
            R.string.charging_control_summary_limit,
            Utils.formatPercentage(limit),
        )
    }
}
