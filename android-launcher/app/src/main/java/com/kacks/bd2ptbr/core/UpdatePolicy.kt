package com.kacks.bd2ptbr.core

import java.net.URI
import java.io.InputStream
import java.io.OutputStream

object DownloadPolicy {
    fun validate(value:String,feed:Boolean=false,redirect:Boolean=false,debug:Boolean=false):URI {
        val u=URI(value)
        if(debug && u.scheme=="http" && (u.host=="127.0.0.1" || u.host=="localhost") && u.userInfo==null && u.fragment==null)return u
        requireThat(u.scheme=="https" && (u.port == -1 || u.port==443) && u.userInfo==null && u.fragment==null,"Somente HTTPS oficial é permitido")
        val trusted=if(feed) u.host=="raw.githubusercontent.com" && u.path=="/kacksdev/browndust2-ptbr/main/updates/android/stable.json" else if(redirect) u.host in setOf("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com") else u.host=="github.com" && u.path.startsWith("/kacksdev/browndust2-ptbr/releases/download/")
        requireThat(trusted,"Endereço fora do canal Android oficial");return u
    }
    fun copy(input:InputStream,out:OutputStream,bytes:Long,progress:(Long)->Unit={},alive:()->Boolean={true}) {
        requireThat(bytes in 1..MAX_PACKAGE,"Tamanho de download inválido");val b=ByteArray(65536);var total=0L
        while(true) { requireThat(alive(),"Download interrompido ou prazo excedido");val n=input.read(b);if(n<0)break;total+=n;requireThat(total<=bytes,"Download excessivo");out.write(b,0,n);progress(total) }
        requireThat(total==bytes,"Download incompleto")
    }
}
object SignatureGuard {
    fun validate(installedPackage:String,incomingPackage:String,advertisedPackage:String,currentCode:Long,incomingCode:Long,advertisedCode:Long,currentSigners:Set<String>,incomingSigners:Set<String>,advertisedSigner:String) {
        requireThat(installedPackage==incomingPackage && installedPackage==advertisedPackage,"APK pertence a outro aplicativo/canal")
        requireThat(incomingCode>currentCode && incomingCode==advertisedCode,"Versão do APK divergente")
        requireThat(currentSigners.size==1 && currentSigners==incomingSigners && incomingSigners.single()==hash(advertisedSigner),"Assinatura incompatível com o launcher instalado")
    }
}
