(module
  (type $unary (func (param i32) (result i32)))
  (type $binary (func (param i32 i32) (result i32)))
  (import "env" "host" (func $host (param i32) (result i32)))
  (memory 1)
  (table 2 funcref)
  (elem declare func $local)

  (func $local (type $unary)
    (local.get 0))

  (func $calls (param $x i32) (param $f (ref null $unary)) (result i32)
    (drop (call $local (local.get $x)))
    (drop (call $host (local.get $x)))
    (drop (call_indirect (type $unary) (local.get $x) (i32.const 0)))
    (drop (call_indirect (type $binary) (local.get $x) (local.get $x) (i32.const 1)))
    (drop (call_ref $unary (local.get $x) (local.get $f)))
    (return_call $local (local.get $x)))

  (func $restart (param $x i32) (result i32)
    (if (result i32) (local.get $x)
      (then (return_call $restart (i32.sub (local.get $x) (i32.const 1))))
      (else (i32.const 0))))

  (func $refresh_then_load (param $x i32) (result i32)
    (drop (call $host (local.get $x)))
    (i32.load (local.get $x)))

  (func $refresh_then_return (param $x i32) (result i32)
    (call $host (local.get $x))))
