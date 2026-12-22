package io.github.charlietap.chasm.system1.internal

internal class ReleaseAction(
    private val release: DescriptorRelease,
) : Runnable {

    override fun run() {
        release.release()
    }
}
