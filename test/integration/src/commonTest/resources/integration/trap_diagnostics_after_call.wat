(module
  (memory 1)
  (func $nothing)
  (func (export "load_after_call") (param i32) (result i32)
    call $nothing
    (i32.add (local.get 0) (i32.const 1))
    (i32.add (local.get 0) (i32.const 2))
    (i32.add (local.get 0) (i32.const 3))
    i32.load
    i32.add
    i32.add))
