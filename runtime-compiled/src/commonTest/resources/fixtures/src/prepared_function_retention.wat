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
    local.get $tag))
