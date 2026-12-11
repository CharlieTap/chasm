(module $fused_fixture
  (type $inner (struct (field i32)))
  (type $outer (struct (field (ref null $inner))))

  (func $outer_null (export "outer_null") (result i32)
    (local $chain (ref null $outer))
    local.get $chain
    struct.get $outer 0
    struct.get $inner 0)

  (func $inner_null (export "inner_null") (result i32)
    (local $chain (ref null $outer))
    ref.null $inner
    struct.new $outer
    local.set $chain
    local.get $chain
    struct.get $outer 0
    struct.get $inner 0)

  (func $cast_fails (export "cast_fails") (result i32)
    (local $value anyref)
    i32.const 1
    ref.i31
    local.set $value
    local.get $value
    ref.cast (ref null $inner)
    struct.get $inner 0)

  (func $cast_null (export "cast_null") (result i32)
    (local $value anyref)
    local.get $value
    ref.cast (ref null $inner)
    struct.get $inner 0)
)
