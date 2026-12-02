(module
  (import "env" "pair" (func $pair (param i32 i32) (result i32)))
  (import "env" "triple" (func $triple (param i32 i32 i32) (result i32 i32 i32 i32)))
  (import "env" "nothing" (func $nothing))
  (tag $failure (param i32))

  (func $local (param i32) (result i32)
    (local.get 0))

  (func (export "mixed") (param i32) (result i32)
    (drop (call $local (local.get 0)))
    (drop (call $pair (local.get 0) (local.get 0)))
    (call $triple (local.get 0) (local.get 0) (local.get 0))
    (drop) (drop) (drop) (drop)
    (i32.const 0))

  (func (export "counter") (param $n i32) (result i32)
    (local $index i32)
    (local $once i32)
    (local.set $once (local.get $n))
    (block $done
      (loop $next
        (br_if $done (i32.ge_u (local.get $index) (local.get $n)))
        (local.set $index (i32.add (local.get $index) (i32.const 1)))
        (br $next)))
    (i32.add (local.get $index) (local.get $once)))

  (func (export "uninitialised") (param i32) (result i32)
    (local $unset i32)
    (i32.add (local.get 0) (local.get $unset)))

  (func (export "nothing_bridged")
    (call $nothing))

  (func (export "tail_and_throw") (param i32) (result i32)
    (if (local.get 0)
      (then (throw $failure (local.get 0))))
    (return_call $local (local.get 0))))
