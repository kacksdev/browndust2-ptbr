package com.kacks.bd2ptbr.core

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** A signed QA APK may carry one fixed, hash-bound data package, never executable code. */
object BundledPayload {
    const val ASSET = "qa-mod.zip"
    /** Availability metadata from the signed QA APK; not approval to install it. */
    fun readManifest(open:()->InputStream):Manifest = ZipInputStream(open()).use { zip ->
        val entry=zip.nextEntry
        requireThat(entry!=null && !entry.isDirectory && entry.name=="manifest.json", "Manifesto deve ser a primeira entrada do pacote incluído")
        requireThat(entry.size<=2L*1024*1024, "Manifesto incluído excessivo")
        val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true){val count=zip.read(buffer);if(count<0)break;requireThat(out.size()+count<=2*1024*1024,"Manifesto incluído excessivo");out.write(buffer,0,count)}
        Manifest.parse(out.toString("UTF-8"))
    }
    fun materialize(directory:File, expectedHash:String, bytes:Long, open:()->InputStream,
                    progress:(Long)->Unit={}):File {
        val identity=hash(expectedHash)
        requireThat(bytes in 1..MAX_PACKAGE,"Tamanho do pacote incluído inválido")
        requireThat(directory.isDirectory || directory.mkdirs(),"Cache do pacote indisponível")
        val target=File(directory,"$identity.zip")
        if(target.isFile && target.length()==bytes && sha(target)==identity)return target
        requireThat(directory.usableSpace>bytes+16*1024*1024,"Espaço insuficiente para preparar o pacote incluído")
        val temporary=File(directory,"$identity.tmp")
        try {
            open().use { input -> FileOutputStream(temporary).use { output ->
                DownloadPolicy.copy(input,output,bytes,progress);output.fd.sync()
            } }
            requireThat(sha(temporary)==identity,"Pacote incluído divergente; preserve o jogo e obtenha novamente o APK de teste")
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return target
        } finally { if(temporary.exists())temporary.delete() }
    }
}
