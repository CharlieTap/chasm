(module
  (type $unary (func (param i32) (result i32)))
  (table 1 funcref)
  (elem (i32.const 0) func $double)

  (func $double (type $unary)
    (i32.mul (local.get 0) (i32.const 2)))

  (func (export "call_typed") (param i32 i32) (result i32)
    (call_indirect (type $unary) (local.get 0) (local.get 1))))
