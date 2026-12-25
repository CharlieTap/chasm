package io.github.charlietap.chasm.corpus.wasi

import io.github.charlietap.chasm.system1.WasiPipe
import kotlinx.io.Buffer
import kotlinx.io.readByteArray

internal class CapturedOutput(
    private val pipe: WasiPipe,
) {

    private val captured = Buffer()

    fun toByteArray(): ByteArray {

        val chunk = ByteArray(8192)
        var count = pipe.tryRead(chunk)
        while (count > 0) {
            captured.write(chunk, 0, count)
            count = pipe.tryRead(chunk)
        }

        return captured.copy().readByteArray()
    }
}
