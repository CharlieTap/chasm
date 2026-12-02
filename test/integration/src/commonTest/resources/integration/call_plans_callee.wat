(module
  (type $unary (func (param i32) (result i32)))
  (import "a" "calls" (table 3 funcref))
  (elem (i32.const 1) func $quadruple)

  (func $quadruple (type $unary)
    (i32.mul (local.get 0) (i32.const 4))))
