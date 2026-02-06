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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.when;

import android.app.IActivityManager;
import android.os.RemoteException;
import android.os.UserHandle;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import com.android.internal.widget.LockscreenCredential;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class DualPinManagerTests {
    @Mock private IActivityManager mActivityManager;

    private DualPinManager mDualPinManager;

    @Before
    public void setUp() {
        MockitoAnnotations.initMocks(this);
        mDualPinManager = new DualPinManager(mActivityManager);
    }

    @Test
    public void getTargetUserId_primaryPin_returnsPrimaryUser() {
        final LockscreenCredential credential = LockscreenCredential.createPin("0000");
        try {
            assertEquals(0, mDualPinManager.getTargetUserId(credential));
        } finally {
            credential.zeroize();
        }
    }

    @Test
    public void getTargetUserId_secondaryPin_returnsSecondaryUser() {
        final LockscreenCredential credential = LockscreenCredential.createPin("1234");
        try {
            assertEquals(10, mDualPinManager.getTargetUserId(credential));
        } finally {
            credential.zeroize();
        }
    }

    @Test
    public void getTargetUserId_nonMappedPin_returnsUserNull() {
        final LockscreenCredential credential = LockscreenCredential.createPin("1111");
        try {
            assertEquals(UserHandle.USER_NULL, mDualPinManager.getTargetUserId(credential));
        } finally {
            credential.zeroize();
        }
    }

    @Test
    public void shouldSwitchUser_requiresMappedPair() {
        assertTrue(mDualPinManager.shouldSwitchUser(0, 10));
        assertTrue(mDualPinManager.shouldSwitchUser(10, 0));
        assertFalse(mDualPinManager.shouldSwitchUser(0, 0));
        assertFalse(mDualPinManager.shouldSwitchUser(20, 0));
        assertFalse(mDualPinManager.shouldSwitchUser(0, 20));
    }

    @Test
    public void switchUser_returnsFalseWhenAmsRejects() throws RemoteException {
        when(mActivityManager.switchUser(10)).thenReturn(false);
        assertFalse(mDualPinManager.switchUser(10));
    }

    @Test
    public void switchUser_returnsFalseOnRemoteException() throws RemoteException {
        when(mActivityManager.switchUser(10)).thenThrow(new RemoteException("boom"));
        assertFalse(mDualPinManager.switchUser(10));
    }

    @Test
    public void switchUser_returnsTrueWhenAmsAccepts() throws RemoteException {
        when(mActivityManager.switchUser(10)).thenReturn(true);
        assertTrue(mDualPinManager.switchUser(10));
    }
}
