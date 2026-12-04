(module
  (memory (export "memory") 1)
  (table (export "table") 4 funcref)
  (type $value (func (result i32)))
  (func (export "read") (param i32) (result i32) (i32.load8_u (local.get 0)))
  (func (export "call") (param i32) (result i32) (call_indirect (type $value) (local.get 0))))
