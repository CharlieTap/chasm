package io.github.charlietap.chasm.bindgen

internal class Instantiation {

    private var finished = false

    fun finish() {
        finished = true
    }

    fun checkFinished(import: FunctionImport) {
        check(finished) {
            "The module's start section called the import ${import.moduleName}.${import.entityName}. " +
                "An import can only be called once the module is instantiated"
        }
    }
}
