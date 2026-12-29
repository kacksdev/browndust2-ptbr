package com.kacks.bd2ptbr.core

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

// SYNC v1 and shell v2 framing. Never use AdbInputStream.read() (signed-byte bug).
object AdbWire {
    fun exact(input: InputStream, count: Int): ByteArray {
        requireThat(count in 0..1048576, "Frame ADB excessivo"); val b = ByteArray(count); var pos = 0
        while (pos < count) { val n = input.read(b, pos, count-pos); if (n <= 0) throw EOFException("Frame ADB truncado"); pos += n }; return b
    }
    fun number(bytes: ByteArray) = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int
    fun le(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    fun write(out: OutputStream, bytes: ByteArray) { var off=0; while(off<bytes.size) { val n=minOf(4096, bytes.size-off); out.write(bytes,off,n); out.flush(); off+=n } }
    private fun command(out: OutputStream, id: String, data: ByteArray) { write(out,id.toByteArray(Charsets.US_ASCII)+le(data.size)); write(out,data) }
    fun receive(input: InputStream, out: OutputStream, path: String, target: File) {
        command(out,"RECV",path.toByteArray(Charsets.UTF_8)); var total=0L
        FileOutputStream(target).use { dest ->
            while(true) { val id=String(exact(input,4),Charsets.US_ASCII); val n=number(exact(input,4)); requireThat(n in 0..1048576,"SYNC frame inválido")
                when(id) {
                    "DATA" -> { total+=n; requireThat(total<=MAX_FILE,"Arquivo remoto excessivo"); dest.write(exact(input,n)) }
                    "DONE" -> { requireThat(n==0,"SYNC DONE inválido"); dest.fd.sync(); return }
                    "FAIL" -> throw IOException("ADB recusou leitura: "+String(exact(input,n),Charsets.UTF_8).take(512))
                    else -> throw IOException("SYNC frame inesperado")
                }
            }
        }
    }
    fun send(input: InputStream, out: OutputStream, path: String, source: File) {
        requireThat(source.length()<=MAX_FILE,"Estágio excessivo")
        command(out,"SEND","$path,33188".toByteArray(Charsets.UTF_8))
        source.inputStream().use { src -> val b=ByteArray(4096); while(true) { val n=src.read(b); if(n<0)break; command(out,"DATA",b.copyOf(n)) } }
        write(out,"DONE".toByteArray(Charsets.US_ASCII)+le((System.currentTimeMillis()/1000).toInt()))
        val id=String(exact(input,4),Charsets.US_ASCII); val n=number(exact(input,4)); requireThat(n in 0..65536,"SYNC resposta inválida")
        when(id) { "OKAY" -> requireThat(n==0,"SYNC OKAY inválido"); "FAIL" -> throw IOException("ADB recusou estágio: "+String(exact(input,n),Charsets.UTF_8).take(512)); else -> throw IOException("SYNC não confirmou envio") }
    }
    data class ShellResult(val stdout: String, val stderr: String, val exit: Int)
    fun requireGameStopped(result: ShellResult) {
        requireThat(result.exit == 1 && result.stdout.isBlank() && result.stderr.isBlank(),
            "Jogo fechado não confirmado. Feche o jogo e confira a conexão antes de continuar.")
    }
    fun shell(input: InputStream): ShellResult {
        val stdout=ByteArrayOutputStream(); val stderr=ByteArrayOutputStream()
        while(true) { val id=exact(input,1)[0].toInt() and 255; val n=number(exact(input,4)); requireThat(n in 0..1048576,"Shell frame excessivo"); val data=exact(input,n)
            when(id) {
                1 -> { requireThat(stdout.size()+n<=1048576,"Saída shell excessiva"); stdout.write(data) }
                2 -> { requireThat(stderr.size()+n<=65536,"Erro shell excessivo"); stderr.write(data) }
                3 -> { requireThat(n==1 || n==4,"Exit shell inválido"); return ShellResult(stdout.toString("UTF-8"),stderr.toString("UTF-8"),if(n==1)data[0].toInt() and 255 else number(data)) }
                else -> throw IOException("Shell frame inesperado")
            }
        }
    }
}
