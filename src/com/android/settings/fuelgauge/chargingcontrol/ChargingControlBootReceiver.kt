/*
 * SPDX-FileCopyrightText: 2026 The ExpressiveOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.settings.fuelgauge.chargingcontrol

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.util.concurrent.Executors

/**
 * Re-applies the persisted custom charging limit after reboot when eos_health is declared and
 * stock 80% Charging Optimization is not active.
 */
class ChargingControlBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        BOOT_EXECUTOR.execute {
            try {
                ChargingControlHal.reapplyOnBoot(appContext)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reapply custom charging control at boot", t)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ChargingControlBoot"
        private val BOOT_EXECUTOR = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "EosChargingControlBoot").apply { isDaemon = true }
        }
    }
}
