package io.github.charlietap.chasm.tooling.bindgen

import com.squareup.kotlinpoet.NameAllocator

internal class ImplementationNames(
    wasmInterface: WasmInterface,
) {

    private val names = NameAllocator(preallocateKeywords = false).apply {
        newName(EXIT_CODE_PROPERTY_NAME)
        wasmInterface.properties.forEach { property -> newName(property.name) }
        wasmInterface.memories.forEach { memory -> newName(memory.name) }
    }

    private val calls = wasmInterface.functions.associate { function ->
        function.wasmName to names.newName(function.name + "Call")
    }

    private val globals = wasmInterface.properties.associate { property ->
        property.wasmName to names.newName("_" + property.name)
    }

    val moduleInstance = names.newName(MODULE_INSTANCE_NAME)

    val allocator = names.newName("allocator")

    val stringMemory = wasmInterface.memories.firstOrNull { memory -> memory.wasmName == DEFAULT_MEMORY_EXPORT_NAME }?.name

    fun call(function: Function): String {
        return calls.getValue(function.wasmName)
    }

    fun global(property: Property): String {
        return globals.getValue(property.wasmName)
    }

    fun locals(function: Function): NameAllocator {

        val members = listOfNotNull(call(function), allocator, stringMemory)
        val params = function.params.map { param -> param.name }

        return NameAllocator(preallocateKeywords = false).apply {
            (members + params).forEach { name -> newName(name) }
        }
    }
}
