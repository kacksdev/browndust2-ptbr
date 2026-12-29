package com.kacks.bd2ptbr

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.kacks.bd2ptbr.core.*
import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

data class Asset(val version:String,val url:String,val bytes:Long,val hash:String)
data class ModRelease(val asset:Asset,val minimum:String,val clients:List<Client>)
data class AppRelease(val asset:Asset,val code:Long,val packageName:String,val signer:String)
data class Feed(val mods:List<ModRelease>,val launcher:AppRelease?)
class UpdateClient(private val context:Context,private val progress:(String,Int)->Unit) {
    private fun url(value:String,feed:Boolean=false,redirect:Boolean=false)=DownloadPolicy.validate(value,feed,redirect,BuildConfig.DEBUG)
    private fun connection(value:String,feed:Boolean):HttpURLConnection {
        var current=url(value,feed)
        repeat(6) { n ->
            val c=URL(current.toString()).openConnection() as HttpURLConnection
            c.instanceFollowRedirects=false;c.connectTimeout=20000;c.readTimeout=30000
            c.setRequestProperty("User-Agent","BD2PTBR-Android/${BuildConfig.VERSION_NAME}")
            if(feed)c.setRequestProperty("Cache-Control","no-cache, no-store")
            val status=c.responseCode
            if(status in 300..399) {
                val location=c.getHeaderField("Location");c.disconnect()
                requireThat(!feed && location!=null && n<5,"Redirecionamento recusado")
                val next=current.resolve(location);url(next.toString(),redirect=true);current=next
            } else { if(status !in 200..299){c.disconnect();throw IOException("Canal indisponível (HTTP $status). Instalação preservada.")};return c }
        }
        throw IOException("Redirecionamentos excessivos")
    }
    fun feed(value:String=BuildConfig.ANDROID_FEED):Feed {
        val c=connection(value,true)
        val text=try { requireThat(c.contentLengthLong<=1048576,"Feed excessivo");c.inputStream.use { input->val out=ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=input.read(b);if(n<0)break;requireThat(out.size()+n<=1048576,"Feed excessivo");out.write(b,0,n)};out.toString("UTF-8") } } finally { c.disconnect() }
        val o=JSONObject(text);requireThat(o.integer("schema")==1L && o.getString("platform")=="android","Canal Android inválido")
        val releases=o.getJSONArray("releases");requireThat(releases.length()<=200,"Releases excessivas")
        val mods=(0 until releases.length()).map { i->val r=releases.getJSONObject(i);val clients=r.getJSONArray("clients");requireThat(clients.length() in 1..100,"Clientes inválidos");ModRelease(asset(r,"modVersion"),version(r.text("minimumLauncherVersion")),(0 until clients.length()).map { Client.parse(clients.getJSONObject(it)) }) }
        val launcher=if(o.isNull("launcher"))null else o.optJSONObject("launcher")?.let { r->AppRelease(asset(r,"version"),r.integer("versionCode").also{requireThat(it>0,"versionCode inválido")},r.text("packageName"),hash(r.text("signerSha256"))) }
        return Feed(mods,launcher)
    }
    private fun asset(o:JSONObject,key:String):Asset { val link=o.text("url");url(link);return Asset(version(o.text(key)),link,o.size("bytes",MAX_PACKAGE).also{requireThat(it>0,"Download vazio")},hash(o.text("sha256"))) }
    fun download(asset:Asset):File {
        val cache=File(context.cacheDir,"verified-downloads").apply{mkdirs()};val dest=File(cache,asset.hash)
        if(dest.exists() && dest.length()==asset.bytes && sha(dest)==asset.hash)return dest
        requireThat(cache.usableSpace>asset.bytes+16*1024*1024,"Espaço insuficiente para download")
        val tmp=File(cache,"${asset.hash}.partial-${UUID.randomUUID()}")
        val start=System.nanoTime()
        try {
            val c=connection(asset.url,false)
            try {
                requireThat(c.contentLengthLong == -1L || c.contentLengthLong==asset.bytes,"Tamanho anunciado divergente")
                c.inputStream.use { input->FileOutputStream(tmp).use { out->DownloadPolicy.copy(input,out,asset.bytes,{total->progress("Baixando ${total/1024} / ${asset.bytes/1024} KiB",(100*total/asset.bytes).toInt())},{(System.nanoTime()-start)/1_000_000_000<900});out.fd.sync()} }
            } finally { c.disconnect() }
            requireThat(sha(tmp)==asset.hash,"SHA-256 do download divergente")
            java.nio.file.Files.move(tmp.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            return dest
        } finally { tmp.delete() }
    }
}
object AppUpdate {
    private fun signers(pm:PackageManager,info:android.content.pm.PackageInfo):Set<String> {
        @Suppress("DEPRECATION") val signatures=if(Build.VERSION.SDK_INT>=28)info.signingInfo?.apkContentsSigners else info.signatures
        return signatures.orEmpty().map { hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }
    fun install(context:Context,file:File,release:AppRelease) {
        val pm=context.packageManager
        requireThat(pm.canRequestPackageInstalls(),"Autorize este aplicativo em Instalar apps desconhecidos e tente novamente")
        // Android 9 can omit archive certificates unless collection is requested
        // with both flags. Keep the same installed-signer equality requirement.
        @Suppress("DEPRECATION")
        val flags=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES else PackageManager.GET_SIGNATURES
        @Suppress("DEPRECATION") val installed=pm.getPackageInfo(context.packageName,flags)
        val incoming=pm.getPackageArchiveInfo(file.absolutePath,flags)?:throw IOException("APK inválido")
        @Suppress("DEPRECATION") val code=if(Build.VERSION.SDK_INT>=28)incoming.longVersionCode else incoming.versionCode.toLong()
        requireThat(incoming.versionName==release.asset.version,"Nome da versão APK divergente")
        requireThat(file.length()==release.asset.bytes && sha(file)==release.asset.hash,"APK mudou após download")
        val current=signers(pm,installed);val next=signers(pm,incoming)
        SignatureGuard.validate(context.packageName,incoming.packageName,release.packageName,BuildConfig.VERSION_CODE.toLong(),code,release.code,current,next,release.signer)
        val installer=pm.packageInstaller;val params=PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName);params.setSize(file.length())
        if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val id=installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("launcher.apk",0,file.length()).use { out->file.inputStream().use { it.copyTo(out) };session.fsync(out) }
                val intent=Intent(context,InstallStatusReceiver::class.java).setAction("${context.packageName}.INSTALL_RESULT")
                val flagsPI=PendingIntent.FLAG_UPDATE_CURRENT or (if(Build.VERSION.SDK_INT>=31)PendingIntent.FLAG_MUTABLE else 0)
                val callback=PendingIntent.getBroadcast(context,id,intent,flagsPI)
                atomicText(File(context.noBackupFilesDir,"apk-update.json"),JSONObject().put("sessionId",id).put("version",release.asset.version).put("status","aguardando confirmação do Android").toString())
                session.commit(callback.intentSender)
            }
        } catch(e:Exception) { installer.abandonSession(id);throw e }
    }
    fun permissionIntent(context:Context)=Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${context.packageName}"))
}
class InstallStatusReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val status=intent.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE)
        val text=when(status) { PackageInstaller.STATUS_PENDING_USER_ACTION->"confirmação do Android pendente";PackageInstaller.STATUS_SUCCESS->"APK instalado pelo Android";else->"Atualização não concluída: "+(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?:status.toString()).take(300) }
        atomicText(File(context.noBackupFilesDir,"apk-update-status.txt"),text)
        if(status==PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION") val confirm=intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { context.startActivity(it) }
        }
    }
}
