(module
  (func $pair (export "pair") (param $value externref) (result externref i32)
    (local.get $value)
    (i32.const 7))

  (func (export "call_pair") (param $value externref) (result i32)
    (local $tag i32)
    local.get $value
    call $pair
    local.set $tag
    drop
    local.get $tag)

  (func (export "trap_with") (param $value externref) (result externref)
    unreachable)

  (func (export "require_second") (param $value externref) (param $required (ref extern)) (result externref)
    (local.get $value))

  (func (export "trap_or_return") (param $trap i32) (param $value externref) (result externref)
    (if (local.get $trap)
      (then unreachable))
    (local.get $value)))
