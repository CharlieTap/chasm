package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.module.FileLimits
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DexLayoutTest {

    @Test
    fun `a module within the single file work is one file`() {
        assertEquals(listOf(0..2), contiguousFiles(longArrayOf(10_000, 10_000, 12_000), DEX_FILE_LIMITS))
    }

    @Test
    fun `no batches means no files`() {
        assertEquals(emptyList(), contiguousFiles(LongArray(0), DEX_FILE_LIMITS))
    }

    @Test
    fun `just over the work of one file is two files`() {
        assertEquals(2, contiguousFiles(LongArray(41) { 1_000 }, DEX_FILE_LIMITS).size)
    }

    @Test
    fun `a very large module takes every code file the budget leaves after entries and metadata`() {
        assertEquals(DEX_FILE_LIMITS.files - NON_CODE_FILES, contiguousFiles(LongArray(10_000) { 1_000 }, DEX_FILE_LIMITS).size)
    }

    @Test
    fun `budgets of one and two files still give one code file`() {

        val work = LongArray(100) { 1_000 }

        assertEquals(listOf(0..99), contiguousFiles(work, FileLimits(work = 40_000, files = 2, singleFileWork = 32_000)))
        assertEquals(listOf(0..99), contiguousFiles(work, FileLimits(work = 40_000, files = 1, singleFileWork = 32_000)))
    }

    @Test
    fun `files cover every batch once in order without empty files`() {
        val random = Random(7)
        repeat(200) {
            val work = LongArray(random.nextInt(1, 400)) { random.nextLong(64, 6_000) }
            val files = contiguousFiles(work, DEX_FILE_LIMITS)

            assertEquals(0, files.first().first)
            assertEquals(work.lastIndex, files.last().last)
            files.zipWithNext().forEach { (previous, next) -> assertEquals(previous.last + 1, next.first) }
            assertTrue(files.none(IntRange::isEmpty))
            assertTrue(files.size <= DEX_FILE_LIMITS.files - NON_CODE_FILES)
        }
    }

    @Test
    fun `large modules split into files of similar work`() {
        val files = contiguousFiles(LongArray(120) { 1_000 }, DEX_FILE_LIMITS)

        assertEquals(3, files.size)
        assertTrue(files.all { file -> file.count() == 40 })
    }
}
