(module
  (type $pair (struct (field i32) (field i32)))
  (type $unary (func (param i32) (result i32)))
  (tag $failure (param i32))
  (tag $other)
  (memory 1)
  (global $counter (mut i32) (i32.const 0))
  (global $handle (mut funcref) (ref.null func))
  (table $functions 2 funcref)
  (elem $declared func $first)
  (data $bytes "chasm")

  (func $first (param i32) (result i32)
    (local.get 0))

  (func $second (param i32) (result i32)
    (i32.add (local.get 0) (i32.const 1))))
