package com.kacks.bd2ptbr.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

class CatalogFileStoreTest {
    private val path="Data/"+"A".repeat(40)
    private val before="official-original".toByteArray()
    private val after="translated-catalog".toByteArray()
    private fun hash(bytes:ByteArray)=hex(MessageDigest.getInstance("SHA-256").digest(bytes))
    private fun fixture(block:(File,CatalogFileStore,Fingerprint)->Unit) {
        val root=Files.createTempDirectory("bd2-owned-store-test-").toFile()
        try {
            File(root,"Data/t").mkdirs();File(root,path).writeBytes(before)
            block(root,CatalogFileStore(root){},Fingerprint(before.size.toLong(),hash(before)))
        }finally{root.deleteRecursively()}
    }
    private fun rejected(block:()->Unit) { try{block();fail("Operation must be rejected")}catch(_:IOException){} }
    @Test fun replacementStagesChecksAndReplaces()=fixture { root,store,fp ->
        store.replace(path,after.inputStream(),after.size.toLong(),hash(after),fp)
        assertArrayEquals(after,File(root,path).readBytes())
        assertEquals(Fingerprint(after.size.toLong(),hash(after)),store.fingerprint(path))
        assertFalse(File(root,"Data").listFiles()!!.any{it.name.startsWith(".bd2ptbr-")})
    }
    @Test fun rejectsChangedDestinationAndPreservesIt()=fixture { root,store,fp ->
        File(root,path).writeText("official-new-patch")
        rejected{store.replace(path,after.inputStream(),after.size.toLong(),hash(after),fp)}
        assertEquals("official-new-patch",File(root,path).readText())
    }
    @Test fun rejectsTruncatedStageWithoutTouchingDestination()=fixture { root,store,fp ->
        rejected{store.replace(path,after.copyOf(3).inputStream(),after.size.toLong(),hash(after),fp)}
        assertArrayEquals(before,File(root,path).readBytes())
    }
    @Test fun rejectsExtraBytesWithoutTouchingDestination()=fixture { root,store,fp ->
        rejected{store.replace(path,after.inputStream(),3,hash(after),fp)}
        assertArrayEquals(before,File(root,path).readBytes())
    }
    @Test fun rejectsWrongHashAndCleansItsStage()=fixture { root,store,fp ->
        rejected{store.replace(path,after.inputStream(),after.size.toLong(),"0".repeat(64),fp)}
        assertArrayEquals(before,File(root,path).readBytes())
        assertEquals(1,File(root,"Data").listFiles()!!.count{it.isFile})
    }
    @Test fun rejectsAccountTraversalAndIndexWrites()=fixture { _,store,fp ->
        (LOCAL_DATA_PATHS+setOf("../outside",FILELIST)).forEach { forbidden ->
            rejected{store.replace(forbidden,after.inputStream(),after.size.toLong(),hash(after),fp)}
        }
        LOCAL_DATA_PATHS.forEach{rejected{store.fingerprint(it)}}
    }
    @Test fun gameOpeningBeforeRenamePreservesOriginal()=fixture { root,_,fp ->
        var checks=0
        val store=CatalogFileStore(root){checks++;if(checks>1)throw IOException("game opened")}
        rejected{store.replace(path,after.inputStream(),after.size.toLong(),hash(after),fp)}
        assertArrayEquals(before,File(root,path).readBytes())
    }
}
