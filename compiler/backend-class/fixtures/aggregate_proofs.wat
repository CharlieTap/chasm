(module
  (type $point (struct (field (mut i32))))

  (func $opaque (param (ref null $point)) (result (ref null $point))
    (local.get 0))

  (func (export "after_new") (result i32)
    (struct.get $point 0 (struct.new $point (i32.const 1))))

  (func (export "after_call") (param $p (ref null $point)) (result i32)
    (struct.get $point 0 (call $opaque (local.get $p)))))
