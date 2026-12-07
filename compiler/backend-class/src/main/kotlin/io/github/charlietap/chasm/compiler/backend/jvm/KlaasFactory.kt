package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.jvm.abi.CLASS_FILE_VERSION
import io.github.charlietap.klaas.Klaas
import io.github.charlietap.klaas.KlaasCapacity

internal class KlaasFactory {

    fun createForFunctions(): Klaas {
        return Klaas { classFileVersion = CLASS_FILE_VERSION }
    }

    fun createForSupportClasses(): Klaas {
        return Klaas {
            classFileVersion = CLASS_FILE_VERSION
            initialCapacity = KlaasCapacity.Small
        }
    }
}
