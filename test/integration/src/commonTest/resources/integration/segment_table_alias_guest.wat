(module
  (import "owner" "table" (table $first 4 funcref))
  (import "owner" "table" (table $second 4 funcref))
  (func $a (result i32) (i32.const 1))
  (func $b (result i32) (i32.const 2))
  (func $c (result i32) (i32.const 3))
  (elem (table $first) (i32.const 0) func $a $a $a)
  (elem (table $second) (i32.const 1) func $b)
  (elem (table $first) (i32.const 2) func $c))
