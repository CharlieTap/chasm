package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.shape.ShapeFixture
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClassPlannerTest {

    private val fixture = ShapeFixture("shaper")

    private val spaces = ModuleIndexSpaces(fixture.module)

    @Test
    fun `units and tasks are a function of the plan alone`() {

        val first = planner(GROUP).plan(fixture.code, spaces, NO_ENTRY_TASKS)
        val second = planner(GROUP).plan(fixture.code, spaces, NO_ENTRY_TASKS)

        assertEquals(first.units.map { unit -> unit.batches to unit.work }, second.units.map { unit -> unit.batches to unit.work })
        assertEquals(first.workers, second.workers)
        assertEquals("f0", first.method(fixture.function.index).name)
        assertEquals(NAMES.code(0), first.codeClass(fixture.function.index))
    }

    @Test
    fun `a module that is one unit holding one large function still admits helpers`() {

        val plan = planner(GROUP).plan(fixture.code, spaces, NO_ENTRY_TASKS)

        assertEquals(1, plan.units.size)
        assertTrue(plan.workers > 1)
    }

    @Test
    fun `a module that is one unit holding one large function has one worker when groups cannot be helped`() {

        val plan = planner(GROUP, helpedGroups = false).plan(fixture.code, spaces, NO_ENTRY_TASKS)

        assertEquals(1, plan.units.size)
        assertEquals(1, plan.workers)
    }

    @Test
    fun `files are not cut into units unless the workers are at least twice the files`() {

        val many = ShapeFixture(MANY_FUNCTIONS)
        val plan = splitPlanner(processors = 3).plan(many.code, ModuleIndexSpaces(many.module), NO_ENTRY_TASKS)

        assertEquals(2, plan.files.size)
        assertEquals(plan.files, plan.units.map(CodeUnit::batches))
    }

    @Test
    fun `files at least as many as the workers are one unit each`() {

        val many = ShapeFixture(MANY_FUNCTIONS)
        val plan = splitPlanner(processors = 2).plan(many.code, ModuleIndexSpaces(many.module), NO_ENTRY_TASKS)

        assertEquals(2, plan.files.size)
        assertEquals(plan.files, plan.units.map(CodeUnit::batches))
    }

    @Test
    fun `when workers outnumber files each file is cut into units that never span two`() {

        val many = ShapeFixture(MANY_FUNCTIONS)
        val plan = splitPlanner(processors = PROCESSORS).plan(many.code, ModuleIndexSpaces(many.module), NO_ENTRY_TASKS)

        assertTrue(plan.files.size == 2 && plan.batches.size >= PROCESSORS)
        assertEquals(plan.batches.indices.toList(), plan.units.flatMap { unit -> unit.batches.toList() })
        plan.units.forEach { unit -> assertTrue(unit.batches.all { batch -> batch in plan.files[unit.file] }) }
        plan.files.indices.forEach { file -> assertEquals(minOf(PROCESSORS / 2, plan.files[file].count()), plan.units.count { unit -> unit.file == file }) }
    }

    private fun splitPlanner(processors: Int): ClassPlanner {
        return ClassPlanner(
            names = NAMES,
            batchInstructions = 1,
            batchFunctions = 1,
            chunkGroupInstructions = Int.MAX_VALUE,
            helpedGroups = true,
            parallelism = POLICY,
            processors = processors,
            methods = FunctionMethods { owner, function, _ -> MethodRef(owner, "f$function", emptyList(), "V") },
            partition = FilePartition { work -> listOf(work.indices.first..work.indices.first, work.indices.first + 1..work.indices.last) },
        )
    }

    private fun planner(
        group: Int,
        helpedGroups: Boolean = true,
    ): ClassPlanner {
        return ClassPlanner(
            names = NAMES,
            batchInstructions = BATCH_INSTRUCTIONS,
            batchFunctions = BATCH_FUNCTIONS,
            chunkGroupInstructions = group,
            helpedGroups = helpedGroups,
            parallelism = POLICY,
            processors = PROCESSORS,
            methods = FunctionMethods { owner, function, _ -> MethodRef(owner, "f$function", emptyList(), "V") },
            partition = FilePartition { work -> listOf(work.indices.first..work.indices.last) },
        )
    }

    private companion object {
        const val GROUP = 8
        const val NO_ENTRY_TASKS = 0
        const val MANY_FUNCTIONS = "call_effects"
        const val BATCH_INSTRUCTIONS = 1_000
        const val BATCH_FUNCTIONS = 4_000
        const val PROCESSORS = 8
        val NAMES = GeneratedClassNames("chasm/plan/WasmModule")
        val POLICY = ParallelismPolicy(minimumWork = 0, workPerWorker = 8)
    }
}
