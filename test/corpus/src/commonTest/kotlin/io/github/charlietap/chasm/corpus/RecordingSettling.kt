package io.github.charlietap.chasm.corpus

class RecordingSettling(
    private val events: MutableList<String>,
) : RuntimeSettling {

    override fun settle() {
        events += SETTLE
    }

    companion object {
        const val SETTLE = "settle"
    }
}
