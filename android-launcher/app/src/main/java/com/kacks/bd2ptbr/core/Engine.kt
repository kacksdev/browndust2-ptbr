package com.kacks.bd2ptbr.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.nio.channels.OverlappingFileLockException
import java.util.UUID

data class Fingerprint(val bytes: Long, val hash: String)
interface GameFiles : Closeable {
    fun identity(): Client
    fun requireClosed()
    fun availableBytes(): Long
    fun sourcePaths(): Set<String>
    fun fingerprint(path: String): Fingerprint
    fun pull(path: String, target: File)
    // Implementations must stage in the destination directory and recheck expected before rename.
    fun replace(path: String, source: File, expected: Fingerprint)
}
fun atomicText(file: File, value: String) {
    file.parentFile!!.mkdirs(); val temporary = File(file.parentFile, file.name + ".tmp")
    FileOutputStream(temporary).use { it.write(value.toByteArray(Charsets.UTF_8)); it.fd.sync() }
    java.nio.file.Files.move(temporary.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
}
data class Inspection(val installed: String?, val reference: String?, val translated: Long, val issues: List<String>, val canRestore: Boolean)
class Engine(private val root: File, private val files: GameFiles, private val launcherVersion: String, private val progress: (String, Int) -> Unit = { _, _ -> }, private val checkpoint: (String) -> Unit = {}) {
    private val stateFile = File(root, "state.json")
    private val pending = File(root, "pending.json")
    private val point = File(root, "restore.json")
    private val originals = File(root, "originals")
    private val lock = File(root, "operation.lock")
    init { root.mkdirs(); originals.mkdirs() }
    private fun <T> locked(block: () -> T): T = RandomAccessFile(lock, "rw").use { f ->
        val lease = try { f.channel.tryLock() } catch (_: OverlappingFileLockException) { null }
        requireThat(lease != null, "Outra operação está em andamento")
        lease!!.use { block() }
    }
    private fun state(): JSONObject? = if (stateFile.exists()) JSONObject(stateFile.readText()) else null
    private fun manifest(state: JSONObject) = Manifest.parse(state.getString("manifest"))
    private fun matches(path: String, fp: Fingerprint) = files.fingerprint(path) == fp
    private fun validateIdentity(m: Manifest) {
        requireThat(m.client.matches(files.identity()), "Cliente, assinatura ou ABI mudou; aguarde um pacote Android compatível")
        requireThat(compareVersions(launcherVersion, m.minimum) >= 0, "Atualize o aplicativo antes deste mod")
        requireThat(files.sourcePaths()==m.sources.map{it.path}.toSet(),"Conjunto de bancos oficiais mudou; aguarde um perfil compatível")
    }
    private fun original(s: Source): File = File(originals, s.hash).also { requireThat(it.exists() && it.length() == s.bytes && sha(it) == s.hash, "Backup original ausente ou corrompido: ${s.path}") }
    private fun expected(m: Manifest, path: String): Fingerprint {
        val p = m.patches.singleOrNull { it.path == path }
        if (p != null) return Fingerprint(p.afterBytes, p.afterHash)
        val s = m.sources.single { it.path == path }; return Fingerprint(s.bytes, s.hash)
    }
    private fun validateSources(m: Manifest, installed: Manifest?) {
        m.sources.forEachIndexed { i, s ->
            val prior = installed?.sources?.singleOrNull { it.path == s.path }
            val fp = files.fingerprint(s.path)
            val official = Fingerprint(s.bytes, s.hash)
            val compatiblePrior = installed != null && prior != null && prior.hash == s.hash && prior.bytes == s.bytes
            val priorInstalled = if (compatiblePrior) expected(installed!!, s.path) else null
            requireThat(fp == official || fp == priorInstalled,
                "Fonte desconhecida ou atualização oficial não qualificada: ${s.path}. Preserve os arquivos; um hash diferente não comprova corrupção.")
            if (!File(originals, s.hash).exists()) {
                requireThat(fp == Fingerprint(s.bytes, s.hash), "Original não disponível para backup: ${s.path}")
                val temporary = File(originals, "${s.hash}.tmp")
                files.pull(s.path, temporary)
                requireThat(temporary.length() == s.bytes && sha(temporary) == s.hash, "Backup original divergente")
                java.nio.file.Files.move(temporary.toPath(), File(originals, s.hash).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
            original(s)
            progress("Conferindo arquivos ${i+1}/${m.sources.size}", (15L*(i+1)/m.sources.size).toInt())
        }
    }
    fun inspect(): Inspection = locked {
        recoverInternal()
        inspectInternal()
    }
    fun inspectReadOnly(): Inspection = locked {
        requireThat(!pending.exists(), "Há uma operação interrompida. Feche o jogo e use Recuperar instalação.")
        inspectInternal()
    }
    private fun inspectInternal(): Inspection {
        val old = state()
        if (old == null) return Inspection(null, null, 0, emptyList(), point.exists())
        val m = manifest(old); validateIdentity(m)
        val issues = m.sources.mapIndexedNotNull { i, s ->
            val issue = if (!matches(s.path, expected(m, s.path))) "Arquivo alterado: ${s.path}" else null
            progress("Conferindo instalação ${i+1}/${m.sources.size}", (100L*(i+1)/m.sources.size).toInt())
            issue
        }
        return Inspection(m.modVersion, m.reference, m.patches.sumOf { it.changedEntries }, issues, point.exists())
    }
    fun verify() = locked {
        files.requireClosed(); recoverInternal()
        val m = manifest(state() ?: throw IOException("Tradução não instalada")); validateIdentity(m)
        m.sources.forEachIndexed { i, s -> requireThat(matches(s.path, expected(m, s.path)), "Integridade divergente: ${s.path}"); progress("Verificando ${i+1}/${m.sources.size}", (100L*(i+1)/m.sources.size).toInt()) }
    }
    fun install(bundle: Bundle) = locked {
        files.requireClosed(); recoverInternal()
        val m = bundle.manifest; validateIdentity(m)
        val old = state(); val prior = old?.let { manifest(it) }
        val transition = prior != null && (prior.client != m.client || prior.sources != m.sources)
        val repair = !transition && prior?.modVersion == m.modVersion
        if (prior != null) requireThat(compareVersions(m.modVersion, prior.modVersion) >= 0, "Downgrade bloqueado; use Restaurar")
        requireThat(root.usableSpace > m.sources.sumOf { it.bytes } * 3 + m.patches.sumOf { it.afterBytes } + 16*1024*1024, "Espaço privado insuficiente para backups e estágio")
        requireThat(files.availableBytes() > (m.patches.maxOfOrNull { it.afterBytes } ?: 0) + 16*1024*1024, "Espaço insuficiente na área do jogo")
        validateSources(m, prior)
        val stage = File(root, "prepare-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val changes = linkedMapOf<String, File>()
            m.patches.forEachIndexed { i, p ->
                val output = File(stage, "target-$i")
                Delta.apply(original(m.sources.single { it.path == p.path }), bundle.patch(p), output, p.afterBytes)
                requireThat(sha(output) == p.afterHash, "Resultado delta divergente: ${p.path}")
                changes[p.path] = output
                progress("Preparando tradução ${i+1}/${m.patches.size}", 15+(20L*(i+1)/m.patches.size).toInt())
            }
            prior?.patches?.filter { p -> m.patches.none { it.path == p.path } }?.forEach { p ->
                m.sources.singleOrNull { it.path == p.path }?.let { changes[p.path] = original(it) }
            }
            val newState = JSONObject().put("schema", 1).put("manifest", m.raw).put("installedUtc", System.currentTimeMillis())
            val baseline = m.sources.associate { s ->
                s.path to if (prior != null && prior.sources.any { it.path == s.path && it.hash == s.hash && it.bytes == s.bytes }
                    && matches(s.path, expected(prior, s.path))) expected(prior, s.path) else Fingerprint(s.bytes, s.hash)
            }
            transact(if (transition) "rebase" else if (repair) "repair" else "install", changes, old, newState, m, baseline)
        } finally { stage.deleteRecursively() }
    }
    fun remove() = locked {
        files.requireClosed(); recoverInternal()
        val old = state() ?: throw IOException("Tradução não instalada"); val m = manifest(old); validateIdentity(m)
        // The official client can restore a known original at startup. Removal must
        // work in that mixed state without first reapplying a translation it replaced.
        val baseline = m.sources.associate { s ->
            val current = files.fingerprint(s.path)
            requireThat(current == expected(m, s.path) || current == Fingerprint(s.bytes, s.hash),
                "Arquivo desconhecido; remoção bloqueada para preservá-lo: ${s.path}")
            s.path to current
        }
        transact("remove", m.patches.associate { p -> p.path to original(m.sources.single { it.path == p.path }) }, old, null, m, baseline)
    }
    fun restore() = locked {
        files.requireClosed(); recoverInternal()
        requireThat(point.exists(), "Não há versão anterior preservada")
        val saved = JSONObject(point.readText()); val guard = Manifest.parse(saved.getString("guard")); validateIdentity(guard)
        val old = state()
        val current = old?.let { manifest(it) } ?: guard
        validateIdentity(current)
        val baseline = current.sources.associate { s ->
            val required = if (old != null) expected(current, s.path) else Fingerprint(s.bytes, s.hash)
            requireThat(matches(s.path, required), "Arquivos do jogo mudaram; verifique a compatibilidade antes de restaurar")
            s.path to required
        }
        val entries = saved.getJSONArray("entries"); val changes = linkedMapOf<String, File>()
        for (i in 0 until entries.length()) { val e = entries.getJSONObject(i); val file = backup(saved, e); changes[targetPath(e.getString("path"))] = file }
        val previous = saved.optString("oldState").takeIf { it.isNotEmpty() }?.let { JSONObject(it) }
        transact("restore", changes, old, previous, guard, baseline)
    }
    private fun backup(j: JSONObject, e: JSONObject): File {
        val id = j.getString("id"); requireThat(id.matches(Regex("[0-9a-f-]{36}")), "ID da transação inválido")
        val name = e.getString("backup"); requireThat(name.matches(Regex("before-[0-9]+")), "Backup fora da transação")
        return File(File(root, "transactions/$id"), name).also { requireThat(it.exists() && it.length() == e.getLong("beforeBytes") && sha(it) == hash(e.getString("beforeHash")), "Backup transacional ausente/corrompido") }
    }
    private fun transact(action: String, changes: Map<String, File>, old: JSONObject?, next: JSONObject?, guard: Manifest,
                         baseline: Map<String, Fingerprint>? = null) {
        validateIdentity(guard); files.requireClosed()
        val id = UUID.randomUUID().toString(); val dir = File(root, "transactions/$id").apply { mkdirs() }
        val entries = JSONArray()
        changes.entries.forEachIndexed { i, (path, source) ->
            targetPath(path); requireThat(source.exists(), "Estágio ausente")
            progress("Salvando ponto de restauração ${i+1}/${changes.size}", 35+(10L*i/maxOf(1,changes.size)).toInt())
            val before = File(dir, "before-$i"); files.pull(path, before)
            if (baseline != null) requireThat(Fingerprint(before.length(), sha(before)) == baseline[path],
                "Fonte mudou depois da qualificação: $path")
            val nextFile = File(dir, "after-$i"); source.copyTo(nextFile)
            FileOutputStream(before, true).use { it.fd.sync() }; FileOutputStream(nextFile, true).use { it.fd.sync() }
            entries.put(JSONObject().put("path", path).put("backup", before.name).put("beforeBytes", before.length()).put("beforeHash", sha(before)).put("after", nextFile.name).put("afterBytes", nextFile.length()).put("afterHash", sha(nextFile)))
        }
        val j = JSONObject().put("schema", 1).put("id", id).put("action", action).put("guard", guard.raw).put("status", "prepared").put("oldState", old?.toString() ?: "").put("nextState", next?.toString() ?: "").put("entries", entries)
        atomicText(pending, j.toString()); checkpoint("journal")
        val writingPhase = when(action) {
            "remove" -> "Restaurando originais"
            "restore" -> "Restaurando arquivos"
            else -> "Aplicando tradução"
        }
        try {
            for (i in 0 until entries.length()) {
                files.requireClosed(); validateIdentity(guard)
                val e = entries.getJSONObject(i); val path = targetPath(e.getString("path")); val before = Fingerprint(e.getLong("beforeBytes"), e.getString("beforeHash"))
                requireThat(matches(path, before), "Destino mudou durante a preparação")
                checkpoint("before-$i")
                progress("$writingPhase ${i+1}/${entries.length()}", 45+(50L*i/maxOf(1,entries.length())).toInt())
                files.replace(path, File(dir, e.getString("after")), before)
                requireThat(matches(path, Fingerprint(e.getLong("afterBytes"), e.getString("afterHash"))), "Gravação não confirmada")
                checkpoint("after-$i"); progress("$writingPhase ${i+1}/${entries.length()}", 45+(50L*(i+1)/maxOf(1,entries.length())).toInt())
            }
            // Check untouched banks and the read-only index again before committing.
            validateIdentity(guard)
            val finalManifest=next?.let { manifest(it) }
            guard.sources.forEach { s ->
                val exp=if(finalManifest!=null)expected(finalManifest,s.path) else Fingerprint(s.bytes,s.hash)
                requireThat(matches(s.path,exp),"Verificação final divergente: ${s.path}")
            }
            writeState(next?.toString() ?: ""); checkpoint("state")
            j.put("status", "committed"); atomicText(pending, j.toString()); checkpoint("committed")
            finish(j); progress("Operação concluída e verificada", 100)
        } catch (error: Exception) {
            if (j.getString("status") == "committed") {
                throw IOException("Arquivos aplicados; finalização pendente. Reabra o launcher com o jogo fechado para concluir, preservando os backups.", error)
            }
            try { rollback(j) } catch (recovery: Exception) { throw IOException("Falha: ${error.message}. Recuperação pendente: ${recovery.message}. Preserve os backups.", error) }
            throw IOException("${error.message}. Estado anterior restaurado.", error)
        }
    }
    private fun writeState(text: String) { if (text.isEmpty()) { if (stateFile.exists()) requireThat(stateFile.delete(), "Não foi possível remover estado") } else atomicText(stateFile, text) }
    private fun finish(j: JSONObject) {
        when(j.getString("action")) {
            "install", "restore" -> atomicText(point, j.toString())
            "remove", "rebase" -> if (point.exists()) requireThat(point.delete(), "Não foi possível invalidar ponto de outro cliente/perfil")
        }
        requireThat(pending.delete() || !pending.exists(), "Journal pendente não removido")
    }
    private fun rollback(j: JSONObject) {
        files.requireClosed(); validateIdentity(Manifest.parse(j.getString("guard")))
        val entries = j.getJSONArray("entries")
        // Validate every backup and current file before the first restoration write.
        for (i in 0 until entries.length()) {
            val e = entries.getJSONObject(i); backup(j, e)
            val fp = files.fingerprint(targetPath(e.getString("path")))
            requireThat(fp == Fingerprint(e.getLong("beforeBytes"), e.getString("beforeHash")) || fp == Fingerprint(e.getLong("afterBytes"), e.getString("afterHash")), "Arquivo externo alterado; recuperação manual necessária")
        }
        for (i in entries.length()-1 downTo 0) {
            val e = entries.getJSONObject(i); val path = targetPath(e.getString("path")); val b = backup(j, e); val before = Fingerprint(b.length(), sha(b)); val current = files.fingerprint(path)
            if (current != before) files.replace(path, b, current)
            requireThat(matches(path, before), "Restauração não confirmada")
        }
        writeState(j.getString("oldState")); requireThat(pending.delete() || !pending.exists(), "Journal não removido")
    }
    private fun recoverInternal() {
        if (!pending.exists()) return
        val j = JSONObject(pending.readText()); requireThat(j.getInt("schema") == 1, "Journal inválido")
        validateIdentity(Manifest.parse(j.getString("guard")))
        if (j.getString("status") == "committed") finish(j) else { progress("Recuperando operação interrompida", 0); rollback(j) }
    }
}
