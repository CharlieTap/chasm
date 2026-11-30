(module
  (type $bytes (array (mut i8)))
  (type $node (struct (field (ref null $node)) (field (ref $bytes))))
  (type $wide (struct (field i64) (field i64) (field i64) (field i64) (field i64) (field i64) (field i64) (field i64)))
  (import "host" "reenter" (func $reenter))
  (import "host" "fail" (func $fail))
  (global $one (mut (ref null $bytes)) (array.new_default $bytes (i32.const 1)))
  (global $two (mut (ref null $bytes)) (array.new_default $bytes (i32.const 1)))
  (global $head (export "head") (mut (ref null $node)) (ref.null $node))
  (global $extern (export "extern") (mut externref) (ref.null extern))
  (table $i31s (export "i31s") 100000 i31ref)
  (tag $failure (export "failure") (param (ref null $node)))

  (func $retain (export "retain") (param $count i32) (param $length i32)
    (loop $continue
      (global.set $head
        (struct.new $node (global.get $head) (array.new_default $bytes (local.get $length))))
      (local.set $count (i32.sub (local.get $count) (i32.const 1)))
      (br_if $continue (local.get $count))))

  (func (export "release")
    (global.set $head (ref.null $node)))

  (func (export "clear")
    (global.set $one (ref.null $bytes))
    (global.set $two (ref.null $bytes)))

  (func (export "drop-array") (param $length i32)
    (drop (array.new_default $bytes (local.get $length))))

  (func (export "drop-wide")
    (drop (struct.new_default $wide)))

  (func (export "retain-around-host") (param $count i32) (param $length i32)
    (call $retain (local.get $count) (local.get $length))
    (call $reenter)
    (global.set $head (ref.null $node)))

  (func (export "retain-then-trap") (param $count i32) (param $length i32)
    (call $retain (local.get $count) (local.get $length))
    (unreachable))

  (func (export "chain") (param $count i32) (param $length i32) (result (ref null $node))
    (local $chain (ref null $node))
    (loop $continue
      (local.set $chain
        (struct.new $node (local.get $chain) (array.new_default $bytes (local.get $length))))
      (local.set $count (i32.sub (local.get $count) (i32.const 1)))
      (br_if $continue (local.get $count)))
    (local.get $chain))

  (func (export "churn") (param $count i32) (param $length i32)
    (loop $continue
      (drop (array.new_default $bytes (local.get $length)))
      (local.set $count (i32.sub (local.get $count) (i32.const 1)))
      (br_if $continue (local.get $count))))

  (func (export "retain-then-throw") (param $count i32) (param $length i32)
    (call $retain (local.get $count) (local.get $length))
    (throw $failure (global.get $head)))

  (func (export "retain-then-fail") (param $count i32) (param $length i32)
    (call $retain (local.get $count) (local.get $length))
    (call $fail))

  (func (export "pair") (param $count i32) (param $length i32) (result (ref null $node) (ref null $node))
    (call $retain (local.get $count) (local.get $length))
    (global.get $head)
    (global.get $head))

  (func (export "adopt") (param $node (ref null $node))
    (global.set $head (local.get $node)))

  (func (export "adopt-extern") (param $value externref)
    (global.set $extern (local.get $value))))
