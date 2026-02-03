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
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Slog;

import com.android.internal.widget.LockscreenCredential;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class DualPinManager {
    static final String TAG = "DualPinInterceptor";

    // MVP hardcoded mapping.
    private static final byte[] PRIMARY_PIN_BYTES =
            "000000".getBytes(StandardCharsets.UTF_8);
    private static final byte[] SECONDARY_PIN_BYTES =
            "111111".getBytes(StandardCharsets.UTF_8);
    private static final int PRIMARY_USER_ID = 0;
    private static final int SECONDARY_USER_ID = 10;

    static final String KEY_PENDING_TARGET_USER_ID = "dual_pin_pending_target_user_id";
    static final String KEY_PENDING_TARGET_USER_SET_AT = "dual_pin_pending_target_user_set_at";
    static final long PENDING_TARGET_TTL_MILLIS = 2500;

    private final IActivityManager mActivityManager;
    private final Handler mHandler;
    private final ContentResolver mContentResolver;
    private final Runnable mClearPendingRunnable = this::clearPendingTargetUser;

    DualPinManager(Context context, IActivityManager activityManager, Handler handler) {
        mActivityManager = activityManager;
        mHandler = handler;
        mContentResolver = context.getContentResolver();
    }

    @UserIdInt
    int getTargetUserId(LockscreenCredential credential) {
        if (credential == null || !credential.isPin()) {
            return UserHandle.USER_NULL;
        }
        final byte[] entered = credential.getCredential();
        if (entered == null) {
            return UserHandle.USER_NULL;
        }
        if (Arrays.equals(entered, PRIMARY_PIN_BYTES)) {
            return PRIMARY_USER_ID;
        }
        if (Arrays.equals(entered, SECONDARY_PIN_BYTES)) {
            return SECONDARY_USER_ID;
        }
        return UserHandle.USER_NULL;
    }

    boolean shouldSwitchUser(@UserIdInt int currentUserId, @UserIdInt int targetUserId) {
        return targetUserId != UserHandle.USER_NULL && targetUserId != currentUserId;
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
                    clearPendingTargetUser();
                }
            } catch (RemoteException e) {
                Slog.w(TAG, "switchUser(" + targetUserId + ") failed", e);
                clearPendingTargetUser();
            }
        });
    }

    private void clearPendingTargetUser() {
        Settings.Global.putInt(mContentResolver, KEY_PENDING_TARGET_USER_ID, UserHandle.USER_NULL);
        Settings.Global.putLong(mContentResolver, KEY_PENDING_TARGET_USER_SET_AT, 0);
        Slog.d(TAG, "Pending target user cleared");
    }
}
