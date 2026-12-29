package com.kacks.bd2ptbr

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import com.kacks.bd2ptbr.core.*
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

fun gameIdentity(context: Context): Client {
    val pm=context.packageManager
    val flags=if(Build.VERSION.SDK_INT>=28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
    @Suppress("DEPRECATION") val info=pm.getPackageInfo(GAME_PACKAGE,flags)
    @Suppress("DEPRECATION") val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo!!.apkContentsSigners else info.signatures!!
    requireThat(signatures.size==1,"Assinatura múltipla não suportada")
    val ai=info.applicationInfo!!
    val apks=listOf(ai.sourceDir)+ai.splitSourceDirs.orEmpty()
    val arm64=apks.any { path -> java.util.zip.ZipFile(path).use { z -> z.entries().toList().any { it.name=="lib/arm64-v8a/libil2cpp.so" } } }
    requireThat(arm64,"Cliente ARM64/IL2CPP não confirmado nos APKs instalados")
    @Suppress("DEPRECATION") val code=if(Build.VERSION.SDK_INT>=28) info.longVersionCode else info.versionCode.toLong()
    return Client(info.versionName?:"",code,hex(MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray())),"arm64-v8a","il2cpp","observed")
}
class LegacyFileOps(private val context: Context, private val closed: ()->Boolean):GameFiles {
    private val store=CatalogFileStore(File(Environment.getExternalStorageDirectory(),"Android/data/$GAME_PACKAGE/files"),::requireClosed)
    override fun identity()=gameIdentity(context)
    override fun requireClosed() {
        requireThat(closed(),"Feche o jogo e confirme antes de continuar")
        val running=(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).runningAppProcesses.orEmpty().any { it.processName==GAME_PACKAGE || it.processName.startsWith("$GAME_PACKAGE:") }
        requireThat(!running,"BD2 ativo. Veja Ajuda → Jogo fechado.")
    }
    override fun availableBytes()=store.availableBytes()
    override fun sourcePaths()=store.sourcePaths()
    override fun fingerprint(path:String)=store.fingerprint(path)
    override fun pull(path:String,target:File) { store.file(path).inputStream().use { i->FileOutputStream(target).use { o->i.copyTo(o);o.fd.sync() } } }
    override fun replace(path:String,source:File,expected:Fingerprint) {
        source.inputStream().use { store.replace(path,it,source.length(),sha(source),expected) }
    }
    override fun close() {}
}
