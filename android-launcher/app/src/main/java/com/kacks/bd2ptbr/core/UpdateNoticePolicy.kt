package com.kacks.bd2ptbr.core

/** One notice per newer translation version; never a download/install decision. */
object UpdateNoticePolicy {
    fun shouldNotify(enabled: Boolean, permitted: Boolean, installed: String?, offered: String?, lastNotified: String?): Boolean {
        if (!enabled || !permitted || installed == null || offered == null) return false
        return try {
            compareVersions(offered, installed) > 0 &&
                (lastNotified == null || compareVersions(offered, lastNotified) > 0)
        } catch (_: Exception) { false }
    }
}
