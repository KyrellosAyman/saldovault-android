package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class BackupRetentionTest {
    private val now=Instant.parse("2026-10-21T10:00:00Z")
    @Test fun latestVerifiedAndUnknownCopiesAreAlwaysPreserved() {
        val copies=listOf(RetentionCopy("latest",now.minusSeconds(86400*100),true),RetentionCopy("older",now.minusSeconds(86400*101),true),RetentionCopy("unknown",now,false))
        assertEquals(setOf("older"),BackupRetention.deletions(copies,RetentionPolicy(0,0,0,1),now))
    }
    @Test fun tierBucketsKeepDailyWeeklyAndMonthlyRepresentatives() {
        val copies=(0..399).map { RetentionCopy("day$it",now.minusSeconds(it*86400L),true) }
        val remove=BackupRetention.deletions(copies,RetentionPolicy(),now)
        (0..6).forEach { assertFalse("day$it" in remove) }
        assertTrue(remove.size in 370..385)
        assertTrue("day399" in remove)
    }
    @Test fun sameDayDuplicatesCanBeRemovedOnlyWhenVerified() {
        val copies=listOf(RetentionCopy("a",now,true),RetentionCopy("b",now.minusSeconds(30),true),RetentionCopy("c",now.minusSeconds(60),false))
        assertEquals(setOf("b"),BackupRetention.deletions(copies,RetentionPolicy(),now))
    }
}
