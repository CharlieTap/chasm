(module
  (import "env" "first" (memory $first 1))
  (import "env" "second" (memory $second 1))
  (data (memory $first) (i32.const 0) "aaaa")
  (data (memory $second) (i32.const 2) "bb")
  (data (memory $first) (i32.const 3) "c")
  (func (export "read") (param i32) (result i32) (i32.load8_u $first (local.get 0))))
