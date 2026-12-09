/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.settings.biometrics.fingerprint.feature;

import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.SFPS_STAGE_CENTER;
import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.SFPS_STAGE_FINGERTIP;
import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.SFPS_STAGE_LEFT_EDGE;
import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.SFPS_STAGE_NO_ANIMATION;
import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.SFPS_STAGE_RIGHT_EDGE;
import static com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling.STAGE_UNKNOWN;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.hardware.biometrics.BiometricFingerprintConstants;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ServiceManager;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.animation.AccelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.android.internal.annotations.VisibleForTesting;
import com.android.settings.R;
import com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling;

import com.google.hardware.biometrics.sidefps.IFingerprintExt;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

public class SfpsEnrollmentFeatureImpl implements SfpsEnrollmentFeature {
    private static final String TAG = "SfpsEnrollmentFeature";
    private static final String FP_HAL_SERVICE_NAME =
            "android.hardware.biometrics.fingerprint.IFingerprint/default";

    private static final float[] PIXEL_SFPS_STAGE_THRESHOLDS =
            new float[] {0f, 0.04f, 0.48f, 0.52f};

    @VisibleForTesting
    public static final int HELP_ANIMATOR_DURATION = 550;

    @Nullable
    private FingerprintManager mFingerprintManager = null;

    @Nullable
    private AlertDialog mHelpDialog = null;

    @Nullable
    private WeakReference<Activity> mHelpDialogActivityRef = null;

    @Override
    public int getCurrentSfpsEnrollStage(int progressSteps, Function<Integer, Integer> mapper) {
        if (mapper == null) {
            return STAGE_UNKNOWN;
        }
        if (progressSteps < mapper.apply(0)) {
            return SFPS_STAGE_NO_ANIMATION;
        } else if (progressSteps < mapper.apply(1)) {
            return SFPS_STAGE_CENTER;
        } else if (progressSteps < mapper.apply(2)) {
            return SFPS_STAGE_FINGERTIP;
        } else if (progressSteps < mapper.apply(3)) {
            return SFPS_STAGE_LEFT_EDGE;
        } else {
            return SFPS_STAGE_RIGHT_EDGE;
        }
    }

    @Override
    public CharSequence getFeaturedVendorString(Context context, int id, CharSequence msg) {
        if (isGoogleDevice() && isPauseEnrollHelpCode(id)) {
            if (!TextUtils.isEmpty(msg)) {
                return msg;
            }
            final String fallback = getVendorAcquireFallbackString(context);
            return !TextUtils.isEmpty(fallback) ? fallback : msg;
        }
        return msg;
    }

    @Override
    public int getFeaturedStageHeaderResource(int stage) {
        return switch (stage) {
            case SFPS_STAGE_NO_ANIMATION
                    -> R.string.security_settings_fingerprint_enroll_repeat_title;
            case SFPS_STAGE_CENTER -> R.string.security_settings_sfps_enroll_finger_center_title;
            case SFPS_STAGE_FINGERTIP -> R.string.security_settings_sfps_enroll_fingertip_title;
            case SFPS_STAGE_LEFT_EDGE -> R.string.security_settings_sfps_enroll_left_edge_title;
            case SFPS_STAGE_RIGHT_EDGE -> R.string.security_settings_sfps_enroll_right_edge_title;
            default -> throw new IllegalArgumentException("Invalid stage: " + stage);
        };
    }

    @Override
    public int getSfpsEnrollLottiePerStage(int stage) {
        return switch (stage) {
            case SFPS_STAGE_NO_ANIMATION -> R.raw.sfps_lottie_no_animation;
            case SFPS_STAGE_CENTER -> R.raw.sfps_lottie_pad_center;
            case SFPS_STAGE_FINGERTIP -> R.raw.sfps_lottie_tip;
            case SFPS_STAGE_LEFT_EDGE -> R.raw.sfps_lottie_left_edge;
            case SFPS_STAGE_RIGHT_EDGE -> R.raw.sfps_lottie_right_edge;
            default -> throw new IllegalArgumentException("Invalid stage: " + stage);
        };
    }

    @Override
    public void handleOnEnrollmentHelp(
            int helpMsgId,
            CharSequence helpString,
            Supplier<FingerprintEnrollEnrolling> enrollingSupplier) {
        handleEnrollmentHelpForActivity(
                helpMsgId,
                helpString,
                enrollingSupplier != null ? enrollingSupplier.get() : null);
    }

    @VisibleForTesting
    void handleEnrollmentHelpForActivity(
            int helpMsgId,
            @Nullable CharSequence helpString,
            @Nullable Activity activity) {
        if (!isGoogleDevice() || !isPauseEnrollHelpCode(helpMsgId)) {
            return;
        }

        final IFingerprintExt fpExt = resolveFingerprintExt();
        if (fpExt == null) {
            return;
        }

        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            resumeEnrollSafely(fpExt);
            return;
        }

        final Activity existingActivity =
                mHelpDialogActivityRef != null ? mHelpDialogActivityRef.get() : null;
        if (mHelpDialog != null && mHelpDialog.isShowing() && existingActivity == activity) {
            return;
        }
        if (mHelpDialog != null) {
            mHelpDialog.setOnDismissListener(null);
            try {
                if (mHelpDialog.isShowing()) {
                    mHelpDialog.dismiss();
                }
            } catch (IllegalArgumentException e) {
                Log.w(TAG, "Ignoring stale SFPS help dialog dismiss", e);
            }
            mHelpDialog = null;
            mHelpDialogActivityRef = null;
        }

        final CharSequence dialogMessage = !TextUtils.isEmpty(helpString)
                ? helpString
                : getVendorAcquireFallbackString(activity);

        final AtomicBoolean resumed = new AtomicBoolean(false);
        final AlertDialog dialog = new AlertDialog.Builder(activity, R.style.Theme_AlertDialog)
                .setMessage(dialogMessage)
                .setPositiveButton(android.R.string.ok, (d, which) -> d.dismiss())
                .create();

        final Application.ActivityLifecycleCallbacks lifecycleObserver =
                new Application.ActivityLifecycleCallbacks() {
                    @Override
                    public void onActivityCreated(
                            @NonNull Activity a, @Nullable Bundle savedInstanceState) {}

                    @Override
                    public void onActivityStarted(@NonNull Activity a) {}

                    @Override
                    public void onActivityResumed(@NonNull Activity a) {}

                    @Override
                    public void onActivityPaused(@NonNull Activity a) {}

                    @Override
                    public void onActivityStopped(@NonNull Activity a) {}

                    @Override
                    public void onActivitySaveInstanceState(
                            @NonNull Activity a, @NonNull Bundle outState) {}

                    @Override
                    public void onActivityDestroyed(@NonNull Activity a) {
                        a.unregisterActivityLifecycleCallbacks(this);
                        if (mHelpDialog == dialog) {
                            mHelpDialog = null;
                            mHelpDialogActivityRef = null;
                        }
                        dialog.setOnDismissListener(null);
                        try {
                            if (dialog.isShowing()) {
                                dialog.dismiss();
                            }
                        } catch (IllegalArgumentException e) {
                            Log.w(TAG, "Ignoring dialog dismiss on destroyed activity", e);
                        }
                        if (resumed.compareAndSet(false, true)) {
                            resumeEnrollSafely(fpExt);
                        }
                    }
                };

        dialog.setOnDismissListener(d -> {
            activity.unregisterActivityLifecycleCallbacks(lifecycleObserver);
            if (mHelpDialog == dialog) {
                mHelpDialog = null;
                mHelpDialogActivityRef = null;
            }
            if (resumed.compareAndSet(false, true)) {
                resumeEnrollSafely(fpExt);
            }
        });
        dialog.setCanceledOnTouchOutside(false);

        activity.registerActivityLifecycleCallbacks(lifecycleObserver);
        mHelpDialog = dialog;
        mHelpDialogActivityRef = new WeakReference<>(activity);
        try {
            dialog.show();
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to show SFPS help dialog; resuming HAL directly", e);
            activity.unregisterActivityLifecycleCallbacks(lifecycleObserver);
            mHelpDialog = null;
            mHelpDialogActivityRef = null;
            if (resumed.compareAndSet(false, true)) {
                resumeEnrollSafely(fpExt);
            }
        }
    }

    @Override
    public float getEnrollStageThreshold(@NonNull Context context, int index) {
        if (isGoogleDevice()) {
            if (index < 0) {
                return 0f;
            }
            if (index >= PIXEL_SFPS_STAGE_THRESHOLDS.length) {
                return 1f;
            }
            return PIXEL_SFPS_STAGE_THRESHOLDS[index];
        }
        if (mFingerprintManager == null) {
            mFingerprintManager = context.getSystemService(FingerprintManager.class);
        }
        return mFingerprintManager.getEnrollStageThreshold(index);
    }

    @Override
    public Animator getHelpAnimator(@NonNull View target) {
        final float translationX = 40;
        final ObjectAnimator help = ObjectAnimator.ofFloat(target,
                "translationX" /* propertyName */,
                0, translationX, -1 * translationX, translationX, 0f);
        help.setInterpolator(new AccelerateInterpolator());
        help.setDuration(HELP_ANIMATOR_DURATION);
        help.setAutoCancel(false);
        return help;
    }

    @Override
    public boolean shouldAdjustHeaderText(@NonNull Configuration conf, boolean isFolded) {
        return conf.orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private static boolean isGoogleDevice() {
        return "google".equalsIgnoreCase(Build.BRAND);
    }

    private static boolean isPauseEnrollHelpCode(int helpMsgId) {
        return helpMsgId == BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_IMMOBILE
                || helpMsgId == BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_VENDOR_BASE;
    }

    @NonNull
    private static String getVendorAcquireFallbackString(@Nullable Context context) {
        if (context == null) {
            return "";
        }
        try {
            final String[] messages =
                    context.getResources().getStringArray(R.array.fingerprint_acquired_vendor);
            if (messages != null && messages.length > 0 && messages[0] != null) {
                return messages[0];
            }
        } catch (Resources.NotFoundException e) {
            Log.w(TAG, "Missing fingerprint_acquired_vendor array", e);
        }
        return "";
    }

    @Nullable
    private static IFingerprintExt resolveFingerprintExt() {
        try {
            final IBinder service = ServiceManager.getService(FP_HAL_SERVICE_NAME);
            if (service == null) {
                Log.w(TAG, "Fingerprint HAL binder not found: " + FP_HAL_SERVICE_NAME);
                return null;
            }
            final IBinder extBinder = service.getExtension();
            if (extBinder == null) {
                Log.w(TAG, "Fingerprint HAL returned null sidefps extension");
                return null;
            }
            return IFingerprintExt.Stub.asInterface(extBinder);
        } catch (RemoteException | SecurityException e) {
            Log.e(TAG, "Failed to resolve sidefps IFingerprintExt", e);
            return null;
        }
    }

    private static void resumeEnrollSafely(@NonNull IFingerprintExt fpExt) {
        try {
            fpExt.resumeEnroll();
        } catch (RemoteException | SecurityException e) {
            Log.e(TAG, "Failed to invoke IFingerprintExt.resumeEnroll()", e);
        }
    }
}
