package com.kacks.bd2ptbr.core

import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Delta {
    private fun read(input: InputStream, size: Int): ByteArray {
        val b = ByteArray(size); var pos = 0
        while (pos < size) { val n = input.read(b, pos, size-pos); if (n <= 0) throw EOFException("Delta truncado"); pos += n }; return b
    }
    private fun long(input: InputStream) = ByteBuffer.wrap(read(input, 8)).order(ByteOrder.LITTLE_ENDIAN).long
    private fun int(input: InputStream) = ByteBuffer.wrap(read(input, 4)).order(ByteOrder.LITTLE_ENDIAN).int
    fun apply(source: File, patch: InputStream, output: File, expectedLength: Long) {
        requireThat(source.canonicalPath != output.canonicalPath, "Delta exige cópia isolada")
        patch.use { stream ->
            requireThat(String(read(stream, 8), Charsets.US_ASCII) == "BD2DP001", "Magic do delta inválido")
            requireThat(long(stream) == source.length(), "Tamanho original divergente")
            val target = long(stream); requireThat(target == expectedLength && target in 0..MAX_FILE, "Tamanho alvo inválido")
            RandomAccessFile(source, "r").use { input -> FileOutputStream(output).use { out ->
                var total = 0L
                while (total < target) {
                    val op = stream.read(); requireThat(op == 0 || op == 1, "Opcode delta inválido")
                    val offset = if (op == 0) long(stream) else 0L
                    val length = int(stream)
                    requireThat(length in 1..1048576 && length.toLong() <= target-total, "Extensão delta inválida")
                    if (op == 0) { requireThat(offset >= 0 && offset <= input.length() && length.toLong() <= input.length()-offset, "Offset delta inválido"); input.seek(offset); val b = ByteArray(length); input.readFully(b); out.write(b) }
                    else out.write(read(stream, length))
                    total += length
                }
                requireThat(stream.read() == -1, "Bytes extras no delta"); out.fd.sync()
            } }
        }
    }
}
