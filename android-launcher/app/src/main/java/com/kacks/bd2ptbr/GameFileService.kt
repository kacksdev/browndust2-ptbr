package com.kacks.bd2ptbr

import android.content.Context
import android.os.Binder
import android.os.ParcelFileDescriptor
import com.kacks.bd2ptbr.core.*
import java.io.File
import java.util.concurrent.TimeUnit

/** Runs only after permission. No generic shell or private-data access. */
class GameFileService(context: Context) : IGameFileService.Stub() {
    private val owner = context.applicationInfo.uid
    private val store = CatalogFileStore(File("/storage/emulated/${owner / 100000}/Android/data/$GAME_PACKAGE/files"), ::requireGameClosed)
    private fun caller() { if(Binder.getCallingUid()!=owner)throw SecurityException("Cliente não autorizado") }
    private inline fun <T> checked(block:()->T):T {
        caller()
        try{return block()}
        catch(error:IllegalStateException){throw error}
        // IllegalStateException is explicitly supported by public Parcel IPC.
        // Do not send checked IOExceptions or use hidden framework exception types.
        catch(error:Exception){throw IllegalStateException(error.message?:"Operação de arquivo recusada")}
    }
    override fun serviceUid(): Int = checked { android.os.Process.myUid() }
    @Synchronized override fun requireGameClosed():Unit = checked {
        val process = ProcessBuilder("/system/bin/pidof", GAME_PACKAGE).start()
        if (!process.waitFor(4, TimeUnit.SECONDS)) { process.destroyForcibly(); throw java.io.IOException("Não foi possível confirmar que o jogo está fechado") }
        val output = process.inputStream.bufferedReader().use { it.readText().take(1024).trim() }
        val error = process.errorStream.bufferedReader().use { it.readText().take(1024).trim() }
        // Keep the same fail-closed condition. An unavailable probe is not proof
        // that the game is running, and must not be presented as such.
        val message = if(process.exitValue() == 0 && error.isEmpty() && output.matches(Regex("[1-9][0-9]*(\\s+[1-9][0-9]*)*")))
            "BD2 ativo. Veja Ajuda → Jogo fechado."
        else "Não foi possível conferir se o BD2 está fechado (código ${process.exitValue()}). Confira o acesso no Shizuku e tente novamente."
        requireThat(process.exitValue() == 1 && output.isEmpty() && error.isEmpty(), message)
    }
    override fun availableBytes(): Long = checked { store.availableBytes() }
    @Synchronized override fun sourcePaths(): Array<String> = checked { store.sourcePaths().toTypedArray() }
    @Synchronized override fun fingerprint(relativePath: String): String = checked {
        val fp=store.fingerprint(relativePath); "${fp.bytes}:${fp.hash}"
    }
    @Synchronized override fun openRead(relativePath: String): ParcelFileDescriptor = checked {
        val file=store.file(relativePath)
        requireThat(file.isFile && file.length() in 1..MAX_FILE, "Arquivo oficial ausente ou excessivo")
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    @Synchronized override fun replace(relativePath: String, source: ParcelFileDescriptor, bytes: Long, sha256: String, expectedBytes: Long, expectedSha256: String):Unit = checked {
        ParcelFileDescriptor.AutoCloseInputStream(source).use { input ->
            store.replace(relativePath,input,bytes,sha256,Fingerprint(expectedBytes,expectedSha256))
        }
    }
    override fun destroy() {
        check(Binder.getCallingUid() in setOf(owner,2000,0)) { "Cliente não autorizado" }
        kotlin.system.exitProcess(0)
    }
}
