(module
  (type $unary (func (param i32) (result i32)))
  (import "env" "one" (func $one (param i32)))
  (import "env" "four" (func $four (param i32 i32 i32 i32)))
  (import "env" "nine" (func $nine (param i32 i32 i32 i32 i32 i32 i32 i32 i32) (result i32 i32)))
  (import "env" "mixed" (func $mixed (param i32 externref i64) (result externref i32)))
  (import "env" "record" (func $record (param i32)))
  (import "env" "reenter" (func $reenter (param i32) (result i32)))
  (import "env" "tail_target" (func $tail_target (param i32) (result i32)))
  (table $calls (export "calls") 3 funcref)
  (elem (table $calls) (i32.const 0) func $double $triple $wide)

  (func $double (type $unary)
    (i32.mul (local.get 0) (i32.const 2)))

  (func $triple (type $unary)
    (i32.mul (local.get 0) (i32.const 3)))

  (func $wide (param i64) (result i64)
    (local.get 0))

  (func (export "typed_hits") (param $n i32) (result i32)
    (local $sum i32)
    (block $done
      (loop $next
        (br_if $done (i32.eqz (local.get $n)))
        (local.set $sum (i32.add (local.get $sum) (call_indirect $calls (type $unary) (local.get $n) (i32.and (local.get $n) (i32.const 1)))))
        (local.set $n (i32.sub (local.get $n) (i32.const 1)))
        (br $next)))
    (local.get $sum))

  (func (export "typed_at") (param $index i32) (param $value i32) (result i32)
    (call_indirect $calls (type $unary) (local.get $value) (local.get $index)))

  (func (export "wrong_type_loop") (param $n i32) (result i32)
    (block $done
      (loop $next
        (br_if $done (i32.eqz (local.get $n)))
        (drop (call_indirect $calls (type $unary) (local.get $n) (i32.const 2)))
        (local.set $n (i32.sub (local.get $n) (i32.const 1)))
        (br $next)))
    (i32.const 0))

  (func (export "arities") (param $x i32) (result i32)
    (call $one (local.get $x))
    (call $four (local.get $x) (i32.add (local.get $x) (i32.const 1)) (i32.add (local.get $x) (i32.const 2)) (i32.add (local.get $x) (i32.const 3)))
    (call $nine
      (local.get $x) (i32.add (local.get $x) (i32.const 1)) (i32.add (local.get $x) (i32.const 2))
      (i32.add (local.get $x) (i32.const 3)) (i32.add (local.get $x) (i32.const 4)) (i32.add (local.get $x) (i32.const 5))
      (i32.add (local.get $x) (i32.const 6)) (i32.add (local.get $x) (i32.const 7)) (i32.add (local.get $x) (i32.const 8)))
    (i32.sub))

  (func (export "mixed") (param $reference externref) (result externref i32)
    (call $mixed (i32.const 7) (local.get $reference) (i64.const 9)))

  (func (export "record_loop") (param $n i32)
    (block $done
      (loop $next
        (br_if $done (i32.eqz (local.get $n)))
        (call $record (local.get $n))
        (local.set $n (i32.sub (local.get $n) (i32.const 1)))
        (br $next))))

  (func (export "outer") (param $x i32) (result i32)
    (call $record (local.get $x))
    (call $reenter (local.get $x)))

  (func (export "inner") (param $x i32) (result i32)
    (call $record (i32.add (local.get $x) (i32.const 100)))
    (i32.add (local.get $x) (i32.const 1)))

  (func (export "owned_tail") (param $x i32) (result i32)
    (call $record (i32.add (local.get $x) (i32.const 1)))
    (return_call $tail_target (i32.add (local.get $x) (i32.const 2)))))
