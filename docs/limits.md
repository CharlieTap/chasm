# Resource limits in Chasm

A guest module can ask for memory in three places: linear memory, tables, and
the GC heap. On its own, each grows until it reaches the maximum the module
declares, or until the host runs out of memory. When the guest is untrusted,
such as a plugin, the host can set tighter limits on the store the guest runs
in.

Limits belong to the store. Every instance in a store shares them, so give each
untrusted guest its own store.

```kotlin
val store = store(
    RuntimeConfig(
        limits = Limits(
            memory = MemoryLimits(
                linearMemory = 1024.pages,
                gcHeap = 64.MB,
                tables = 1.MB,
                onGrowthFailure = GrowthFailureStrategy.Trap,
            ),
        ),
    ),
)
```

Limits are part of the `RuntimeConfig` every engine takes. The interpreter
takes it when the store is created. A compiled module takes its limits at
compile time, and `store(module)` gives the store the limits the module was
compiled with; see [Ahead-of-time compilation](./aot.md#settings).

Sizes are `Bytes`, written with the extensions `bytes`, `KB`, `MB`, `GB` and
`pages`, such as `64.MB` or `1024.pages`. A kilobyte is 1,024 bytes and a page
is 64 KiB. A size cannot be negative.

Every limit defaults to `null`, which leaves that resource bounded only by the
module and the platform. An unset `stack` still has a cap; see
[Stack](#stack).

| Limit             | Bounds                                                   | When a guest exceeds it                                         |
|-------------------|----------------------------------------------------------|-----------------------------------------------------------------|
| `linearMemory`    | each linear memory, in whole 64 KiB pages                | `memory.grow` returns -1                                        |
| `tables`          | each table, at eight bytes per element                   | `table.grow` returns -1                                         |
| `gcHeap`          | what the store's GC heap holds (see [GC heap](#gc-heap)) | the allocation or the call traps with `GuestHeapOutOfMemory`    |
| `stack`           | the stack of each call                                   | the call traps with `CallStackExhausted`                        |
| `onGrowthFailure` | —                                                        | `Trap` turns a failed `memory.grow` or `table.grow` into a trap |

## Linear memory

`linearMemory` caps every linear memory in the store. A memory can grow to the
smaller of this cap and the maximum its module declares. The cap counts whole
pages: a size that is not a multiple of 64 KiB is rounded down.

- Instantiating a module that defines a memory whose initial size exceeds the
  cap fails with `MemoryLimitExceeded`. The module leaves nothing behind in the
  store. A compiled module that defines such a memory fails to compile instead.
- `memory.grow` past the cap returns -1, as it does past a declared maximum.
- Creating a memory with `memory` whose minimum exceeds the cap throws
  `IllegalArgumentException`, and the store holds no new memory afterwards.
- Growth requested by the host, through `growMemory` or from a host function,
  is subject to the same cap and returns -1 when it fails.

The cap applies to each memory separately. A module with several memories can
therefore hold up to the cap multiplied by its number of memories.

## Tables

`tables` caps every table in the store, with the same rules as linear memory.
Every element counts as eight bytes, and a size that is not a multiple of eight
is rounded down. A module that defines a table whose initial size exceeds the
cap fails to instantiate with `TableLimitExceeded`, `table` throws
`IllegalArgumentException` for such a table, and `table.grow` past the cap
returns -1.

## GC heap

`gcHeap` caps the store's GC heap: the structs, arrays, and exceptions of
every instance in it. A guest that goes past the cap traps with
`GuestHeapOutOfMemory`. What is measured, and when the trap arrives, depends
on the engine.

### On the interpreter

The cap holds at every allocation. It counts the storage the heap has
reserved, not only live objects: small objects are placed in 16 KiB pages,
and collection makes freed space reusable without giving it back. Chasm
collects before it refuses an allocation. Every field and array element
occupies eight bytes, packed `i8` and `i16` values included; see
[the GC documentation](./gc.md#heap-limit).

### In compiled modules

In modules compiled to class files or to DEX, the cap counts the objects the
store still reaches, and Chasm checks it around the calls the host makes.

- An allocation larger than `gcHeap` on its own traps at once.
- Otherwise a running call is never interrupted. While it runs the guest may
  allocate past `gcHeap`, and the JVM or ART reclaims what the guest drops.
- When a call the host made returns, Chasm checks what the store still
  reaches. If that is more than `gcHeap`, the call fails with
  `GuestHeapOutOfMemory`. The guest has already run to the end: its writes to
  memories, globals and tables stand, and so do the host functions it called.
  Its results are not returned, and the reference result slots of an
  `invokeUnboxed` call are set to `null`.
- The same check runs before a call starts whenever the store may be over
  its cap, and a store that is over its cap refuses the call. The call after
  a failed return is the exception; see below.
- A call that a host function makes back into the guest is part of the call
  it runs under and is not checked on its own.

The guarantee is therefore about calls that succeed: after every call that
returns successfully to the host, the store reaches no more than `gcHeap`.
A store can be over its cap while a call runs, inside a host function, after
a call that failed, and straight after instantiation.

Instantiation does not check the total. Constant initializers and a start
function allocate against the cap, and a single allocation larger than
`gcHeap` fails the instantiation, but a module that sets up more than `gcHeap`
in total instantiates and then has its first call refused, before the guest
has had a chance to release anything. Set `gcHeap` above what the module
holds once it is instantiated.

A call that never returns is not bounded by `gcHeap`. Bound its running time
with fuel or interrupts. If the process itself runs out of memory during a
call, that call also fails with `GuestHeapOutOfMemory`.

After a call fails at its return, the store is still usable, and the next
call runs so that the guest can release what it holds. That call is checked
when it returns. If the host allocates into the store first, calls are
refused until the store is back under its cap. To get it there, clear the
guest's references from the host, for example by writing `null` to its
globals or tables, and call again.

Objects are sized as the compiled engine stores them, which differs from the
interpreter; see [the GC documentation](./gc.md#in-compiled-modules). The
same `gcHeap` admits a different number of objects on each engine.

A module compiled without `gcHeap` has no cap and pays nothing for one.

### What is counted

On every engine the cap covers guest objects reachable from the store's
globals, tables and element segments, and from an exception that is pending
or leaving a call. In compiled modules the references passed to a call and
returned from it count for that call.

In compiled modules the cap does not count:

- Kotlin values the guest holds as `externref`.
- Guest objects that only the host still references, such as a struct a call
  returned and the guest no longer points to.
- Objects of another store.

Chasm measures a compiled store only once more has been allocated in the
store than the room it had left. Handing an object back to the guest is not an
allocation. A host that keeps guest objects and later passes them back, as
arguments, as results of host functions, or by writing them into globals,
tables, structs or arrays, can take the store over its cap until the next
measurement finds them.

## Stack

`stack` caps the stack of each call the host makes into the store. A call that
would push it past the cap traps with `CallStackExhausted`, which is how
runaway recursion ends.

On the interpreter, the stack holds the parameters, locals and operands of
every active Wasm function, eight bytes each, plus a small record per call.
A call made from inside a host function gets a stack of its own with the same
cap. Chasm never lets a stack exceed 256 MiB, so `null`, or a larger value, has
the effect of 256 MiB.

Compiled code, from class files and from DEX, runs on the calling thread's
stack. Each call, other than to a small leaf function, is charged an estimate
of its frame's size in 32-byte units, and a call
that takes the total past `stack` traps. The total is also capped at three
quarters of a 1 MiB thread stack, whatever `stack` is set to.

`stack` defaults to `null` on every platform. On Android an unset `stack` caps
the stack at 16 MiB, which keeps a runaway guest well inside a default app
heap. For linking compiled modules, an unset `stack` and an explicit `16.MB` are
different settings; see [Ahead-of-time compilation](./aot.md#settings).

## Trapping on grow failure

The WebAssembly specification says a failed `memory.grow` or `table.grow`
returns -1, and Chasm does so by default. Many guests cannot recover from that:
their allocator aborts or executes `unreachable`, and the host sees a trap that
says nothing about the limit.

With `onGrowthFailure = GrowthFailureStrategy.Trap`, a failed `memory.grow` or
`table.grow` in guest code traps with `MemoryGrowFailed` or `TableGrowFailed`
instead, and the trap reports `TrapReason.MEMORY_GROW_FAILED` or
`TrapReason.TABLE_GROW_FAILED`. Growth requested by the host still returns
-1, so the host can handle it.

## After a limit is hit

A trap ends the call, not the store. The host can discard the store, or
release the guest's references, through a guest function that drops them or
by writing `null` to its globals and tables, and call into it again. On the
interpreter the host can also collect first.

## What limits do not cover

Store limits bound what a guest allocates in Chasm's own structures. They are
not a bound on total process memory. They do not count:

- Kotlin values the host passes to a guest as `externref`.
- Data and element segments, whose size is fixed by the module binary.
- Temporary copies made while a memory, table, or heap grows.
- In compiled modules, guest objects that only the host references; see
  [GC heap](#what-is-counted).

Running time is bounded separately: fuel and interrupts, configured with
`Limits.cpu` and `RuntimeConfig.interrupts`, stop long-running code. With
`cpu = CpuLimits.Metered(10_000_000.fuel)` the store starts with that much
fuel, and `addFuel(store, amount)` tops it up.
