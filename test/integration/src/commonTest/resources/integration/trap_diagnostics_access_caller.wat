(module $access_caller
  (import "owner" "load" (func $load (param i32) (result i32)))
  (memory 1)

  (func (export "call_load") (param $address i32) (result i32)
    local.get $address
    call $load)
)
