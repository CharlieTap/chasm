# Chasm Gradle Plugin

The chasm gradle plugin creates a kotlin typesafe interface from a wasm binary which hides
the complexities of chasms lower level virtual machine api.

## Configuration

You'll need to take the externally produced wasm binary and place it inside the module
where you plan to generate the kotlin interface. Now where you place the binary, is really dependent
on how you're planning to use it at runtime. Some people use chasm to execute code from different languages
and simply bake the binary into the application. Others download the binary remotely so they can update
their applications on the fly. Others do a mixture of both.

If your intention is to bake the binary into modules resources/assets at all then it would be best to place
it in one of the following locations

- If you're using the kotlin.jvm plugin place it in `src/main/resources`
- If you're using the kotlin.multiplatform plugin place it in `src/commonMain/resources`
- If you're using any of the android plugins place it in `src/main/assets`, you can also place different binaries in variant directories
if you want to slightly different interfaces for different variants

If your intention is to only ever download a remote binary then place the binary in `src/main/wasm`, as this will prevent
it leaking into your compiled artifacts.

Here's an example of a configuration for a wasm binary will be baked into the module

```kotlin
chasm {
    modules {
        create("FibonacciService") {
            binary = layout.projectDirectory.file("src/main/assets/fibonacci.wasm")
            packageName = "com.test.chasm"
        }
    }
}
```

Given the above configuration the plugin will then read the binary found at `src/main/assets/fibonacci.wasm` and generate an
interface and implementation from its metadata, for example

```kotlin
package com.test.chasm

import kotlin.Int

public interface FibonacciService {
  public fun fibonacci(p0: Int): Int
}
```

# Module Configuration

Each module declared in the extensions DSL can be individually configured, the following configuration options are available:

### `binary: File`

A file pointing to the wasm binary the codegen should use to generate the kotlin interface.

### `packageName: String`

The package name for each of the code generated files

### `interfaceVisibility: InterfaceVisibility`

default = `InterfaceVisibility.PUBLIC`

Controls whether the generated service interface is `public` or `internal`.

### `factoryVisibility: FactoryVisibility`

default = `FactoryVisibility.PUBLIC`

Controls whether the generated top-level factory is `public` or `internal`. A
public factory requires a public interface.

### `implementationVisibility: ImplementationVisibility`

default = `ImplementationVisibility.PRIVATE`

Controls whether the generated implementation class is `private`, `internal`,
or `public`, independently of the factory visibility. A public implementation
requires a public interface.

### `initializers: Set<String>`

This property takes a set of strings, each string should be the name of a function appearing in the wasm binary. Each initializer
function will be called once and only once on instantiation of the module.


## Function configuration

Each function within a module is configurable through the Gradle plugin extension you can specify parameter names and String
encoding strategies.

### Configuring parameters

For example say you have the following wasm function:

```wat
   (func $multiple_param_function (export "multiple_param_function") (param i32 f64) (result f64)
     local.get 0
     f64.convert_i32_s
     local.get 1
     f64.mul
   )
```

You can now configure the names of the params through the gradle extension

```kotlin
chasm {
    modules {
        create("FooService") {
            function("multiple_param_function") {
                intParam("a")
                doubleParam("b")
                doubleReturnType()
            }
        }
    }
}
```

### Configuring string encoding

For example say you have a function in your wasm module which returns a string encoded in two integers:

```wat
   (func $string_function (export "string_function") (result i32 i32)
     i32.const 1
     i32.const 18
   )
```

You can now tell the codegen to produce a string by providing a function definition in the gradle plugin extension

```kotlin
chasm {
    modules {
        create("FooService") {
            function("string_function") {
                stringReturnType()
            }
        }
    }
}
```

Different compilers use different strategies to encode strings into memory, the codegen supports the following strategies:

```kotlin
enum class StringEncodingStrategy {
    /**
     * The pointer and length of the string are encoded in two I32s
     */
    POINTER_AND_LENGTH,

    /**
     * The pointer of the string is encoded in an I32 and end of the String is the first null byte
     * encountered after that pointer
     */
    NULL_TERMINATED,

    /**
     * The pointer of the string is encoded in an I32 and length of the string is encoded in an integer (4 bytes)
     * found at that pointer with the bytes of the string following
     */
    LENGTH_PREFIXED,

    /**
     * The pointer and length of the string are encoded in a single I64
     */
    PACKED_POINTER_AND_LENGTH,
}
```

By default codegen will assume pointer and length encoding, but the encoding can optionally given in the configuration

```kotlin
chasm {
    modules {
        create("FooService") {
            function("string_function") {
                stringReturnType(StringEncodingStrategy.NULL_TERMINATED)
            }
        }
    }
}
```

## Codegen config

You can control the output of the codegen using the [CodegenConfig](../chasm-gradle-plugin/src/main/kotlin/io/github/charlietap/chasm/gradle/CodegenConfig.kt) object

```kotlin
chasm {
    modules {
        create("") {
            binary = ...
            packageName = ...
            codegenConfig = CodegenConfig(
                generateTypesafeGlobalProperties = true,
                runtime = CodegenRuntime.CHASM,
                wasi = WasiLinking.Automatic(),
            )
        }
    }
}
```

### `runtime: CodegenRuntime`

default = `CodegenRuntime.PORTABLE_VM`

Controls the runtime API targeted by the generated module bindings.
`PORTABLE_VM` supports every plugin target through the VM abstraction. `CHASM`
generates directly against Chasm's embedding API and supports JVM, Android, and
Kotlin/Native targets, but not Kotlin/JS or Kotlin/Wasm JS.

### `wasi: WasiLinking`

default = `WasiLinking.Disabled`

Controls automatic WASI host linking. `Automatic` detects supported WASI
imports required by the configured binary. Currently, it detects imports from
`wasi_snapshot_preview1`, adds the `system1` dependency, and generates a
`WasiConfig` factory parameter only when the binary contains matching imports:

```kotlin
val service = fooService(
    binary,
    wasiConfig = WasiConfig(
        preopens = listOf(PreopenDirectory(hostPath = filesDir.path, guestPath = "/data")),
    ),
)
```

The parameter defaults to `WasiConfig()`, which gives the module no files, no
arguments and no environment, and discards what it prints.

`Automatic` has two options:

- `initialize`, on by default. When the module exports `_initialize`, the
  factory calls it once before any other initializer and leaves it out of the
  interface. Turn it off to get it as an ordinary function you call yourself.
- `generateExitCode`, off by default. Adds `val exitCode: Int?` to the
  interface, which is `null` until the module calls `proc_exit`.

Explicit `CodegenImport` values take precedence over matching
automatic imports, allowing individual WASI functions to be overridden.

Preview 1 linking requires `CodegenRuntime.CHASM` and supports the same
targets. Merely enabling the
option for a module without Preview 1 imports does not alter its generated
factory API.

### `generateSuspendingFactories: Boolean`

default = false

Applies to `CodegenRuntime.PORTABLE_VM`: when set the factory for that module suspends. Factories generated for
`CodegenRuntime.CHASM` always suspend, because creating a module and instance suspends on every engine. This can be
configured independently for each module.

### `generateTypesafeGlobalProperties: Boolean`

default = false

When set chasm will generate properties for globals in the interface it generates, if the global is mutable then chasm will generate a var
else it will create a val.

For example the following wat

```wat
    (global $mutable_global (export "mutable_global") (mut i32) (i32.const 117))
    (global $immutable_global (export "immutable_global") i32 (i32.const 117))
```

will become

```kotlin
  var mutableGlobal: Int
  val immutableGlobal: Int
```

## Generating bindings without the plugin

The plugin's code generation is published on its own as `io.github.charlietap.chasm:tooling-bindgen`, for build tools
that drive it themselves. It takes the module's exports as Chasm describes them, which its `moduleInfo` reads from
the binary, and the same options the plugin's DSL sets, and returns the generated files:

```kotlin
val info = moduleInfo(binary, ModuleConfig(decodedCustomSections = setOf(CustomSection.Name))).expect("Failed to decode")
val files = BindingGenerator().generate(
    info,
    BindingOptions(interfaceName = "ExampleService", packageName = "com.example"),
)
files.forEach { file -> file.writeTo(outputDirectory) }
```
