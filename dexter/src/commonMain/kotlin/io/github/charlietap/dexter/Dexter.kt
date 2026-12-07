package io.github.charlietap.dexter

import io.github.charlietap.dexter.internal.ClassTable
import io.github.charlietap.dexter.internal.Config
import io.github.charlietap.dexter.internal.Pools
import io.github.charlietap.dexter.internal.code.ArrayDataTable
import io.github.charlietap.dexter.internal.code.BranchRelaxer
import io.github.charlietap.dexter.internal.code.CatchRanges
import io.github.charlietap.dexter.internal.code.CodeTables
import io.github.charlietap.dexter.internal.code.MethodLabels
import io.github.charlietap.dexter.internal.code.SwitchTable
import io.github.charlietap.dexter.internal.write.DexWriter

@DslMarker
public annotation class DexterDsl

@DexterDsl
public class DexterOptions internal constructor() {

    public var maxMethodCodeUnits: Int = Int.MAX_VALUE

    public var maxTypes: Int = 65_535

    public var maxPrototypes: Int = 65_535

    public var maxFieldReferences: Int = 65_536

    public var maxMethodReferences: Int = 65_536

    public var maxStrings: Int = 65_536

    internal var shortBranchReach = 32767
}

public class Dexter(
    configure: DexterOptions.() -> Unit,
) {

    public constructor() : this({})

    internal val config: Config
    internal val pools: Pools
    internal val classes: ClassTable = ClassTable()
    internal val code: InstanceCodeEmitter
    private val symbolMaps = Array(Pools.KIND_COUNT) { IntArray(0) }
    private val fragmentMark = IntArray(Pools.MARK_SIZE)
    private var writer: DexWriter? = null

    private var generation = 0
    private var fileOpen = false

    init {
        val options = DexterOptions().apply(configure)
        require(options.maxMethodCodeUnits > 0) { "maxMethodCodeUnits must be positive" }
        require(options.maxTypes in 0..65535) { "maxTypes must be 0..65535" }
        require(options.maxPrototypes in 0..65535) { "maxPrototypes must be 0..65535" }
        require(options.maxFieldReferences in 0..65536) { "maxFieldReferences must be 0..65536" }
        require(options.maxMethodReferences in 0..65536) { "maxMethodReferences must be 0..65536" }
        require(options.maxStrings in 0..65536) { "maxStrings must be 0..65536" }
        require(options.shortBranchReach in 1..32767) { "shortBranchReach must be 1..32767" }
        config = Config(
            maxMethodCodeUnits = options.maxMethodCodeUnits,
            shortBranchReach = options.shortBranchReach,
            maxTypes = options.maxTypes,
            maxPrototypes = options.maxPrototypes,
            maxFieldReferences = options.maxFieldReferences,
            maxMethodReferences = options.maxMethodReferences,
            maxStrings = options.maxStrings,
        )
        pools = Pools(config)
        code = InstanceCodeEmitter(
            pools = pools,
            classes = classes,
            config = config,
            tables = CodeTables(),
            labels = MethodLabels(),
            branches = BranchRelaxer(config.shortBranchReach),
            switches = SwitchTable(),
            arrayData = ArrayDataTable(),
            catches = CatchRanges(),
        )
    }

    public fun beginFile(): DexFile {
        check(!fileOpen) { "A file is already open" }
        pools.clear()
        classes.clear()
        code.clear()
        fileOpen = true
        generation++
        return DexFile(this, generation)
    }

    internal fun checkFile(
        generation: Int,
    ) {
        check(fileOpen && generation == this.generation) { "The file has been finished or aborted" }
    }

    internal fun finishFile(
        generation: Int,
    ): ByteArray {
        checkFile(generation)
        check(!code.isOpen) { "A method is still open" }
        val writer = writer ?: DexWriter().also { created -> writer = created }
        val bytes = writer.write(pools, classes, code.arena, code.tables)
        fileOpen = false
        this.generation++
        return bytes
    }

    internal fun detachFile(
        generation: Int,
    ): DexFragment {

        checkFile(generation)
        check(!code.isOpen) { "A method is still open" }

        val fragment = DexFragment(pools.detach(), classes.detach(), code.detach())
        fileOpen = false
        this.generation++
        return fragment
    }

    internal fun addFragment(
        generation: Int,
        fragment: DexFragment,
    ) {

        checkFile(generation)
        check(!code.isOpen) { "Fragments cannot be added while a method is open" }
        val defined = classes.firstDefined(fragment.classes, fragment.pools.types, pools)
        require(defined < 0) { "Class ${fragment.pools.types[fragment.classes.type[defined]]} is already defined" }
        code.checkDetachedRoom(fragment.code)

        pools.save(fragmentMark)
        try {
            pools.resolve(fragment.pools, symbolMaps)
        } catch (failure: Throwable) {
            pools.restore(fragmentMark)
            throw failure
        }

        val recordBase = code.tables.recordCount
        code.addDetached(fragment.code, symbolMaps)
        classes.add(fragment.classes, symbolMaps, recordBase)
    }

    internal fun reserveFragments(
        generation: Int,
        fragments: List<DexFragment>,
    ) {

        checkFile(generation)
        check(!code.isOpen) { "Room cannot be reserved while a method is open" }

        var codeBytes = 0L
        for (fragment in fragments) {
            codeBytes += fragment.code.bytes.size
        }

        code.reserveDetached(codeBytes)
    }

    internal fun abortFile(
        generation: Int,
    ) {
        if (!fileOpen || generation != this.generation) return
        code.abort()
        fileOpen = false
        this.generation++
    }
}

public sealed class DexterException(
    message: String,
) : RuntimeException(message)

public class DexterFileFullException internal constructor(
    message: String,
) : DexterException(message)

public class DexterMethodTooLargeException internal constructor(
    message: String,
) : DexterException(message)
