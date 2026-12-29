package io.github.charlietap.chasm.gradle

import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import javax.inject.Inject
import kotlin.jvm.java

@DslMarker
annotation class ChasmDsl

enum class InterfaceVisibility {
    INTERNAL,
    PUBLIC,
}

@ChasmDsl
open class ChasmExtension
    @Inject
    constructor(
        objects: ObjectFactory,
    ) {
        val modules: NamedDomainObjectContainer<WasmModule> = objects.domainObjectContainer(WasmModule::class.java)
    }
