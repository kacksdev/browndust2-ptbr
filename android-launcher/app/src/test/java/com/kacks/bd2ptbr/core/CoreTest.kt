package com.kacks.bd2ptbr.core

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CoreTest {
    private fun temp()=Files.createTempDirectory("bd2-android-test-").toFile()
    private fun safeDelete(root:File) {
        val resolved=root.canonicalFile
        check(resolved.parentFile==File(System.getProperty("java.io.tmpdir")).canonicalFile && resolved.name.startsWith("bd2-android-test-"))
        resolved.deleteRecursively()
    }
    private fun h(b:ByteArray)=hex(MessageDigest.getInstance("SHA-256").digest(b))
    private fun long(n:Long)=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(n).array()
    private fun int(n:Int)=AdbWire.le(n)
    private fun delta(source:ByteArray,target:ByteArray)="BD2DP001".toByteArray()+long(source.size.toLong())+long(target.size.toLong())+byteArrayOf(1)+int(target.size)+target
    private fun reject(block:()->Unit) { try{block();fail("Operação insegura aceita")}catch(_:IOException){}catch(_:org.json.JSONException){} }
    @Test fun independentPythonVectors() {
        val o=JSONObject(javaClass.getResourceAsStream("/delta-conformance-vectors.json")!!.bufferedReader().readText());val cases=o.getJSONArray("cases");val root=temp()
        try { for(i in 0 until cases.length()) {
            val c=cases.getJSONObject(i);val source=File(root,"source").apply{writeBytes(Base64.getDecoder().decode(c.getString("sourceBase64")))}
            val patch=Base64.getDecoder().decode(c.getString("patchBase64"));val output=File(root,"out")
            val target=if(c.has("targetBase64"))Base64.getDecoder().decode(c.getString("targetBase64")) else byteArrayOf()
            if(c.getBoolean("valid")) { Delta.apply(source,patch.inputStream(),output,target.size.toLong());assertArrayEquals(c.getString("name"),target,output.readBytes()) }
            else reject { Delta.apply(source,patch.inputStream(),output,if(patch.size>=24)ByteBuffer.wrap(patch,16,8).order(ByteOrder.LITTLE_ENDIAN).long else 4) }
        } } finally { safeDelete(root) }
    }
    @Test fun deltaEveryTruncationAndBounds() {
        val root=temp();try {
            val s=File(root,"s").apply{writeText("original")};val patch=delta(s.readBytes(),"tradução".toByteArray())
            for(n in 0 until patch.size)reject { Delta.apply(s,patch.copyOf(n).inputStream(),File(root,"o"),"tradução".toByteArray().size.toLong()) }
            reject { Delta.apply(s,(patch+byteArrayOf(1)).inputStream(),File(root,"o"),"tradução".toByteArray().size.toLong()) }
            for(offset in listOf(-1L,8L,Long.MAX_VALUE))reject { Delta.apply(s,("BD2DP001".toByteArray()+long(8)+long(1)+byteArrayOf(0)+long(offset)+int(1)).inputStream(),File(root,"o"),1) }
            reject { Delta.apply(s,("BD2DP001".toByteArray()+long(8)+long(1)+byteArrayOf(1)+int(1048577)).inputStream(),File(root,"o"),1) }
        } finally{safeDelete(root)}
    }
    @Test fun pathAllowlist() {
        listOf("../x","/Data/"+"A".repeat(40),"Data/../"+"A".repeat(40),"Data/t/.gamedata_filelist","Data\\"+"A".repeat(40),"Data/"+"A".repeat(40)+";id").forEach{reject{targetPath(it)}}
        assertEquals(FILELIST,sourcePath(FILELIST));reject{targetPath("Data/t/"+"a".repeat(40))}
        assertEquals("Data/t/"+"A".repeat(40),targetPath("Data/t/"+"A".repeat(40)))
    }
    @Test fun generatedLocalDataIsNeverReadOrPatchedAsCatalog() {
        for(p in LOCAL_DATA_PATHS){assertFalse(isCatalogPath(p));reject{sourcePath(p)};reject{targetPath(p)}}
        assertTrue(isCatalogPath(FILELIST))
        // Unknown resource additions still enter the inventory and invalidate the profile.
        assertTrue(isCatalogPath("Data/"+"C".repeat(40)))
        assertTrue(isCatalogPath("Data/t/"+"D".repeat(40)))
    }
    private class FakeFiles(val root:File):GameFiles {
        var running=false;var client=Client("2.41.12",241012,"a".repeat(64),"arm64-v8a","il2cpp",INTEGRATION_PROFILE)
        var beforePull:((String)->Unit)?=null
        override fun identity()=client
        override fun requireClosed(){requireThat(!running,"Jogo aberto")}
        override fun availableBytes()=Long.MAX_VALUE
        override fun sourcePaths()=root.walkTopDown().filter{it.isFile}.map{it.relativeTo(root).invariantSeparatorsPath}.toSet()
        override fun fingerprint(path:String):Fingerprint {val f=File(root,sourcePath(path));return Fingerprint(f.length(),sha(f))}
        override fun pull(path:String,target:File){beforePull?.invoke(path);File(root,sourcePath(path)).copyTo(target,true)}
        override fun replace(path:String,source:File,expected:Fingerprint){targetPath(path);requireThat(fingerprint(path)==expected,"Alterado");source.copyTo(File(root,path),true)}
        override fun close(){}
    }
    private inner class Fixture:Closeable {
        val root=temp();val game=File(root,"game").apply{mkdirs()};val state=File(root,"state");val files=FakeFiles(game)
        val paths=listOf("Data/"+"A".repeat(40),"Data/t/"+"B".repeat(40))
        val originals=paths.associateWith{"source-$it".toByteArray()}.toMutableMap()
        init { originals.forEach{(p,b)->File(game,p).apply{parentFile.mkdirs();writeBytes(b)}};File(game,FILELIST).writeText("preserve-index\n") }
        fun packageFile(mod:String,targetPrefix:String,mutate:((JSONObject)->Unit)?=null,extra:String?=null):File {
            val patches=JSONArray();val sources=JSONArray();val content=linkedMapOf<String,ByteArray>()
            (paths+FILELIST).forEach { p->val b=originals[p]?:File(game,p).readBytes();sources.put(JSONObject().put("path",p).put("bytes",b.size).put("sha256",h(b))) }
            paths.forEach { p->val b=originals[p]!!;val after="$targetPrefix-$p".toByteArray();val patch=delta(b,after);val patchName="patches/${h(patch)}.bd2patch";content[patchName]=patch
                patches.put(JSONObject().put("path",p).put("beforeBytes",b.size).put("beforeSha256",h(b)).put("afterBytes",after.size).put("afterSha256",h(after)).put("patchPath",patchName).put("patchBytes",patch.size).put("patchSha256",h(patch)).put("changedEntries",1)) }
            val m=files.client.json().put("schema",1).put("platform","android").put("packageName",GAME_PACKAGE).put("modVersion",mod).put("minimumLauncherVersion","0.1.0").put("catalogReferenceVersion","0.4.0").put("sourceFiles",sources).put("patches",patches)
            mutate?.invoke(m);val zip=File(root,"package-${java.util.UUID.randomUUID()}.zip")
            ZipOutputStream(zip.outputStream()).use { z-> content["manifest.json"]=m.toString().toByteArray();if(extra!=null)content[extra]=byteArrayOf(1);content.forEach{(name,b)->z.putNextEntry(ZipEntry(name));z.write(b);z.closeEntry()} }
            return zip
        }
        fun engine(fault:(String)->Unit={})=Engine(state,files,"0.1.0",checkpoint=fault)
        fun install(version:String,prefix:String)=Bundle.open(packageFile(version,prefix)).use{engine().install(it)}
        override fun close(){safeDelete(root)}
    }
    @Test fun fullLifecycleAndRepairKeepsGoodPoint() { Fixture().use{f->
        val index=File(f.game,FILELIST).readBytes()
        f.install("0.1.0","primeira");f.engine().verify();assertEquals("0.1.0",f.engine().inspect().installed)
        f.install("0.2.0","segunda");File(f.game,f.paths[0]).writeBytes(f.originals.getValue(f.paths[0]))
        reject{f.engine().verify()};f.install("0.2.0","segunda");f.engine().verify()
        f.engine().restore();assertEquals("0.1.0",f.engine().inspect().installed);assertTrue(File(f.game,f.paths[0]).readText().startsWith("primeira"))
        f.engine().remove();assertNull(f.engine().inspect().installed);f.originals.forEach{(p,b)->assertArrayEquals(b,File(f.game,p).readBytes())};assertArrayEquals(index,File(f.game,FILELIST).readBytes())
    } }
    @Test fun firstInstallRestorationCanSafelyToggleOriginalsAndTranslation() { Fixture().use { f ->
        f.install("0.1.0","translated")
        f.engine().restore()
        assertNull(f.engine().inspect().installed)
        f.originals.forEach { (p,b)->assertArrayEquals(b,File(f.game,p).readBytes()) }
        f.engine().restore()
        assertEquals("0.1.0",f.engine().inspect().installed)
        f.engine().verify()
        f.engine().restore()
        assertNull(f.engine().inspect().installed)
        f.originals.forEach { (p,b)->assertArrayEquals(b,File(f.game,p).readBytes()) }
    } }
    @Test fun restorationPreservesUnknownChangesWithOrWithoutInstalledState() {
        for(installed in listOf(false,true))for(duringPreparation in listOf(false,true))Fixture().use { f ->
            f.install("0.1.0","translated")
            if(!installed)f.engine().restore()
            val stateFile=File(f.state,"state.json")
            val previousState=stateFile.takeIf { it.exists() }?.readText()
            val point=File(f.state,"restore.json").readBytes()
            val p=f.paths[0];val unknown="unqualified official update".toByteArray()
            val untouched=File(f.game,f.paths[1]).readBytes()
            if(duringPreparation)f.files.beforePull={ path->
                if(path==p){f.files.beforePull=null;File(f.game,p).writeBytes(unknown)}
            } else File(f.game,p).writeBytes(unknown)
            reject { f.engine().restore() }
            assertArrayEquals(unknown,File(f.game,p).readBytes())
            assertArrayEquals(untouched,File(f.game,f.paths[1]).readBytes())
            assertEquals(previousState,stateFile.takeIf { it.exists() }?.readText())
            assertArrayEquals(point,File(f.state,"restore.json").readBytes())
            assertFalse(File(f.state,"pending.json").exists())
        }
    }
    @Test fun unknownOfficialHotfixIsNeverOverwrittenAsRepair() { Fixture().use { f ->
        f.install("0.1.0","one")
        val changed=File(f.game,f.paths[0]);changed.writeText("unknown official hotfix or corruption")
        val before=changed.readBytes()
        reject { f.install("0.1.0","one") }
        assertArrayEquals(before,changed.readBytes());assertFalse(File(f.state,"pending.json").exists())
    } }
    @Test fun removalAcceptsOnlyKnownOriginalsRestoredByOfficialClient() { Fixture().use { f ->
        f.install("0.1.0","translated")
        File(f.game,f.paths[0]).writeBytes(f.originals.getValue(f.paths[0]))
        assertEquals(1,f.engine().inspect().issues.size)
        f.engine().remove()
        assertNull(f.engine().inspect().installed)
        f.originals.forEach { (p,b)->assertArrayEquals(b,File(f.game,p).readBytes()) }
        assertFalse(File(f.state,"pending.json").exists())
    } }
    @Test fun removalPreservesUnknownChangesBeforeAndDuringPreparation() {
        for(duringPreparation in listOf(false,true))Fixture().use { f ->
            f.install("0.1.0","translated")
            val p=f.paths[0];val unknown="unqualified official update".toByteArray()
            val untouched=File(f.game,f.paths[1]).readBytes()
            if(duringPreparation)f.files.beforePull={ path->
                if(path==p){f.files.beforePull=null;File(f.game,p).writeBytes(unknown)}
            } else File(f.game,p).writeBytes(unknown)
            reject { f.engine().remove() }
            assertArrayEquals(unknown,File(f.game,p).readBytes())
            assertArrayEquals(untouched,File(f.game,f.paths[1]).readBytes())
            assertTrue(File(f.state,"state.json").exists())
            assertFalse(File(f.state,"pending.json").exists())
        }
    }
    @Test fun qualifiedNewClientCanUpdateWithoutRestoringOldClientData() { Fixture().use { f ->
        f.install("0.1.0","old")
        f.files.client=f.files.client.copy(versionName="2.41.13",versionCode=241013)
        // The official updater replaces only a changed bank; an unchanged bank still has the old translation.
        val path=f.paths[0];val fresh="new official source".toByteArray()
        f.originals[path]=fresh;File(f.game,path).writeBytes(fresh)
        f.install("0.2.0","new");f.engine().verify()
        assertEquals("0.2.0",f.engine().inspect().installed)
        assertFalse(f.engine().inspect().canRestore)
        f.engine().remove();f.originals.forEach{(p,b)->assertArrayEquals(b,File(f.game,p).readBytes())}
    } }
    @Test fun committedCleanupFailureDoesNotRollbackCommittedFiles() { Fixture().use { f ->
        f.install("0.1.0","old")
        try {
            Bundle.open(f.packageFile("0.2.0","next")).use { b->
                f.engine{if(it=="committed")throw IOException("finalization interrupted")}.install(b)
            };fail("Fault was not injected")
        } catch(_:IOException) {}
        assertTrue(File(f.state,"pending.json").exists())
        assertEquals("0.2.0",f.engine().inspect().installed);f.engine().verify()
        assertFalse(File(f.state,"pending.json").exists())
    } }
    private class Death:Error()
    @Test fun readOnlyInspectionCannotRecoverOrRewriteAnInterruptedInstall() { Fixture().use { f ->
        f.install("0.1.0","good")
        try {
            Bundle.open(f.packageFile("0.2.0","next")).use { b ->
                f.engine { if(it=="after-0")throw Death() }.install(b)
            }
            fail("Fault not injected")
        } catch (_:Death) {}
        val pending=File(f.state,"pending.json").readBytes()
        val before=f.paths.associateWith { File(f.game,it).readBytes() }
        reject { f.engine().inspectReadOnly() }
        assertArrayEquals(pending,File(f.state,"pending.json").readBytes())
        before.forEach { (p,b)->assertArrayEquals(b,File(f.game,p).readBytes()) }
        assertEquals("0.1.0",f.engine().inspect().installed)
        f.engine().verify()
    } }
    @Test fun processDeathAtEveryMaterialPhase() {
        for(phase in listOf("journal","before-0","after-0","before-1","after-1","state","committed"))Fixture().use{f->
            f.install("0.1.0","good")
            try{Bundle.open(f.packageFile("0.2.0","next")).use { b->f.engine{if(it==phase)throw Death()}.install(b) };fail("Falha não injetada")}catch(_:Death){}
            val recovered=f.engine().inspect();val expected=if(phase=="committed")"0.2.0" else "0.1.0"
            assertEquals(phase,expected,recovered.installed);f.engine().verify();assertFalse(File(f.state,"pending.json").exists())
        }
    }
    @Test fun unknownSourcesWrongClientAndDowngradeRejected() { Fixture().use{f->
        File(f.game,f.paths[0]).appendText("official-update");reject{f.install("0.1.0","x")};assertNull(f.engine().inspect().installed)
    };Fixture().use{f->
        f.install("0.2.0","good");reject{f.install("0.1.0","old")};f.engine().verify()
        f.files.client=f.files.client.copy(versionCode=999);reject{f.engine().restore()}
    } }
    @Test fun corruptedBackupsDoNotOverwriteCurrent() { Fixture().use{f->
        f.install("0.1.0","one");f.install("0.2.0","two")
        val point=JSONObject(File(f.state,"restore.json").readText());val before=File(f.state,"transactions/${point.getString("id")}/before-0");before.writeText("corrupt")
        reject{f.engine().restore()};f.engine().verify();assertTrue(File(f.game,f.paths[0]).readText().startsWith("two"))
    } }
    @Test fun runningGameAndWriterLock() { Fixture().use{f->
        f.files.running=true;reject{f.install("0.1.0","x")};f.files.running=false
        f.state.mkdirs();RandomAccessFile(File(f.state,"operation.lock"),"rw").use{r->r.channel.lock().use{reject{f.install("0.1.0","x")}}}
        assertNull(f.engine().inspect().installed)
    } }
    @Test fun zipAndManifestStrict() { Fixture().use{f->
        reject{Bundle.open(f.packageFile("0.1.0","x",extra="../outside"))}
        reject{Bundle.open(f.packageFile("0.1.0","x",mutate={m->m.getJSONArray("patches").getJSONObject(0).put("path",FILELIST)}))}
        reject{Bundle.open(f.packageFile("0.1.0","x",mutate={m->m.getJSONArray("patches").getJSONObject(0).put("afterSha256","f".repeat(64))})).use{f.engine().install(it)}}
        reject{Bundle.open(f.packageFile("0.1.0","x",mutate={m->m.getJSONArray("patches").getJSONObject(0).put("patchSha256","f".repeat(64))}))}
        assertFalse(File(f.state,"pending.json").exists())
    } }
    @Test fun adbSyncAndShellFrames() {
        val root=temp();try {
            val file=File(root,"out");val response="DATA".toByteArray()+int(3)+byteArrayOf(-1,0,-128)+"DONE".toByteArray()+int(0)
            AdbWire.receive(response.inputStream(),ByteArrayOutputStream(),"/fixed",file);assertArrayEquals(byteArrayOf(-1,0,-128),file.readBytes())
            val large=File(root,"in").apply{writeBytes(ByteArray(18000){it.toByte()})};val writes=object:ByteArrayOutputStream(){override fun write(b:ByteArray,off:Int,len:Int){assertTrue(len<=4096);super.write(b,off,len)}}
            AdbWire.send(("OKAY".toByteArray()+int(0)).inputStream(),writes,"/fixed",large)
            reject{AdbWire.receive(("DATA".toByteArray()+int(3)+byteArrayOf(1)).inputStream(),ByteArrayOutputStream(),"/fixed",file)}
            val shell=byteArrayOf(1)+int(2)+"ok".toByteArray()+byteArrayOf(2)+int(3)+"err".toByteArray()+byteArrayOf(3)+int(1)+byteArrayOf(7)
            val result=AdbWire.shell(shell.inputStream());assertEquals("ok",result.stdout);assertEquals("err",result.stderr);assertEquals(7,result.exit)
            reject{AdbWire.shell((byteArrayOf(1)+int(Int.MAX_VALUE)).inputStream())}
        }finally{safeDelete(root)}
    }
    @Test fun failedAdbQueryNeverCountsAsAClosedGame() {
        AdbWire.requireGameStopped(AdbWire.ShellResult("", "", 1))
        listOf(AdbWire.ShellResult("1234\n", "", 0),
            AdbWire.ShellResult("", "Permission denied", 1),
            AdbWire.ShellResult("", "", 127),
            AdbWire.ShellResult("", "", 0)).forEach { result ->
            reject { AdbWire.requireGameStopped(result) }
        }
    }
    @Test fun officialOriginAndDebugBoundary() {
        DownloadPolicy.validate("https://github.com/kacksdev/browndust2-ptbr/releases/download/v1/a.zip")
        DownloadPolicy.validate("https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/android/stable.json",feed=true)
        DownloadPolicy.validate("http://127.0.0.1:8000/feed",feed=true,debug=true)
        listOf("http://127.0.0.1:8000/feed","http://github.com/kacksdev/browndust2-ptbr/releases/download/a","https://evil.com/a","https://github.com/evil/a","https://github.com:444/kacksdev/browndust2-ptbr/releases/download/a","https://user@github.com/kacksdev/browndust2-ptbr/releases/download/a").forEach{reject{DownloadPolicy.validate(it)}}
        reject{DownloadPolicy.validate("http://192.168.0.10/a",debug=true)}
        reject{DownloadPolicy.validate("https://raw.githubusercontent.com/kacksdev/browndust2-ptbr/main/updates/stable.json",feed=true)}
    }
    @Test fun downloadTruncationExcessAndInterruption() {
        val out=ByteArrayOutputStream();DownloadPolicy.copy(byteArrayOf(1,2,3).inputStream(),out,3);assertArrayEquals(byteArrayOf(1,2,3),out.toByteArray())
        reject{DownloadPolicy.copy(byteArrayOf(1).inputStream(),ByteArrayOutputStream(),3)}
        reject{DownloadPolicy.copy(byteArrayOf(1,2,3,4).inputStream(),ByteArrayOutputStream(),3)}
        reject{DownloadPolicy.copy(byteArrayOf(1,2,3).inputStream(),ByteArrayOutputStream(),3,alive={false})}
    }
    @Test fun apkSignerMustEqualInstalledSignerNotJustFeed() {
        val p="com.kacks.bd2ptbr.qa";val a="a".repeat(64);val b="b".repeat(64)
        SignatureGuard.validate(p,p,p,1,2,2,setOf(a),setOf(a),a)
        reject{SignatureGuard.validate(p,p,p,1,2,2,setOf(a),setOf(b),b)}
        reject{SignatureGuard.validate(p,"com.kacks.bd2ptbr",p,1,2,2,setOf(a),setOf(a),a)}
        reject{SignatureGuard.validate(p,p,p,2,1,1,setOf(a),setOf(a),a)}
        reject{SignatureGuard.validate(p,p,p,1,3,2,setOf(a),setOf(a),a)}
    }
    @Test fun bundledPackageReusesOnlyVerifiedBytes() {
        val root=temp();try {
            val source="package data".toByteArray();val identity=h(source);val dir=File(root,"cache");var opens=0
            fun obtain()=BundledPayload.materialize(dir,identity,source.size.toLong(),{opens++;source.inputStream()})
            val file=obtain();assertArrayEquals(source,file.readBytes());assertEquals(1,opens)
            obtain();assertEquals(1,opens)
            file.writeText("corrupted cache");obtain();assertEquals(2,opens);assertArrayEquals(source,file.readBytes())
        } finally {safeDelete(root)}
    }
    private fun metadataZip(raw:ByteArray, first:String="manifest.json", tail:ByteArray=byteArrayOf()):ByteArray {
        val out=ByteArrayOutputStream()
        ZipOutputStream(out).use { z->
            z.putNextEntry(ZipEntry(first));z.write(raw);z.closeEntry()
            if(tail.isNotEmpty()){z.putNextEntry(ZipEntry("unused-tail"));z.write(tail);z.closeEntry()}
        }
        return out.toByteArray()
    }
    @Test fun bundledAvailabilityDoesNotReadLargeDeltaTail() { Fixture().use { f->
        val source=f.packageFile("0.4.1","translated")
        val raw=java.util.zip.ZipFile(source).use { z->z.getInputStream(z.getEntry("manifest.json")).use{it.readBytes()} }
        val tail=ByteArray(1024*1024).also{java.util.Random(42).nextBytes(it)}
        val archive=metadataZip(raw,tail=tail);var read=0
        val input=object:FilterInputStream(archive.inputStream()) {
            override fun read():Int=super.read().also{if(it>=0)read++}
            override fun read(b:ByteArray,o:Int,n:Int):Int=super.read(b,o,n).also{if(it>0)read+=it}
        }
        val parsed=BundledPayload.readManifest{input}
        assertEquals("0.4.1",parsed.modVersion);assertTrue(parsed.client.matches(f.files.client))
        assertTrue("Startup must not scan the large tail",read<16384)
    } }
    @Test fun bundledMetadataRejectsMissingOrOversizedManifest() {
        reject{BundledPayload.readManifest{metadataZip("{}".toByteArray(),"wrong-name").inputStream()}}
        reject{BundledPayload.readManifest{metadataZip(ByteArray(2*1024*1024+1){32}).inputStream()}}
        reject{BundledPayload.readManifest{metadataZip("{}".toByteArray()).inputStream()}}
    }
    @Test fun badBundledPackageNeverReplacesVerifiedCache() {
        val root=temp();try {
            val source="known good package".toByteArray();val dir=File(root,"cache");val good=BundledPayload.materialize(dir,h(source),source.size.toLong(),{source.inputStream()})
            val badHash=h("different package".toByteArray())
            reject{BundledPayload.materialize(dir,badHash,source.size.toLong(),{source.inputStream()})}
            reject{BundledPayload.materialize(dir,badHash,source.size.toLong(),{byteArrayOf(1).inputStream()})}
            reject{BundledPayload.materialize(dir,badHash,MAX_PACKAGE+1,{throw AssertionError("Oversize opened")})}
            assertArrayEquals(source,good.readBytes());assertFalse(File(dir,"$badHash.zip").exists());assertFalse(File(dir,"$badHash.tmp").exists())
        } finally {safeDelete(root)}
    }
}
