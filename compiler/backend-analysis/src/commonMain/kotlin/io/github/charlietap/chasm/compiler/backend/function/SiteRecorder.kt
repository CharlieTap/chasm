package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess

@InternalChasmApi
class MethodSites(
    val positions: IntArray,
    val fusedParts: IntArray,
    val accessSites: IntArray,
    val accesses: LongArray,
) {

    val size: Int
        get() {
            return positions.size
        }

    companion object {
        val EMPTY = MethodSites(IntArray(0), IntArray(0), IntArray(0), LongArray(0))
    }
}

@InternalChasmApi
class SiteRecorder {

    private var positions = IntArray(16)
    private var fusedParts = IntArray(16)
    private var siteCount = 0
    private var scopePosition = NO_POSITION
    private var scopeFusedPart = 0
    private var accessSites = IntArray(4)
    private var accesses = LongArray(4)
    private var accessCount = 0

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

    fun recordAccess(access: SiteAccess) {

        check(!scopeAwaitingSite && siteCount > 0) { "an access is recorded after its site" }

        if (accessCount == accessSites.size) {
            accessSites = accessSites.copyOf(accessCount * 2)
            accesses = accesses.copyOf(accessCount * 2)
        }

        accessSites[accessCount] = siteCount - 1
        accesses[accessCount] = access.packed
        accessCount++
    }

    fun sites(): MethodSites {
        return MethodSites(
            positions = positions.copyOf(siteCount),
            fusedParts = fusedParts.copyOf(siteCount),
            accessSites = accessSites.copyOf(accessCount),
            accesses = accesses.copyOf(accessCount),
        )
    }

    companion object {
        const val NO_POSITION = -1
        const val NO_LINE = 0
    }
}
