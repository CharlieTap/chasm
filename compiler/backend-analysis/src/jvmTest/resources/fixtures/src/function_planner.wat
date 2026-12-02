(module
  (memory 1)

  (func (export "arithmetic") (param i32) (result i32)
    (local i32)
    (local.set 1 (i32.add (local.get 0) (i32.const 1)))
    (i32.mul (local.get 1) (local.get 1)))

  (func (export "load") (param i32) (result i32)
    (i32.load (local.get 0))))
