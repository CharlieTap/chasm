package io.github.charlietap.chasm.compiler.backend.module

import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BindingPlanTest {

    private val spaces = ModuleIndexSpaces(module("binding_plan"))

    private val bridged = FunctionCensus(booleanArrayOf(false, true))

    private val referenced = FunctionCensus(booleanArrayOf(true, true))

    @Test
    fun `every bound resource kind maps to an ordinal and back`() {

        val plan = BindingPlan(spaces, bridged, referenced, LIMITS)
        val resources = listOf(
            Resource.Instance,
            Resource.Unsafe,
            Resource.ByteArrayBase,
            Resource.Memory(0),
            Resource.Global(1),
            Resource.Table(0),
            Resource.Function(1),
            Resource.Element(0),
            Resource.Data(0),
            Resource.FunctionObject(0),
            Resource.ReferenceGlobal(1),
            Resource.ReferenceTable(0),
            Resource.ReferenceSegment(0),
            Resource.Rtt(1),
            Resource.RuntimeType(0),
            Resource.FunctionReference(1),
            Resource.TagAddress(1),
        )

        resources.forEach { resource ->
            assertEquals(resource, plan.resource(plan.field(resource).ordinal), resource.toString())
        }
    }

    @Test
    fun `ordinals are dense from zero to the field count`() {

        val plan = BindingPlan(spaces, bridged, referenced, LIMITS)

        val ordinals = (0 until plan.fieldCount).map { ordinal -> plan.field(plan.resource(ordinal)).ordinal }

        assertEquals((0 until plan.fieldCount).toList(), ordinals)
    }

    @Test
    fun `parts follow the fields per class`() {

        val plan = BindingPlan(spaces, bridged, referenced, BindingLimits(fieldsPerClass = 4, fieldsPerMethod = 2))

        (0 until plan.fieldCount).forEach { ordinal ->
            assertEquals(ordinal / 4, plan.field(plan.resource(ordinal)).part)
        }
        assertEquals((plan.fieldCount + 3) / 4, plan.partCount)
    }

    @Test
    fun `every field has its own name and the descriptor of its resource`() {

        val plan = BindingPlan(spaces, bridged, referenced, LIMITS)
        val fields = (0 until plan.fieldCount).map { ordinal -> plan.resource(ordinal) to plan.field(plan.resource(ordinal)) }

        assertEquals(plan.fieldCount, fields.map { (_, field) -> field.name }.distinct().size)
        fields.forEach { (resource, field) -> assertEquals(bindingDescriptor(resource), field.descriptor, "$resource") }
    }

    @Test
    fun `later parts take the binding part class names`() {

        val names = GeneratedClassNames("chasm/plan/WasmModule")

        assertEquals("Lchasm/plan/WasmModule\$Binding;", names.binding(GeneratedClassNames.ROOT_BINDING_PART))
        assertEquals("Lchasm/plan/WasmModule\$BindingPart2;", names.binding(2))
    }

    @Test
    fun `a function outside its census fails`() {

        val plan = BindingPlan(spaces, bridged, referenced, LIMITS)

        assertFailsWith<IllegalStateException> { plan.field(Resource.Function(0)) }
    }

    @Test
    fun `used fields are listed once in ordinal order after merging`() {

        val plan = BindingPlan(spaces, bridged, referenced, LIMITS)
        val first = UsedBindings(plan.fieldCount)
        val second = UsedBindings(plan.fieldCount)

        first.use(plan.field(Resource.Global(0)))
        second.use(plan.field(Resource.Instance))
        second.use(plan.field(Resource.Global(0)))
        first.merge(second)

        assertEquals(listOf(plan.field(Resource.Instance).ordinal, plan.field(Resource.Global(0)).ordinal), first.ordinals().toList())
    }

    @Test
    fun `a set with nothing used lists nothing`() {
        assertEquals(emptyList(), UsedBindings(1000).ordinals().toList())
        assertEquals(emptyList(), UsedBindings(0).ordinals().toList())
    }

    @Test
    fun `fields used far apart are listed in ordinal order`() {

        val used = UsedBindings(1000)

        used.use(BoundField(700, 0, "field700", "I"))
        used.use(BoundField(65, 0, "field65", "I"))
        used.use(BoundField(3, 0, "field3", "I"))

        assertEquals(listOf(3, 65, 700), used.ordinals().toList())
    }

    @Test
    fun `a field used below the held words keeps the fields above it`() {

        val used = UsedBindings(1000)

        used.use(BoundField(700, 0, "field700", "I"))
        used.use(BoundField(701, 0, "field701", "I"))
        used.use(BoundField(3, 0, "field3", "I"))

        assertEquals(listOf(3, 700, 701), used.ordinals().toList())
    }

    @Test
    fun `a field used in a word already held above the last used word is listed`() {

        val used = UsedBindings(1000)

        used.use(BoundField(0, 0, "field0", "I"))
        used.use(BoundField(64, 0, "field64", "I"))
        used.use(BoundField(128, 0, "field128", "I"))
        used.use(BoundField(192, 0, "field192", "I"))

        assertEquals(listOf(0, 64, 128, 192), used.ordinals().toList())
    }

    @Test
    fun `the last field of the module can be used`() {

        val used = UsedBindings(130)

        used.use(BoundField(129, 0, "field129", "I"))
        used.use(BoundField(0, 0, "field0", "I"))

        assertEquals(listOf(0, 129), used.ordinals().toList())
    }

    @Test
    fun `merging a set that used nothing changes nothing`() {

        val used = UsedBindings(1000)

        used.use(BoundField(3, 0, "field3", "I"))
        used.use(BoundField(700, 0, "field700", "I"))
        used.merge(UsedBindings(1000))

        assertEquals(listOf(3, 700), used.ordinals().toList())
    }

    @Test
    fun `merging into a set that used nothing takes the other's fields`() {

        val first = UsedBindings(1000)
        val second = UsedBindings(1000)

        second.use(BoundField(65, 0, "field65", "I"))
        second.use(BoundField(700, 0, "field700", "I"))
        first.merge(second)

        assertEquals(listOf(65, 700), first.ordinals().toList())
    }

    @Test
    fun `merging a set whose fields lie on both sides lists every field once in order`() {

        val first = UsedBindings(1000)
        val second = UsedBindings(1000)

        first.use(BoundField(300, 0, "field300", "I"))
        second.use(BoundField(3, 0, "field3", "I"))
        second.use(BoundField(300, 0, "field300", "I"))
        second.use(BoundField(900, 0, "field900", "I"))
        first.merge(second)

        assertEquals(listOf(3, 300, 900), first.ordinals().toList())
    }

    private fun module(name: String): Module {
        val bytes = checkNotNull(javaClass.classLoader.getResourceAsStream("fixtures/$name.wasm")) { "missing fixture $name" }
            .use { stream -> stream.readBytes() }
        val config = ModuleConfig()
        val module = WasmModuleDecoder(config, bytes).getOrThrow { error -> IllegalStateException(error.toString()) }
        return WasmModuleValidator(config, module).getOrThrow { error -> IllegalStateException(error.toString()) }
    }

    private companion object {
        val LIMITS = BindingLimits(fieldsPerClass = 8_000, fieldsPerMethod = 200)
    }
}
