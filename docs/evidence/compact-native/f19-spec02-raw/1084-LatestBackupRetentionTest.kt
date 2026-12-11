package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class LatestBackupRetentionTest {
    private fun copy(id:String,day:Int,verified:Boolean=true)=RetentionCopy(id,Instant.parse("2026-10-${day.toString().padStart(2,'0')}T12:00:00Z"),verified)
    @Test fun keepsOnlyNewestThreeVerifiedAcrossAllCalendarTiers() {
        val rows=(1..6).map { copy("id$it",it) }
        assertEquals(setOf("id1","id2","id3"),LatestBackupRetention.deletions(rows,"id6"))
    }
    @Test fun unknownUnverifiedCopiesNeverDeletedAndFewerThanThreeSafe() {
        assertEquals(emptySet<String>(),LatestBackupRetention.deletions(listOf(copy("new",3),copy("old",2),copy("unknown",1,false)),"new"))
    }
    @Test fun missingNewUploadAbortsBeforeAnyDeletionPlan() {
        assertThrows(IllegalArgumentException::class.java){LatestBackupRetention.deletions((1..6).map { copy("id$it",it) },"missing")}
    }
    @Test fun duplicateIdsAndChangedUploadOrderingAbortPruning() {
        assertThrows(IllegalArgumentException::class.java){LatestBackupRetention.deletions(listOf(copy("x",1),copy("x",2)),"x")}
        assertThrows(IllegalArgumentException::class.java){LatestBackupRetention.deletions((1..6).map { copy("id$it",it) },"id1")}
    }
    @Test fun timestampTiesHaveStableOrderIndependentOfServerPageOrder() {
        val rows=listOf("d","b","a","c").map { copy(it,5) }
        assertEquals(setOf("d"),LatestBackupRetention.deletions(rows,"a"))
        assertEquals(setOf("d"),LatestBackupRetention.deletions(rows.reversed(),"a"))
    }
}
