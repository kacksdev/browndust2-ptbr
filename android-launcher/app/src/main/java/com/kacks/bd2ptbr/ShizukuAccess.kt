package com.kacks.bd2ptbr

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.kacks.bd2ptbr.core.*
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
enum class AccessStep { STORAGE, INSTALL, START, AUTHORIZE, READY, UPDATE }
data class AccessStatus(val step: AccessStep, val legacy: Boolean = false)

class ShizukuAccess(private val context: Context) {
    private val main=Handler(Looper.getMainLooper())
    @Volatile private var service: IGameFileService? = null
    @Volatile private var connection: ServiceConnection? = null
    private val args=Shizuku.UserServiceArgs(ComponentName(context,GameFileService::class.java))
        .tag("bd2-catalog-files").version(BuildConfig.VERSION_CODE).processNameSuffix("catalog-access").daemon(false)
    fun status(): AccessStatus {
        return try {
            when {
                !Shizuku.pingBinder() -> {
                    val installed=try{context.packageManager.getPackageInfo(SHIZUKU_PACKAGE,0);true}catch(_:PackageManager.NameNotFoundException){false}
                    AccessStatus(if(installed)AccessStep.START else AccessStep.INSTALL)
                }
                Shizuku.isPreV11() || Shizuku.getVersion()<13 -> AccessStatus(AccessStep.UPDATE)
                Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED -> AccessStatus(AccessStep.AUTHORIZE)
                else -> AccessStatus(AccessStep.READY)
            }
        }catch(_:Exception){AccessStatus(AccessStep.START)}
    }
    internal fun qaService(): IGameFileService {
        check(BuildConfig.DEBUG){"Exclusivo do laboratório"}
        return remote()
    }
    fun requestPermission() {
        requireThat(status().step==AccessStep.AUTHORIZE,"Inicie o Shizuku antes de autorizar")
        Shizuku.requestPermission(5506)
    }
    fun deniedPermanently(): Boolean = try {
        status().step==AccessStep.AUTHORIZE && Shizuku.shouldShowRequestPermissionRationale()
    }catch(_:Exception){false}
    private fun remote(): IGameFileService {
        requireThat(Looper.myLooper()!=Looper.getMainLooper(),"Acesso a arquivos exige worker")
        requireThat(status().step==AccessStep.READY,"O acesso precisa ser reativado no Shizuku. Sua tradução e os backups continuam no aparelho.")
        service?.takeIf { it.asBinder().isBinderAlive }?.let { return it }
        service=null
        val previous=connection
        val latch=CountDownLatch(1)
        val callback=object:ServiceConnection {
            override fun onServiceConnected(name:ComponentName,binder:IBinder){if(connection===this)service=IGameFileService.Stub.asInterface(binder);latch.countDown()}
            override fun onServiceDisconnected(name:ComponentName){if(connection===this)service=null;latch.countDown()}
            override fun onNullBinding(name:ComponentName){latch.countDown()}
        }
        connection=callback
        main.post {
            // A dead userservice must not leave its old client callback registered.
            // Keep a live server reusable; only release() requests its removal.
            previous?.let { try { Shizuku.unbindUserService(args,it,false) }catch(_:Exception){} }
            try { Shizuku.bindUserService(args,callback) }catch(_:Exception){latch.countDown()}
        }
        requireThat(latch.await(20,TimeUnit.SECONDS),"O acesso demorou a responder. Abra o Shizuku e tente novamente.")
        val result=service?:throw java.io.IOException("O Shizuku não iniciou o acesso aos arquivos")
        requireThat(result.serviceUid() in setOf(2000,0),"Identidade do serviço de acesso inesperada")
        return result
    }
    fun files(): GameFiles = object:GameFiles {
        override fun identity()=gameIdentity(context)
        override fun requireClosed()=remote().requireGameClosed()
        override fun availableBytes()=remote().availableBytes()
        override fun sourcePaths()=remote().sourcePaths().map(::sourcePath).toSet()
        override fun fingerprint(path:String):Fingerprint {
            val parts=remote().fingerprint(sourcePath(path)).split(':')
            requireThat(parts.size==2,"Resposta de arquivo inválida")
            val bytes=parts[0].toLong();requireThat(bytes in 1..MAX_FILE,"Tamanho de arquivo inválido")
            return Fingerprint(bytes,hash(parts[1]))
        }
        override fun pull(path:String,target:File) {
            ParcelFileDescriptor.AutoCloseInputStream(remote().openRead(sourcePath(path))).use { input ->
                FileOutputStream(target).use { out ->
                    val buffer=ByteArray(65536);var count=0L
                    while(true){val n=input.read(buffer);if(n<0)break;count+=n;requireThat(count<=MAX_FILE,"Arquivo excessivo");out.write(buffer,0,n)}
                    out.fd.sync()
                }
            }
        }
        override fun replace(path:String,source:File,expected:Fingerprint) {
            ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                remote().replace(targetPath(path),fd,source.length(),sha(source),expected.bytes,expected.hash)
            }
        }
        override fun close()=release()
    }
    fun release() {
        service=null
        connection?.let { callback -> main.post { try { Shizuku.unbindUserService(args,callback,true) }catch(_:Exception){} } }
        connection=null
    }
}
