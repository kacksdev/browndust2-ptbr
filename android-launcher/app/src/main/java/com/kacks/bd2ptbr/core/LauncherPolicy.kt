package com.kacks.bd2ptbr.core

enum class LauncherAction { ACCESS, RECOVER, INSTALL, UPDATE, REPAIR, CHECK }
data class PrimaryChoice(val action: LauncherAction, val label: String)

/** Presentation decisions only. The engine independently validates every file operation. */
object LauncherPolicy {
    fun primary(access: Boolean, pending: Boolean, installed: String?, offered: String?): PrimaryChoice {
        if (!access) return PrimaryChoice(LauncherAction.ACCESS, "PREPARAR ACESSO")
        if (pending) return PrimaryChoice(LauncherAction.RECOVER, "RECUPERAR INSTALAÇÃO")
        if (offered == null || (installed != null && compareVersions(offered, installed) < 0))
            return PrimaryChoice(LauncherAction.CHECK, "BUSCAR ATUALIZAÇÕES")
        if (installed == null) return PrimaryChoice(LauncherAction.INSTALL, "INSTALAR TRADUÇÃO")
        return if (compareVersions(offered, installed) > 0)
            PrimaryChoice(LauncherAction.UPDATE, "ATUALIZAR TRADUÇÃO")
        else PrimaryChoice(LauncherAction.REPAIR, "REPARAR / REINSTALAR")
    }
}
