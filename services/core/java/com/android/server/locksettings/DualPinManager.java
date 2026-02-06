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

import android.app.IActivityManager;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Slog;

import com.android.internal.widget.LockscreenCredential;

import java.util.Arrays;

final class DualPinManager {
    static final String TAG = "DualPinInterceptor";

    // MVP hardcoded mapping: replace with secure settings when needed.
    private static final byte[] PRIMARY_PIN = new byte[] {'0', '0', '0', '0'};
    private static final byte[] SECONDARY_PIN = new byte[] {'1', '2', '3', '4'};
    private static final int PRIMARY_USER_ID = 0;
    private static final int SECONDARY_USER_ID = 10;

    private final IActivityManager mActivityManager;

    DualPinManager(IActivityManager activityManager) {
        mActivityManager = activityManager;
    }

    int getTargetUserId(LockscreenCredential credential) {
        if (credential == null || !credential.isPin()) {
            return UserHandle.USER_NULL;
        }
        Slog.i(TAG, "Evaluating PIN mapping (plaintext length=" + credential.size() + ")");
        final byte[] enteredPin = credential.getCredential();
        if (Arrays.equals(PRIMARY_PIN, enteredPin)) {
            return PRIMARY_USER_ID;
        }
        if (Arrays.equals(SECONDARY_PIN, enteredPin)) {
            return SECONDARY_USER_ID;
        }
        return UserHandle.USER_NULL;
    }

    boolean shouldSwitchUser(int currentUserId, int targetUserId) {
        return isMappedUserId(currentUserId)
                && isMappedUserId(targetUserId)
                && currentUserId != targetUserId;
    }

    private boolean isMappedUserId(int userId) {
        return userId == PRIMARY_USER_ID || userId == SECONDARY_USER_ID;
    }

    boolean switchUser(int targetUserId) {
        try {
            Slog.i(TAG, "Switching user to " + targetUserId);
            final boolean switched = mActivityManager.switchUser(targetUserId);
            if (!switched) {
                Slog.w(TAG, "ActivityManager rejected user switch to " + targetUserId);
            }
            return switched;
        } catch (RemoteException e) {
            Slog.w(TAG, "Failed to switch user to " + targetUserId, e);
            return false;
        } catch (RuntimeException e) {
            Slog.w(TAG, "Unexpected error while switching to user " + targetUserId, e);
            return false;
        }
    }
}
