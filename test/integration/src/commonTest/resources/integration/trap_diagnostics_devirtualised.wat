(module $devirtualised_fixture
  (type $unary (func (param i32) (result i32)))
  (type $same (func (param i32) (result i32)))
  (type $nullary (func (result i32)))

  (table $closed 4 funcref)
  (elem (table $closed) (i32.const 0) func $divide $divide_same $constant)

  (table $open (export "open") 4 funcref)
  (elem (table $open) (i32.const 0) func $divide $divide_same $constant)

  (func $divide (type $unary) (param $value i32) (result i32)
    i32.const 1
    local.get $value
    i32.div_s)

  (func $divide_same (type $same) (param $value i32) (result i32)
    i32.const 1
    local.get $value
    i32.div_u)

  (func $constant (type $nullary) (result i32)
    i32.const 0)

  (func (export "dispatch") (param $selector i32) (param $value i32) (result i32)
    local.get $value
    local.get $selector
    call_indirect $closed (type $unary))

  (func (export "dispatch_open") (param $selector i32) (param $value i32) (result i32)
    local.get $value
    local.get $selector
    call_indirect $open (type $unary))
)
