package com.saldovault.core

import org.junit.Test
import org.junit.Assert.*
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

class ApkDeltaTest {
    private fun fixture(block: (File, File, File) -> Unit) {
        val folder = Files.createTempDirectory("sv-delta-test").toFile()
        try {
            val base = File(folder, "base.apk").apply { writeText("abcdefghij") }
            block(base, File(folder, "patch.svd.gz"), File(folder, "target.apk"))
        } finally { folder.deleteRecursively() }
    }
    private fun writePatch(file: File, size: Long, block: DataOutputStream.() -> Unit) {
        DataOutputStream(GZIPOutputStream(file.outputStream())).use {
            it.writeBytes("SVDELTA1"); it.writeLong(size); it.block()
        }
    }
    @Test fun mixesCopyAndLiteralAndTracksProgress() = fixture { base, patch, target ->
        writePatch(patch, 8) {
            writeByte('C'.code); writeLong(3); writeLong(4)
            writeByte('L'.code); writeLong(2); writeBytes("ZZ")
            writeByte('C'.code); writeLong(0); writeLong(2)
            writeByte('E'.code)
        }
        val progress = mutableListOf<Long>()
        ApkDelta.reconstruct(base, patch, target, 8, progress::add)
        assertEquals("defgZZab", target.readText())
        assertEquals(listOf(4L, 6L, 8L), progress)
        assertEquals("abcdefghij", base.readText())
    }
    @Test fun rejectsOutOfRangeCopyAndRemovesPartial() = fixture { base, patch, target ->
        writePatch(patch, 4) { writeByte('C'.code); writeLong(8); writeLong(4); writeByte('E'.code) }
        assertTrue(runCatching { ApkDelta.reconstruct(base, patch, target, 4) }.isFailure)
        assertFalse(target.exists())
    }
    @Test fun rejectsOversizeLiteralAndTrailingData() = fixture { base, patch, target ->
        writePatch(patch, 2) { writeByte('L'.code); writeLong(3); writeBytes("123"); writeByte('E'.code) }
        assertTrue(runCatching { ApkDelta.reconstruct(base, patch, target, 2) }.isFailure); assertFalse(target.exists())
        writePatch(patch, 2) { writeByte('L'.code); writeLong(2); writeBytes("12"); writeByte('E'.code); writeByte(1) }
        assertTrue(runCatching { ApkDelta.reconstruct(base, patch, target, 2) }.isFailure); assertFalse(target.exists())
    }
    @Test fun rejectsTruncationAndCancellationWithoutTouchingBase() = fixture { base, patch, target ->
        writePatch(patch, 3) { writeByte('L'.code); writeLong(3); writeByte(1) }
        assertTrue(runCatching { ApkDelta.reconstruct(base, patch, target, 3) }.isFailure); assertFalse(target.exists())
        writePatch(patch, 3) { writeByte('C'.code); writeLong(0); writeLong(3); writeByte('E'.code) }
        var calls = 0
        assertTrue(runCatching { ApkDelta.reconstruct(base, patch, target, 3, checkCancelled = { if (++calls >= 2) error("cancel") }) }.isFailure)
        assertFalse(target.exists()); assertEquals("abcdefghij", base.readText())
    }
    @Test fun checksKnownHash() = fixture { base, _, _ ->
        assertEquals("72399361da6a7754fec986dca5b7cbaf1c810a28ded4abaf56b2106d06cb78b0", ApkDelta.sha256(base))
    }
}
