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

internal interface FibonacciService {
    public fun fibonacci(p0: Int): Int
}
```

It also generates a factory, a function that creates the interface from the bytes of the binary. Creating it takes time,
so the factory suspends:

```kotlin
val service = fibonacciService(bytes)

service.fibonacci(10)
```

# Module Configuration

Each module declared in the extensions DSL can be individually configured, the following configuration options are available:

### `binary: File`

A file pointing to the wasm binary the codegen should use to generate the kotlin interface.

### `packageName: String`

The package name for each of the code generated files

### `interfaceVisibility: InterfaceVisibility`

default = `InterfaceVisibility.INTERNAL`

Controls whether the generated interface, and the function that creates it, are `public` or `internal`.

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

### `generateTypesafeMemoryProperties: Boolean`

default = false

When set chasm will generate a property for each exported memory in the interface it generates, see [Memory](#memory).

### `wasi: WasiLinking`

default = `WasiLinking.Automatic()`

Controls who provides the WASI Preview 1 functions a binary imports. With `Automatic` chasm provides them through the
`system1` library, and the generated factory takes a `WasiConfig`:

```kotlin
val game = gameService(
    bytes,
    imports,
    wasiConfig = WasiConfig(
        preopens = listOf(PreopenDirectory(hostPath = savesPath, guestPath = "saves")),
    ),
)
```

The parameter defaults to `WasiConfig()`, which gives the module no files, no
arguments and no environment, and discards what it prints. Binaries that don't import WASI functions don't get the
parameter.

`Automatic` has two options:

- `initialize`, on by default. When the module exports `_initialize`, the
  factory calls it once before any other initializer and leaves it out of the
  interface. Turn it off to get it as an ordinary function you call yourself.
- `generateExitCode`, off by default. Adds `val exitCode: Int?` to the
  interface, which is `null` until the module calls `proc_exit`.

With `Disabled` the WASI functions become ordinary [imports](#imports) that you provide.

### `allocator: ExportedAllocator`

The names of the functions the module exports to allocate and free memory. Chasm needs them to pass strings into the
module:

```kotlin
allocator = ExportedAllocator("malloc", "free")
```

### `stacktraces: Boolean`

default = false

When set, errors thrown by the module include a wasm stack trace. In a browser the browser decides what the error
contains.

### `ignoredExports: Set<String>`

This property takes a set of strings, each string should be the name of an export to leave out of the interface.

### `initializers: Set<String>`

This property takes a set of strings, each string should be the name of a function appearing in the wasm binary. Each initializer
function will be called once and only once on instantiation of the module.


## Function configuration

Each exported function within a module is configurable through the Gradle plugin extension you can specify parameter names and String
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
            exports {
                function("multiple_param_function") {
                    intParam("a")
                    doubleParam("b")
                    doubleReturnType()
                }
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
            exports {
                function("string_function") {
                    stringReturnType()
                }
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
            exports {
                function("string_function") {
                    stringReturnType(StringEncodingStrategy.NULL_TERMINATED)
                }
            }
        }
    }
}
```

### References

Functions that take or return garbage collected types or `externref` use `Any?` in Kotlin, or `Any` when the reference
can't be null. Functions that use `funcref` can't be generated. Use `referenceParam` and `referenceReturnType` to describe
them:

```kotlin
function("next") {
    referenceParam("node")
    referenceReturnType()
}
```

Compare references with `==` rather than `===`.

## Imports

A binary can import functions, which you write in Kotlin. The plugin generates an interface for them, nested inside
the module's own:

```kotlin
internal interface GameService {
    public fun newGame(playerName: String, seed: Long)

    public interface Imports {
        context(instance: GameService)
        public fun log(message: String)

        context(instance: GameService)
        public fun loadLevel(level: Int, buffer: Int, capacity: Int): Int
    }
}
```

Implement it and pass it to the factory. `instance` is the module that made the call, so an import can read and write
its memory:

```kotlin
internal class GameImports(
    private val levels: Map<Int, ByteArray>,
) : GameService.Imports {

    context(instance: GameService)
    override fun log(message: String) {
        println(message)
    }

    context(instance: GameService)
    override fun loadLevel(level: Int, buffer: Int, capacity: Int): Int {
        val bytes = levels.getValue(level)
        check(bytes.size <= capacity) { "Level $level is too large" }
        instance.memory.writeBytes(buffer, bytes)
        return bytes.size
    }
}

val game = gameService(bytes, GameImports(levels))
```

An exception thrown by an import reaches the code that called the module.

### Configuring imports

Parameter names and strings are configured in the same way as they are for exported functions:

```kotlin
chasm {
    modules {
        create("GameService") {
            imports {
                function("log") {
                    stringParam("message")
                }
                function("load_level") {
                    intParam("level")
                    intParam("buffer")
                    intParam("capacity")
                    intReturnType()
                }
            }
        }
    }
}
```

### Importing from several modules

Every wasm import names the module it comes from. When a binary imports from more than one, each gets its own interface
and `Imports` joins them together. Functions that share a name have the module's name added in front:

```kotlin
internal interface Mixer {
    public fun run()

    public interface Imports : Audio, Video

    public interface Audio {
        context(instance: Mixer)
        public fun audioWrite(sample: Int)

        context(instance: Mixer)
        public fun flush()
    }

    public interface Video {
        context(instance: Mixer)
        public fun videoWrite(frame: Int)
    }
}
```

You can implement them separately and combine them:

```kotlin
internal class MixerImports(
    audio: Mixer.Audio,
    video: Mixer.Video,
) : Mixer.Imports,
    Mixer.Audio by audio,
    Mixer.Video by video
```

To configure a function whose name is shared, say which module it comes from:

```kotlin
imports {
    function("write", module = "audio") {
        intParam("sample")
    }
    function("write", module = "video") {
        intParam("frame")
    }
}
```

### Limitations

- Only functions can be imported. Memories, tables, globals and tags can't, and neither can functions that use
  vectors.
- An import can take strings but can't return one, and `freeAfterCall` can't be used on its parameters.
- An import can't be called by the wasm start section, because the instance doesn't exist yet.
- On Android, the JVM and native targets the factory works on a background thread, so an import called by `_initialize`
  runs there.

Anything the plugin can't generate is logged as an error during the build and left out.

## Memory

With `generateTypesafeMemoryProperties` each exported memory becomes a property of type
[Memory](../bindgen/src/commonMain/kotlin/io/github/charlietap/chasm/bindgen/Memory.kt), which reads and writes numbers,
strings and bytes:

```kotlin
val level = ByteArray(64)
game.memory.readBytes(level, memoryPointer = game.map(), bytesToRead = 64)
```

Reads and writes copy between the module's memory and your own. To copy inside the module's memory use `copy`, or `move`
when the two ranges overlap.

## Platforms

| Platform | How the module runs |
|---|---|
| Android, JVM | Compiled by chasm the first time it's created, then loaded from a cache |
| iOS, macOS, Linux, Windows | Chasm's interpreter |
| Browser, Node | The WebAssembly engine built into the platform |

The cache is kept in the application's code cache directory on Android. On the JVM it's a `chasm` directory inside the
user's cache directory:

| System | Directory |
|---|---|
| macOS | `~/Library/Caches/chasm` |
| Windows | `%LOCALAPPDATA%\chasm` |
| Linux | `~/.cache/chasm` |

In a browser, a directory given to `WasiConfig` can only be open in one tab at a time. The factory throws in a second
tab.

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
