/*
 * Copyright (C) 2020 The Android Open Source Project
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

package com.android.keyguard;

import android.os.SystemProperties;
import android.os.UserHandle;
import android.text.TextUtils;

import com.android.internal.widget.LockscreenCredential;
import com.android.keyguard.KeyguardSecurityModel.SecurityMode;

import java.nio.charset.StandardCharsets;

/**
 * Minimal PIN-to-user router for DualSpace experiments.
 *
 * <p>Configuration is read from persistent system properties:
 * <ul>
 *     <li>persist.sys.dualspace.enabled</li>
 *     <li>persist.sys.dualspace.user1 / persist.sys.dualspace.pin1</li>
 *     <li>persist.sys.dualspace.user2 / persist.sys.dualspace.pin2</li>
 * </ul>
 */
final class DualSpacePinRouter {

    private static final String PROP_ENABLED = "persist.sys.dualspace.enabled";
    private static final String PROP_USER_1 = "persist.sys.dualspace.user1";
    private static final String PROP_PIN_1 = "persist.sys.dualspace.pin1";
    private static final String PROP_USER_2 = "persist.sys.dualspace.user2";
    private static final String PROP_PIN_2 = "persist.sys.dualspace.pin2";

    boolean isEnabled() {
        return SystemProperties.getBoolean(PROP_ENABLED, false);
    }

    int resolveTargetUserId(LockscreenCredential credential, int defaultUserId,
            SecurityMode securityMode) {
        if (!canRoute(credential, securityMode)) {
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

    boolean shouldDismissForTargetUser(int userId, SecurityMode securityMode) {
        if (!isEnabled() || securityMode != SecurityMode.PIN) {
            return false;
        }
        return userId == getConfiguredUserId(PROP_USER_1)
                || userId == getConfiguredUserId(PROP_USER_2);
    }

    private boolean canRoute(LockscreenCredential credential, SecurityMode securityMode) {
        return isEnabled() && securityMode == SecurityMode.PIN
                && credential != null && credential.isPin();
    }

    private static int getConfiguredUserId(String key) {
        final String value = SystemProperties.get(key, "");
        if (TextUtils.isEmpty(value)) {
            return UserHandle.USER_NULL;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return UserHandle.USER_NULL;
        }
    }

    private static boolean matchesConfiguredPin(LockscreenCredential credential, String pinKey) {
        final String configuredPin = SystemProperties.get(pinKey, "");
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
}
