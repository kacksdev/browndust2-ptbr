package com.kacks.bd2ptbr.core

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Shared contract for ordinary storage and the scoped Shizuku service. */
class CatalogFileStore(directory: File, private val stopped: () -> Unit) {
    private val root = directory.canonicalFile
    fun file(path: String): File {
        sourcePath(path)
        requireThat(root.canonicalPath == root.absolutePath, "A pasta do jogo mudou")
        val file = File(root, path)
        requireThat(file.canonicalPath == file.absolutePath, "Link simbólico recusado")
        return file
    }
    fun availableBytes() = root.usableSpace
    fun sourcePaths(): Set<String> = listOf("Data", "Data/t").flatMap { relative ->
        val directory = File(root, relative)
        requireThat(directory.canonicalPath == directory.absolutePath && directory.isDirectory, "Diretório oficial ausente")
        (directory.listFiles() ?: throw java.io.IOException("Bancos não puderam ser enumerados"))
            .filter { it.isFile }.map { "$relative/${it.name}" }
    }.filter(::isCatalogPath).toSet()
    fun fingerprint(path: String): Fingerprint {
        val file = file(path)
        requireThat(file.isFile && file.length() in 1..MAX_FILE, "Arquivo oficial ausente ou tamanho inválido: $path")
        return Fingerprint(file.length(), sha(file))
    }
    fun replace(path: String, input: InputStream, bytes: Long, sha256: String, expected: Fingerprint) {
        targetPath(path); hash(sha256); hash(expected.hash)
        requireThat(bytes in 1..MAX_FILE && expected.bytes in 1..MAX_FILE, "Tamanho de arquivo inválido")
        stopped()
        val destination = file(path)
        val temporary = File(destination.parentFile, ".bd2ptbr-${UUID.randomUUID()}.tmp")
        try {
            requireThat(temporary.createNewFile(), "Não foi possível criar o estágio")
            FileOutputStream(temporary).use { out ->
                val buffer = ByteArray(65536); var count = 0L
                while (true) {
                    val n = input.read(buffer); if (n < 0) break
                    count += n; requireThat(count <= bytes, "Estágio maior que declarado")
                    out.write(buffer, 0, n)
                }
                requireThat(count == bytes, "Estágio incompleto"); out.fd.sync()
            }
            requireThat(sha(temporary) == sha256, "Estágio divergente")
            stopped()
            requireThat(fingerprint(path) == expected, "Destino mudou antes da substituição")
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            requireThat(fingerprint(path) == Fingerprint(bytes, sha256), "Substituição não confirmada")
        } finally { if (temporary.exists()) temporary.delete() }
    }
}
