package io.github.charlietap.chasm.compiler.backend.jvm.abi

import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE

internal const val CLASS_FILE_VERSION = 55

internal const val STACK_OVERFLOW = "Ljava/lang/StackOverflowError;"
internal const val THROWABLE = "Ljava/lang/Throwable;"

internal const val BUILD_DECLARATIONS = "buildDeclarations"
internal const val RESOURCE_ROOT = "resourceRoot"

internal val OBJECT_CONSTRUCTOR = MethodRef(OBJECT_TYPE, "<init>", emptyList(), "V")
