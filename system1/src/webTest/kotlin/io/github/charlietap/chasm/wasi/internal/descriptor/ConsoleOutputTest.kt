package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.fixture.writeVector
import kotlin.test.Test
import kotlin.test.assertEquals

class ConsoleOutputTest {

    @Test
    fun `each line is printed once it is whole`() {

        val lines = ArrayList<String>()
        val output = ConsoleOutput(lines::add)

        output.writeText("one\ntw")
        output.writeText("o\n\nthree")

        assertEquals(listOf("one", "two", ""), lines)
    }

    @Test
    fun `close prints an unfinished line`() {

        val lines = ArrayList<String>()
        val output = ConsoleOutput(lines::add)

        output.writeText("one\ntwo")
        output.close()
        output.close()

        assertEquals(listOf("one", "two"), lines)
    }

    @Test
    fun `a character split across two writes is joined`() {

        val lines = ArrayList<String>()
        val session = sessionInCall()
        val length = session.writeText(64, "é\n")
        session.writeVector(0, 64, 1)
        session.writeVector(1, 65, length - 1)
        val output = ConsoleOutput(lines::add)

        val _ = session.loadVectors(0, 1)
        val _ = output.write(session.memory, session.vectors)
        val _ = session.loadVectors(8, 1)
        val _ = output.write(session.memory, session.vectors)

        assertEquals(listOf("é"), lines)
    }

    @Test
    fun `a character cut short by close is replaced`() {

        val lines = ArrayList<String>()
        val session = sessionInCall()
        val _ = session.writeText(64, "é")
        session.writeVector(0, 64, 1)
        val _ = session.loadVectors(0, 1)
        val output = ConsoleOutput(lines::add)

        val _ = output.write(session.memory, session.vectors)
        output.close()

        assertEquals(listOf("\uFFFD"), lines)
    }
}
