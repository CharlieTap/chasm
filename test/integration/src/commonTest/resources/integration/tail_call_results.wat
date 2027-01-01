(module
  (type $pair (func (param i32) (result i32 i64)))

  (elem declare func $pair)

  (func $pair (type $pair)
    (i32.add (local.get 0) (i32.const 1))
    (i64.const 7))

  (func (export "return_call") (type $pair)
    (return_call $pair (local.get 0)))

  (func (export "return_call_ref") (type $pair)
    (return_call_ref $pair (local.get 0) (ref.func $pair))))
