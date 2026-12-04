package io.github.charlietap.chasm.corpus

import io.github.charlietap.chasm.corpus.engine.COMPILED
import io.github.charlietap.corpus.lib.measurement.Measurement
import io.github.charlietap.corpus.lib.measurement.MeasurementWriter

class FixedJarMeasurementWriter(
    private val writer: MeasurementWriter,
    private val materialised: Boolean,
) : MeasurementWriter {

    override fun write(measurement: Measurement) {

        val recorded = if (measurement.engine == COMPILED) {
            measurement.copy(fixedJarMaterialised = materialised)
        } else {
            measurement
        }

        writer.write(recorded)
    }
}
