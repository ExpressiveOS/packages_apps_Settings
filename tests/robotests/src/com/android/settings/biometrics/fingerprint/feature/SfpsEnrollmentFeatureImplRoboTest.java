/*
 * Copyright (C) 2026 The ExpressiveOS Project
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

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import android.content.Context;
import android.content.DialogInterface;
import android.hardware.biometrics.BiometricFingerprintConstants;
import android.hardware.fingerprint.FingerprintManager;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentActivity;

import com.android.settings.R;
import com.android.settings.biometrics.fingerprint.FingerprintEnrollEnrolling;
import com.android.settings.testutils.shadow.ShadowAlertDialogCompat;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowServiceManager;
import org.robolectric.util.ReflectionHelpers;

import java.io.FileDescriptor;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(shadows = {ShadowAlertDialogCompat.class})
public class SfpsEnrollmentFeatureImplRoboTest {

    private static final String FP_HAL_SERVICE =
            "android.hardware.biometrics.fingerprint.IFingerprint/default";
    private static final String EXT_DESCRIPTOR =
            "com.google.hardware.biometrics.sidefps.IFingerprintExt";
    private static final int TRANSACTION_RESUME_ENROLL = IBinder.FIRST_CALL_TRANSACTION + 1;

    private String mOriginalBrand;
    private Context mContext;
    private FingerprintManager mMockFingerprintManager;
    private AtomicInteger mResumeEnrollCalls;
    private List<String> mTransactedDescriptors;
    private Binder mExtBinder;

    @Before
    public void setUp() {
        mOriginalBrand = Build.BRAND;
        ShadowAlertDialogCompat.reset();
        mContext = spy(RuntimeEnvironment.application);
        mMockFingerprintManager = mock(FingerprintManager.class);
        doReturn(mMockFingerprintManager).when(mContext)
                .getSystemService(FingerprintManager.class);
        doReturn(0.36f).when(mMockFingerprintManager).getEnrollStageThreshold(1);

        mResumeEnrollCalls = new AtomicInteger(0);
        mTransactedDescriptors = new ArrayList<>();
        mExtBinder = new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                    throws RemoteException {
                if (code == TRANSACTION_RESUME_ENROLL) {
                    data.enforceInterface(EXT_DESCRIPTOR);
                    mTransactedDescriptors.add(EXT_DESCRIPTOR);
                    mResumeEnrollCalls.incrementAndGet();
                    if (reply != null) {
                        reply.writeNoException();
                    }
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            }
        };
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", mOriginalBrand);
        ShadowAlertDialogCompat.reset();
    }

    @Test
    public void getEnrollStageThreshold_googleBrand_returnsPixelSfpsThresholds() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        assertThat(feature.getEnrollStageThreshold(mContext, -1)).isEqualTo(0f);
        assertThat(feature.getEnrollStageThreshold(mContext, 0)).isEqualTo(0f);
        assertThat(feature.getEnrollStageThreshold(mContext, 1)).isEqualTo(0.04f);
        assertThat(feature.getEnrollStageThreshold(mContext, 2)).isEqualTo(0.48f);
        assertThat(feature.getEnrollStageThreshold(mContext, 3)).isEqualTo(0.52f);
        assertThat(feature.getEnrollStageThreshold(mContext, 4)).isEqualTo(1f);
    }

    @Test
    public void getEnrollStageThreshold_nonGoogleBrand_delegatesToFingerprintManager() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "generic");
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        assertThat(feature.getEnrollStageThreshold(mContext, 1)).isEqualTo(0.36f);
    }

    @Test
    public void handleEnrollmentHelp_immobileOnGoogle_showsDialogAndCallsResumeEnrollOnOk() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        ShadowServiceManager.addService(FP_HAL_SERVICE, wrapWithExtension(mExtBinder));

        FragmentActivity activity = createThemedActivityController().setup().get();
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        feature.handleEnrollmentHelpForActivity(
                BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_IMMOBILE,
                "Change the position of your finger slightly each time",
                activity);

        AlertDialog dialog = ShadowAlertDialogCompat.getLatestAlertDialog();
        assertThat(dialog).isNotNull();
        assertThat(dialog.isShowing()).isTrue();
        assertThat(mResumeEnrollCalls.get()).isEqualTo(0);

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertThat(mResumeEnrollCalls.get()).isEqualTo(1);
        assertThat(mTransactedDescriptors).containsExactly(EXT_DESCRIPTOR);
    }

    @Test
    public void handleEnrollmentHelp_vendorBaseCanceledDialog_stillCallsResumeEnrollOnce() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        ShadowServiceManager.addService(FP_HAL_SERVICE, wrapWithExtension(mExtBinder));

        FragmentActivity activity = createThemedActivityController().setup().get();
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        CharSequence featuredMsg = feature.getFeaturedVendorString(
                mContext, BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_VENDOR_BASE, "");
        assertThat(featuredMsg.toString()).isNotEmpty();

        feature.handleEnrollmentHelpForActivity(
                BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_VENDOR_BASE,
                "",
                activity);

        AlertDialog dialog = ShadowAlertDialogCompat.getLatestAlertDialog();
        assertThat(dialog).isNotNull();
        assertThat(ShadowAlertDialogCompat.shadowOf(dialog).getMessage().toString())
                .isNotEmpty();

        dialog.cancel();
        ShadowLooper.idleMainLooper();

        assertThat(mResumeEnrollCalls.get()).isEqualTo(1);
    }

    @Test
    public void handleEnrollmentHelp_activityDestroyedDuringFoldChange_dismissesAndResumesOnce() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        ShadowServiceManager.addService(FP_HAL_SERVICE, wrapWithExtension(mExtBinder));

        ActivityController<FragmentActivity> controller = createThemedActivityController().setup();
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        feature.handleEnrollmentHelpForActivity(
                BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_IMMOBILE,
                "Move slightly",
                controller.get());

        AlertDialog dialog = ShadowAlertDialogCompat.getLatestAlertDialog();
        assertThat(dialog).isNotNull();
        assertThat(dialog.isShowing()).isTrue();

        controller.pause().stop().destroy();
        ShadowLooper.idleMainLooper();

        assertThat(dialog.isShowing()).isFalse();
        assertThat(mResumeEnrollCalls.get()).isEqualTo(1);
    }

    @Test
    public void handleOnEnrollmentHelp_finishingActivitySupplier_resumesImmediatelyWithoutDialog() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        ShadowServiceManager.addService(FP_HAL_SERVICE, wrapWithExtension(mExtBinder));

        FingerprintEnrollEnrolling finishingMock = mock(FingerprintEnrollEnrolling.class);
        doReturn(true).when(finishingMock).isFinishing();
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        feature.handleOnEnrollmentHelp(
                BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_IMMOBILE,
                "Move slightly",
                () -> finishingMock);

        assertThat(ShadowAlertDialogCompat.getLatestAlertDialog()).isNull();
        assertThat(mResumeEnrollCalls.get()).isEqualTo(1);
    }

    @Test
    public void handleEnrollmentHelp_missingHalExtension_doesNotCrash() {
        ReflectionHelpers.setStaticField(Build.class, "BRAND", "google");
        ShadowServiceManager.addService(FP_HAL_SERVICE, wrapWithExtension(null));

        FragmentActivity activity = createThemedActivityController().setup().get();
        SfpsEnrollmentFeatureImpl feature = new SfpsEnrollmentFeatureImpl();

        feature.handleEnrollmentHelpForActivity(
                BiometricFingerprintConstants.FINGERPRINT_ACQUIRED_IMMOBILE,
                "Move slightly",
                activity);

        assertThat(ShadowAlertDialogCompat.getLatestAlertDialog()).isNull();
        assertThat(mResumeEnrollCalls.get()).isEqualTo(0);
    }

    private static ActivityController<FragmentActivity> createThemedActivityController() {
        ActivityController<FragmentActivity> controller =
                Robolectric.buildActivity(FragmentActivity.class);
        controller.get().setTheme(R.style.GlifTheme_Light);
        return controller;
    }

    private static IBinder wrapWithExtension(IBinder extension) {
        final Binder delegate = new Binder();
        return new IBinder() {
            @Override
            public IBinder getExtension() {
                return extension;
            }

            @Override
            public String getInterfaceDescriptor() {
                return delegate.getInterfaceDescriptor();
            }

            @Override
            public boolean pingBinder() {
                return delegate.pingBinder();
            }

            @Override
            public boolean isBinderAlive() {
                return delegate.isBinderAlive();
            }

            @Override
            public IInterface queryLocalInterface(String descriptor) {
                return null;
            }

            @Override
            public void dump(FileDescriptor fd, String[] args) {
            }

            @Override
            public void dumpAsync(FileDescriptor fd, String[] args) {
            }

            @Override
            public boolean transact(int code, Parcel data, Parcel reply, int flags)
                    throws RemoteException {
                return delegate.transact(code, data, reply, flags);
            }

            @Override
            public void linkToDeath(DeathRecipient recipient, int flags) {
            }

            @Override
            public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
                return true;
            }
        };
    }
}
