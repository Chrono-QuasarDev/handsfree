package com.handsfree.exec

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OemTelephonyPackagesTest {

    @Test
    fun allowsKnownTelephonyPackagesAndRejectsOwnAppOrUnknownPackages() {
        assertTrue(OemTelephonyPackages.isAllowed("com.android.phone"))
        assertTrue(OemTelephonyPackages.isAllowed("com.samsung.android.incallui"))
        assertTrue(OemTelephonyPackages.isAllowed("com.samsung.android.dialer"))
        assertTrue(OemTelephonyPackages.isAllowed("com.google.android.dialer"))

        assertFalse(OemTelephonyPackages.isAllowed("com.handsfree"))
        assertFalse(OemTelephonyPackages.isAllowed("com.handsfree.debug"))
        assertFalse(OemTelephonyPackages.isAllowed("com.android.systemui"))
        assertFalse(OemTelephonyPackages.isAllowed("com.android.settings"))
        assertFalse(OemTelephonyPackages.isAllowed(""))
        assertFalse(OemTelephonyPackages.isAllowed(null))
    }
}
