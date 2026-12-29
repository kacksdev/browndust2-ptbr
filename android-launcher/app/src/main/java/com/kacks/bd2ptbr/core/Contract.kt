package com.kacks.bd2ptbr.core

import org.json.JSONObject
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipFile

const val GAME_PACKAGE = "com.neowizgames.game.browndust2"
const val INTEGRATION_PROFILE = "android-sqlite-copy-v1"
const val FILELIST = "Data/t/.gamedata_filelist"
// SHA-1 of Cache_v1 and ClientLocal_v1, identified in the original IL2CPP
// metadata. These mutable client files are never catalog sources or targets.
val LOCAL_DATA_PATHS = setOf("Data/4F3628C1A2A86F016A4DA3EC8765C7747EA60164", "Data/51271C0F61B36FFC0A7A6A705F163C47FDACD594")
fun isCatalogPath(path:String) = (path == FILELIST || path.matches(Regex("Data/(t/)?[A-Fa-f0-9]{40}"))) && LOCAL_DATA_PATHS.none { it.equals(path,ignoreCase=true) }
const val MAX_PACKAGE = 512L * 1024 * 1024
const val MAX_FILE = 256L * 1024 * 1024
fun requireThat(value: Boolean, message: String) { if (!value) throw IOException(message) }
fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }
fun digest(input: InputStream): String = input.use { stream ->
    val md = MessageDigest.getInstance("SHA-256"); val buffer = ByteArray(65536)
    while (true) { val n = stream.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }; hex(md.digest())
}
fun sha(file: File) = digest(file.inputStream())
fun boundedDigest(input: InputStream, expected: Long): String = input.use { stream ->
    val md=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var count=0L
    while(true){val n=stream.read(buffer);if(n<0)break;count+=n;requireThat(count<=expected,"Entrada ZIP maior que declarada");md.update(buffer,0,n)}
    requireThat(count==expected,"Entrada ZIP truncada");hex(md.digest())
}
fun hash(value: String): String { requireThat(value.matches(Regex("[a-fA-F0-9]{64}")), "SHA-256 inválido"); return value.lowercase() }
fun targetPath(path: String): String { requireThat(path.matches(Regex("Data/(t/)?[A-F0-9]{40}")) && isCatalogPath(path), "Destino fora dos bancos autorizados: $path"); return path }
fun sourcePath(path: String): String = if (path == FILELIST) path else targetPath(path)
fun patchPath(path: String): String { requireThat(path.matches(Regex("patches/[a-fA-F0-9]{64}\\.bd2patch")), "Caminho delta inválido"); return path }
fun version(value: String): String { requireThat(value.matches(Regex("[0-9]+(\\.[0-9]+){1,3}([-+][a-zA-Z0-9.-]+)?")), "Versão inválida"); return value }
fun compareVersions(a: String, b: String): Int {
    val x = version(a).substringBefore('-').substringBefore('+').split('.').map { it.toLong() }
    val y = version(b).substringBefore('-').substringBefore('+').split('.').map { it.toLong() }
    for (i in 0 until maxOf(x.size, y.size)) { val c = (x.getOrNull(i) ?: 0).compareTo(y.getOrNull(i) ?: 0); if (c != 0) return c }; return 0
}
fun JSONObject.text(name: String) = getString(name).also { requireThat(it.length <= 4096, "Campo excessivo: $name") }
fun JSONObject.integer(name:String):Long { val n=get(name);requireThat(n is Int || n is Long,"Inteiro JSON obrigatório: $name");return (n as Number).toLong() }
fun JSONObject.size(name: String, limit: Long = MAX_FILE) = integer(name).also { requireThat(it in 1..limit, "Tamanho inválido: $name") }
data class Client(val versionName: String, val versionCode: Long, val signer: String, val abi: String, val backend: String, val profile: String) {
    fun matches(actual: Client) = versionName == actual.versionName && versionCode == actual.versionCode && signer == actual.signer && abi == actual.abi && backend == actual.backend
    fun json() = JSONObject().put("versionName", versionName).put("versionCode", versionCode).put("signerSha256", signer).put("abi", abi).put("backend", backend).put("integrationProfile", profile)
    companion object { fun parse(o: JSONObject) = Client(o.text("versionName"), o.integer("versionCode").also { requireThat(it > 0, "versionCode inválido") }, hash(o.text("signerSha256")), o.text("abi").also { requireThat(it == "arm64-v8a", "ABI não suportada") }, o.text("backend").also { requireThat(it == "il2cpp", "Backend não suportado") }, o.text("integrationProfile").also { requireThat(it == INTEGRATION_PROFILE, "Perfil de integração não suportado") }) }
}
data class Source(val path: String, val bytes: Long, val hash: String)
data class Patch(val path: String, val beforeBytes: Long, val beforeHash: String, val afterBytes: Long, val afterHash: String, val patchPath: String, val patchBytes: Long, val patchHash: String, val changedEntries: Long)
data class Manifest(val raw: String, val modVersion: String, val minimum: String, val reference: String, val client: Client, val sources: List<Source>, val patches: List<Patch>) {
    companion object { fun parse(raw: String): Manifest {
        requireThat(raw.toByteArray().size <= 2 * 1024 * 1024, "Manifesto excessivo")
        val o = JSONObject(raw)
        requireThat(o.integer("schema") == 1L && o.text("platform") == "android" && o.text("packageName") == GAME_PACKAGE, "Contrato Android inválido")
        val sources = o.getJSONArray("sourceFiles").let { arr -> requireThat(arr.length() in 1..5000, "Fontes inválidas"); (0 until arr.length()).map { val s = arr.getJSONObject(it); Source(sourcePath(s.text("path")), s.size("bytes"), hash(s.text("sha256"))) } }
        val patches = o.getJSONArray("patches").let { arr -> requireThat(arr.length() in 1..5000, "Deltas inválidos"); (0 until arr.length()).map { val p = arr.getJSONObject(it); Patch(targetPath(p.text("path")), p.size("beforeBytes"), hash(p.text("beforeSha256")), p.size("afterBytes"), hash(p.text("afterSha256")), patchPath(p.text("patchPath")), p.size("patchBytes", MAX_PACKAGE), hash(p.text("patchSha256")), p.integer("changedEntries").also { n -> requireThat(n > 0, "Contagem inválida") }) } }
        requireThat(sources.map { it.path.lowercase() }.distinct().size == sources.size && patches.map { it.path.lowercase() }.distinct().size == patches.size, "Caminhos duplicados")
        requireThat(sources.any { it.path == FILELIST }, "Índice de bancos obrigatório ausente")
        requireThat(sources.sumOf { it.bytes } <= 1024L * 1024 * 1024 && patches.sumOf { it.afterBytes } <= 1024L * 1024 * 1024, "Bancos excessivos")
        patches.forEach { p -> val s = sources.singleOrNull { it.path == p.path }; requireThat(s != null && s.hash == p.beforeHash && s.bytes == p.beforeBytes, "Delta não corresponde à fonte") }
        return Manifest(raw, version(o.text("modVersion")), version(o.text("minimumLauncherVersion")), o.text("catalogReferenceVersion"), Client.parse(o), sources, patches)
    } }
}
class Bundle(val file: File, val manifest: Manifest) : Closeable {
    private val zip = ZipFile(file)
    init {
      try {
        val entries = zip.entries().toList()
        requireThat(entries.size == manifest.patches.map { it.patchPath }.distinct().size + 1, "ZIP contém entradas extras ou diretórios")
        requireThat(entries.map { it.name.lowercase() }.distinct().size == entries.size, "ZIP duplicado")
        val allowed = manifest.patches.map { it.patchPath }.toSet() + "manifest.json"
        requireThat(entries.all { !it.isDirectory && it.name in allowed }, "ZIP contém caminho não declarado")
        manifest.patches.forEach { p -> val e = zip.getEntry(p.patchPath) ?: throw IOException("Delta ausente"); requireThat(e.size == p.patchBytes && e.size <= MAX_PACKAGE, "Tamanho do delta divergente"); requireThat(boundedDigest(zip.getInputStream(e),p.patchBytes) == p.patchHash, "Hash do delta divergente") }
      } catch(e:Exception){zip.close();throw e}
    }
    fun patch(p: Patch) = zip.getInputStream(zip.getEntry(p.patchPath))
    override fun close() = zip.close()
    companion object { fun open(file: File): Bundle {
        requireThat(file.length() in 1..MAX_PACKAGE, "Pacote excede limite")
        val manifest = ZipFile(file).use { z -> val e = z.getEntry("manifest.json") ?: throw IOException("Manifesto ausente"); requireThat(e.size in 1..2L*1024*1024, "Manifesto excessivo");z.getInputStream(e).use { input->val out=ByteArrayOutputStream();DownloadPolicy.copy(input,out,e.size);out.toString("UTF-8") } }
        return Bundle(file, Manifest.parse(manifest))
    } }
}
