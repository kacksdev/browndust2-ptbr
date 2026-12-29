package com.kacks.bd2ptbr.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherPolicyTest {
    @Test fun interruptedInstallMustRecoverBeforeOfferingAnotherPackage() {
        assertEquals(LauncherAction.RECOVER, LauncherPolicy.primary(true, true, "0.4.0", "0.5.5").action)
        assertEquals(LauncherAction.ACCESS, LauncherPolicy.primary(false, true, "0.4.0", "0.5.5").action)
    }
    @Test fun singleButtonDistinguishesInstallUpgradeAndRepair() {
        assertEquals(LauncherAction.INSTALL, LauncherPolicy.primary(true, false, null, "0.4.0").action)
        assertEquals(LauncherAction.UPDATE, LauncherPolicy.primary(true, false, "0.4.0", "0.5.5").action)
        assertEquals(LauncherAction.REPAIR, LauncherPolicy.primary(true, false, "0.4.0", "0.4.0").action)
    }
    @Test fun missingChannelAndOlderOfferNeverBecomeAnInstallAction() {
        assertEquals(LauncherAction.CHECK, LauncherPolicy.primary(true, false, "0.4.0", null).action)
        assertEquals(LauncherAction.CHECK, LauncherPolicy.primary(true, false, "0.5.5", "0.4.0").action)
    }
}
