package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class AudioManifestTest {
    private fun row(seq:Int,status:String="done",size:Int=64000)=AudioWindow("00000000-0000-0000-0000-000000000001",seq,size,status,"a".repeat(64))
    @Test fun completeAndInterruptedPrefixAreValid() {
        AudioManifest.validate(listOf(row(0),row(1),row(2,"queued")))
        AudioManifest.validate(emptyList())
    }
    @Test fun gapsDuplicatesAndOutOfOrderProcessingAreRejected() {
        for(rows in listOf(listOf(row(1)),listOf(row(0),row(0)),listOf(row(0),row(2)),listOf(row(0,"queued"),row(1))))assertTrue(runCatching { AudioManifest.validate(rows) }.isFailure)
    }
    @Test fun invalidSizesHashesAndSessionIdsAreRejected() {
        for(r in listOf(row(0,size=1),row(0,size=288002),row(1,size=32000),row(0).copy(session="../private"),row(0).copy(sha256="wrong")))assertTrue(runCatching { AudioManifest.validate(listOf(r)) }.isFailure)
    }
}
