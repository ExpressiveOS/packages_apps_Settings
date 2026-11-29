/*
 * Copyright (C) 2023-2024 The Nameless-AOSP Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.expressiveos.settings.display.refreshrate;

import android.content.Context;
import android.os.Bundle;

import com.android.internal.util.expressiveos.DisplayRefreshRateHelper;

import com.android.settings.R;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import java.util.ArrayList;
import java.util.List;

import org.expressiveos.display.RefreshRateManager;
import org.expressiveos.settings.fragment.PerAppListConfigFragment;

@SearchIndexable
public class PerAppRefreshRateFragment extends PerAppListConfigFragment {

    private DisplayRefreshRateHelper mHelper;
    private RefreshRateManager mRefreshRateManager;

    private List<String> mEntries = new ArrayList<>();
    private List<Integer> mValues = new ArrayList<>();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final Context context = requireContext();
        mHelper = DisplayRefreshRateHelper.getInstance(context);
        mRefreshRateManager = context.getSystemService(RefreshRateManager.class);

        mEntries = new ArrayList<>();
        mEntries.add(getString(R.string.per_app_refresh_rate_default));
        mValues = new ArrayList<>();
        mValues.add(-1);

        if (mHelper != null) {
            final List<Integer> supported = mHelper.getSupportedRefreshRateList();
            if (supported != null) {
                for (int refreshRate : supported) {
                    mEntries.add(String.valueOf(refreshRate) + " Hz");
                    mValues.add(refreshRate);
                }
            }
        }
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.per_app_refresh_rate_config;
    }

    @Override
    protected int getTopInfoResId() {
        return R.string.per_app_refresh_rate_summary;
    }

    @Override
    protected List<String> getEntries() {
        return mEntries;
    }

    @Override
    protected List<Integer> getValues() {
        return mValues;
    }

    @Override
    protected int getCurrentValue(String packageName, int uid) {
        if (mRefreshRateManager == null) {
            return -1;
        }
        return mRefreshRateManager.getRefreshRateForPackage(packageName);
    }

    @Override
    protected void onValueChanged(String packageName, int uid, int value) {
        if (mRefreshRateManager == null) {
            return;
        }
        if (value > 0) {
            mRefreshRateManager.setRefreshRateForPackage(packageName, value);
        } else {
            mRefreshRateManager.unsetRefreshRateForPackage(packageName);
        }
    }

    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.per_app_refresh_rate_config) {
                @Override
                protected boolean isPageSearchEnabled(Context context) {
                    final RefreshRateManager manager =
                            context.getSystemService(RefreshRateManager.class);
                    final DisplayRefreshRateHelper helper =
                            DisplayRefreshRateHelper.getInstance(context);
                    return manager != null
                            && helper != null
                            && helper.getSupportedRefreshRateList().size() > 1;
                }
            };
}
