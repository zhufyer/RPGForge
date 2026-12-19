package com.rpgforge.app

import com.rpgforge.app.engine.renpy.RenpyLogFreshness
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class RenpyLogFreshnessTest {
    @Test
    fun unchangedJoiPlayTracebackIsNotTreatedAsCurrentRun() {
        val file = Files.createTempFile("renpy-stale", ".txt").toFile()
        try {
            file.writeText("old traceback from another runtime")
            val before = mapOf(file.absolutePath to RenpyLogFreshness.snapshot(file))
            assertFalse(RenpyLogFreshness.changedSinceSnapshot(file, before))
        } finally {
            file.delete()
        }
    }

    @Test
    fun appendedCurrentRunLogIsIncludedEvenIfTimestampGranularityIsLow() {
        val file = Files.createTempFile("renpy-fresh", ".txt").toFile()
        try {
            file.writeText("old traceback")
            val before = mapOf(file.absolutePath to RenpyLogFreshness.snapshot(file))
            file.appendText("\nnew RPGForge failure")
            assertTrue(RenpyLogFreshness.changedSinceSnapshot(file, before))
        } finally {
            file.delete()
        }
    }

    @Test
    fun newlyCreatedTracebackIsIncluded() {
        val file = File(Files.createTempDirectory("renpy-new-log").toFile(), "traceback.txt")
        val before = mapOf(file.absolutePath to RenpyLogFreshness.snapshot(file))
        file.parentFile?.mkdirs()
        file.writeText("current traceback")
        try {
            assertTrue(RenpyLogFreshness.changedSinceSnapshot(file, before))
        } finally {
            file.parentFile?.deleteRecursively()
        }
    }
}
