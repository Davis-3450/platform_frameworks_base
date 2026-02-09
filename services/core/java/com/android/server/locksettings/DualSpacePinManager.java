/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.server.locksettings;

import android.annotation.UserIdInt;
import android.app.IActivityManager;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Handler;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Slog;

import com.android.internal.annotations.VisibleForTesting;
import com.android.internal.widget.LockscreenCredential;

import java.nio.charset.StandardCharsets;

/**
 * Resolves DualSpace PIN mappings and performs user switching after successful authentication.
 */
final class DualSpacePinManager {
    static final String TAG = "DualSpacePinManager";

    private static final String PROP_ENABLED = "persist.sys.dualspace.enabled";
    private static final String PROP_USER_1 = "persist.sys.dualspace.user1";
    private static final String PROP_PIN_1 = "persist.sys.dualspace.pin1";
    private static final String PROP_USER_2 = "persist.sys.dualspace.user2";
    private static final String PROP_PIN_2 = "persist.sys.dualspace.pin2";

    static final String KEY_PENDING_TARGET_USER_ID = "dual_pin_pending_target_user_id";
    static final String KEY_PENDING_TARGET_USER_SET_AT = "dual_pin_pending_target_user_set_at";
    static final long PENDING_TARGET_TTL_MILLIS = 2500;

    interface PropertySource {
        boolean getBoolean(String key, boolean defaultValue);
        String get(String key, String defaultValue);
    }

    private static final class SystemPropertySource implements PropertySource {
        @Override
        public boolean getBoolean(String key, boolean defaultValue) {
            return SystemProperties.getBoolean(key, defaultValue);
        }

        @Override
        public String get(String key, String defaultValue) {
            return SystemProperties.get(key, defaultValue);
        }
    }

    private final IActivityManager mActivityManager;
    private final Handler mHandler;
    private final ContentResolver mContentResolver;
    private final PropertySource mPropertySource;
    private final Runnable mClearPendingRunnable = this::clearPendingTargetUser;

    DualSpacePinManager(Context context, IActivityManager activityManager, Handler handler) {
        this(context, activityManager, handler, new SystemPropertySource());
    }

    @VisibleForTesting
    DualSpacePinManager(Context context, IActivityManager activityManager, Handler handler,
            PropertySource propertySource) {
        mActivityManager = activityManager;
        mHandler = handler;
        mContentResolver = context.getContentResolver();
        mPropertySource = propertySource;
    }

    int resolveTargetUserId(LockscreenCredential credential, int defaultUserId) {
        if (!canRoutePin(credential)) {
            return defaultUserId;
        }

        final int user1 = getConfiguredUserId(PROP_USER_1);
        if (user1 != UserHandle.USER_NULL && matchesConfiguredPin(credential, PROP_PIN_1)) {
            return user1;
        }

        final int user2 = getConfiguredUserId(PROP_USER_2);
        if (user2 != UserHandle.USER_NULL && matchesConfiguredPin(credential, PROP_PIN_2)) {
            return user2;
        }

        return defaultUserId;
    }

    boolean shouldSwitchToVerifiedUser(LockscreenCredential credential,
            @UserIdInt int verifiedUserId, @UserIdInt int foregroundUserId) {
        if (foregroundUserId == UserHandle.USER_NULL || foregroundUserId == verifiedUserId) {
            return false;
        }
        return resolveTargetUserId(credential, UserHandle.USER_NULL) == verifiedUserId;
    }

    void markPendingTargetUser(@UserIdInt int targetUserId) {
        final long now = SystemClock.elapsedRealtime();
        Settings.Global.putLong(mContentResolver, KEY_PENDING_TARGET_USER_SET_AT, now);
        Settings.Global.putInt(mContentResolver, KEY_PENDING_TARGET_USER_ID, targetUserId);
        mHandler.removeCallbacks(mClearPendingRunnable);
        mHandler.postDelayed(mClearPendingRunnable, PENDING_TARGET_TTL_MILLIS);
        Slog.d(TAG, "Pending target user set to " + targetUserId);
    }

    void switchUserAsync(@UserIdInt int targetUserId) {
        mHandler.post(() -> {
            try {
                if (!mActivityManager.switchUser(targetUserId)) {
                    Slog.w(TAG, "switchUser(" + targetUserId + ") returned false");
                    mHandler.removeCallbacks(mClearPendingRunnable);
                    clearPendingTargetUser();
                }
            } catch (RemoteException e) {
                Slog.w(TAG, "switchUser(" + targetUserId + ") failed", e);
                mHandler.removeCallbacks(mClearPendingRunnable);
                clearPendingTargetUser();
            }
        });
    }

    private boolean canRoutePin(LockscreenCredential credential) {
        return isEnabled() && credential != null && credential.isPin();
    }

    private boolean isEnabled() {
        return mPropertySource.getBoolean(PROP_ENABLED, false);
    }

    private int getConfiguredUserId(String key) {
        final String value = mPropertySource.get(key, "");
        if (TextUtils.isEmpty(value)) {
            return UserHandle.USER_NULL;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return UserHandle.USER_NULL;
        }
    }

    private boolean matchesConfiguredPin(LockscreenCredential credential, String pinKey) {
        final String configuredPin = mPropertySource.get(pinKey, "");
        if (TextUtils.isEmpty(configuredPin)) {
            return false;
        }

        final byte[] enteredCredential = credential.getCredential();
        if (enteredCredential == null) {
            return false;
        }
        final byte[] configuredBytes = configuredPin.getBytes(StandardCharsets.UTF_8);
        if (enteredCredential.length != configuredBytes.length) {
            return false;
        }

        int mismatch = 0;
        for (int i = 0; i < enteredCredential.length; i++) {
            mismatch |= enteredCredential[i] ^ configuredBytes[i];
        }
        return mismatch == 0;
    }

    private void clearPendingTargetUser() {
        Settings.Global.putInt(mContentResolver, KEY_PENDING_TARGET_USER_ID, UserHandle.USER_NULL);
        Settings.Global.putLong(mContentResolver, KEY_PENDING_TARGET_USER_SET_AT, 0);
        Slog.d(TAG, "Pending target user cleared");
    }
}
