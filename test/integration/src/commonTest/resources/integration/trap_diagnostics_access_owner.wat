(module $access_owner
  (memory 2)

  (func (export "load") (param $address i32) (result i32)
    local.get $address
    i32.load offset=3)
)
