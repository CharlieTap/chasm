(module $access_fixture
  (memory $first 1)
  (memory $second 2)

  (func (export "load8_s") (param $address i32) (result i32)
    local.get $address
    i32.load8_s offset=3)

  (func (export "load8_u") (param $address i32) (result i32)
    local.get $address
    i32.load8_u offset=3)

  (func (export "load16_s") (param $address i32) (result i32)
    local.get $address
    i32.load16_s offset=3)

  (func (export "load16_u") (param $address i32) (result i32)
    local.get $address
    i32.load16_u offset=3)

  (func (export "load32") (param $address i32) (result i32)
    local.get $address
    i32.load offset=3)

  (func (export "load64") (param $address i32) (result i64)
    local.get $address
    i64.load offset=3)

  (func (export "store8") (param $address i32)
    local.get $address
    i32.const 1
    i32.store8 offset=3)

  (func (export "store16") (param $address i32)
    local.get $address
    i32.const 1
    i32.store16 offset=3)

  (func (export "store32") (param $address i32)
    local.get $address
    i32.const 1
    i32.store offset=3)

  (func (export "store64") (param $address i32)
    local.get $address
    i64.const 1
    i64.store offset=3)

  (func (export "load_immediate") (result i32)
    i32.const 65533
    i32.load16_u offset=2)

  (func (export "load_immediate_beyond_range") (result i32)
    i32.const -16
    i32.load offset=32)

  (func (export "load_high_offset") (param $address i32) (result i32)
    local.get $address
    i32.load offset=2147483648)

  (func (export "load_offset") (param $address i32) (result i32)
    local.get $address
    i32.load offset=32)

  (func (export "load_second_memory") (param $address i32) (result i32)
    local.get $address
    i32.load $second offset=3)

  (func (export "proven_beside_checked") (param $proven i32) (param $checked i32) (result i32)
    local.get $proven
    i32.load offset=8
    local.get $proven
    i32.load offset=4
    i32.add
    local.get $checked
    i32.load
    i32.add)
)
