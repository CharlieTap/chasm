package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class MethodSites(
    val positions: IntArray,
    val fusedParts: IntArray,
) {

    val size: Int
        get() {
            return positions.size
        }

    companion object {
        val EMPTY = MethodSites(IntArray(0), IntArray(0))
    }
}

@InternalChasmApi
class SiteRecorder {

    private var positions = IntArray(16)
    private var fusedParts = IntArray(16)
    private var siteCount = 0
    private var scopePosition = NO_POSITION
    private var scopeFusedPart = 0

    var scopeAwaitingSite = false
        private set

    fun enterScope(
        position: Int,
        fusedPart: Int = 0,
    ) {
        scopePosition = position
        scopeFusedPart = fusedPart
        scopeAwaitingSite = true
    }

    fun recordSite(): Int {

        if (!scopeAwaitingSite) {
            return NO_LINE
        }

        if (siteCount == positions.size) {
            positions = positions.copyOf(siteCount * 2)
            fusedParts = fusedParts.copyOf(siteCount * 2)
        }

        positions[siteCount] = scopePosition
        fusedParts[siteCount] = scopeFusedPart
        siteCount++
        scopeAwaitingSite = false

        return siteCount
    }

    fun sites(): MethodSites {
        return MethodSites(
            positions = positions.copyOf(siteCount),
            fusedParts = fusedParts.copyOf(siteCount),
        )
    }

    companion object {
        const val NO_POSITION = -1
        const val NO_LINE = 0
    }
}
