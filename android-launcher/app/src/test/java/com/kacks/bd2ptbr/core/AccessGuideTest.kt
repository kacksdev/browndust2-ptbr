package com.kacks.bd2ptbr.core

import org.junit.Assert.*
import org.junit.Test

class AccessGuideTest {
    @Test fun supportedSystemsOnlyGetAnAvailableStartupMethod() {
        for(api in 26..36) {
            val ids = AccessGuide.pages(api, "samsung").map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            assertEquals(api >= 30, "wireless" in ids)
            assertEquals(api < 30, "computer" in ids)
            assertTrue(ids.containsAll(listOf("install", "authorize", "done")))
        }
    }
    @Test fun resumingNeverLosesAnUnfinishedSlideOrRepeatsCompletedSetup() {
        assertEquals("install-confirm", AccessGuide.firstPage(GuidePhase.INSTALL, 33, false, "install-confirm"))
        assertEquals("code", AccessGuide.firstPage(GuidePhase.START, 33, false, "code"))
        assertEquals("start", AccessGuide.firstPage(GuidePhase.START, 33, true, "done"))
        assertEquals("computer", AccessGuide.firstPage(GuidePhase.START, 28, false, "code"))
        assertEquals("authorize", AccessGuide.firstPage(GuidePhase.AUTHORIZE, 33, false, "code"))
        assertEquals("done", AccessGuide.firstPage(GuidePhase.READY, 33, true, "install"))
    }
    @Test fun officialApkIdentityIsIndependentOfTheLauncherSigningKey() {
        ShizukuApkPolicy.validate(ShizukuApkPolicy.BYTES, ShizukuApkPolicy.HASH, ShizukuApkPolicy.PACKAGE,
            ShizukuApkPolicy.CODE, setOf(ShizukuApkPolicy.SIGNER))
        val invalid = listOf<() -> Unit>(
            { ShizukuApkPolicy.validate(1, ShizukuApkPolicy.HASH, ShizukuApkPolicy.PACKAGE, ShizukuApkPolicy.CODE, setOf(ShizukuApkPolicy.SIGNER)) },
            { ShizukuApkPolicy.validate(ShizukuApkPolicy.BYTES, "0".repeat(64), ShizukuApkPolicy.PACKAGE, ShizukuApkPolicy.CODE, setOf(ShizukuApkPolicy.SIGNER)) },
            { ShizukuApkPolicy.validate(ShizukuApkPolicy.BYTES, ShizukuApkPolicy.HASH, "com.kacks.bd2ptbr", ShizukuApkPolicy.CODE, setOf(ShizukuApkPolicy.SIGNER)) },
            { ShizukuApkPolicy.validate(ShizukuApkPolicy.BYTES, ShizukuApkPolicy.HASH, ShizukuApkPolicy.PACKAGE, ShizukuApkPolicy.CODE, setOf("0".repeat(64))) }
        )
        invalid.forEach { action -> try { action(); fail("Invalid dependency accepted") } catch(_: IllegalArgumentException) { } }
    }
}
