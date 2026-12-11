(module $alias_fixture
  (import "env" "memory" (memory $first 1))
  (import "env" "memory" (memory $second 1))

  (func (export "load_first") (param $address i32) (result i32)
    local.get $address
    i32.load $first offset=3)

  (func (export "load_second") (param $address i32) (result i32)
    local.get $address
    i32.load $second offset=3)
)
