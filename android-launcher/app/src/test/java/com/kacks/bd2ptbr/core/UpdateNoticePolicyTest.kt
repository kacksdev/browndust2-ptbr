package com.kacks.bd2ptbr.core

import org.junit.Assert.*
import org.junit.Test

class UpdateNoticePolicyTest {
    @Test fun optionalPermissionAndInstallationAreRequired() {
        assertFalse(UpdateNoticePolicy.shouldNotify(false, true, "0.4.0", "0.5.5", null))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, false, "0.4.0", "0.5.5", null))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, null, "0.5.5", null))
        assertTrue(UpdateNoticePolicy.shouldNotify(true, true, "0.4.0", "0.5.5", null))
    }
    @Test fun dismissedVersionDoesNotRepeatAndOlderCatalogDoesNotNotify() {
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, "0.4.0", "0.5.5", "0.5.5"))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, "0.5.5", "0.5.5", null))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, "0.5.5", "0.4.0", null))
        assertTrue(UpdateNoticePolicy.shouldNotify(true, true, "0.4.0", "0.5.6", "0.5.5"))
    }
    @Test fun numericVersionsAndInvalidInputAreHandled() {
        assertTrue(UpdateNoticePolicy.shouldNotify(true, true, "0.5.9", "0.5.10", "0.5.9"))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, "bad", "0.5.5", null))
        assertFalse(UpdateNoticePolicy.shouldNotify(true, true, "0.4.0", null, null))
    }
}
