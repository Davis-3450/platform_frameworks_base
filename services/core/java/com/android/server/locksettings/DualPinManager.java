// Dual pin manager

package com.android.server.locksettings;

final class DualPinManager {
    static final String TAG = "DualPinInterceptor";

    // MVP hardcoded mapping:
    private static final String PRIMARY_PIN = "000000";
    private static final String SECONDARY_PIN = "111111";
    private static final int PRIMARY_USER_ID = 0;
    private static final int SECONDARY_USER_ID = 10;

    // TODO: Make this configurable later
    DualPinManager() {
    }

}