package io.github.charlietap.corpus.lib.measurement

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MeasurementSerializationTest {

    @Test
    fun `a measurement encodes to one line even when its detail spans several`() {

        val encoded = Json.encodeToString(Measurement.serializer(), measurement())

        assertFalse('\n' in encoded, encoded)
        assertFalse('\r' in encoded, encoded)
    }

    @Test
    fun `an encoded measurement decodes back to the same measurement`() {

        val measurement = measurement()

        val encoded = Json.encodeToString(Measurement.serializer(), measurement)

        assertEquals(measurement, Json.decodeFromString(Measurement.serializer(), encoded))
    }

    @Test
    fun `stage timers are written only when they were measured`() {

        val unmeasured = Json.encodeToString(Measurement.serializer(), measurement())
        val measured = Json.encodeToString(
            Measurement.serializer(),
            measurement().copy(
                cold = measurement().cold.copy(compileNanos = 41, firstResultNanos = 97),
                fixedJarMaterialised = true,
                instantiationPair = InstantiationPair(firstNanos = 30, secondNanos = 40),
            ),
        )

        assertFalse("compileNanos" in unmeasured, unmeasured)
        assertFalse("firstResultNanos" in unmeasured, unmeasured)
        assertFalse("fixedJarMaterialised" in unmeasured, unmeasured)
        assertFalse("instantiationPair" in unmeasured, unmeasured)
        assertTrue("\"compileNanos\":41" in measured, measured)
        assertTrue("\"firstResultNanos\":97" in measured, measured)
        assertTrue("\"fixedJarMaterialised\":true" in measured, measured)
        assertTrue("\"instantiationPair\":{\"firstNanos\":30,\"secondNanos\":40}" in measured, measured)
        assertFalse("loadNanos" in measured, measured)
    }

    private fun measurement(): Measurement {
        return Measurement(
            fixture = "sqlite3",
            version = "2.0",
            path = "sqlite3.wasm",
            sha256 = null,
            engine = "interpreter",
            outcome = Outcome.Failed,
            detail = "test 2 step 1\r\nexpected: i32 1\nactual: i32 0",
            binaryBytes = 1_048_576,
            tests = 4,
            steps = 12,
            instances = 4,
            cold = Timings(
                totalNanos = 1_000,
                decodeNanos = 100,
                validateNanos = 200,
                moduleNanos = 300,
                instantiateNanos = 150,
                executeNanos = 250,
            ),
            warm = null,
        )
    }
}
