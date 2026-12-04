(module
  (type $inner (struct (field i32)))
  (type $outer (struct (field (ref $inner)) (field i32)))
  (type $list (array (ref $outer)))
  (global $list (ref $list)
    (array.new_fixed $list 2
      (struct.new $outer (struct.new $inner (i32.const 7)) (i32.const 1))
      (struct.new $outer (struct.new $inner (i32.const 9)) (i32.const 2))))
  (func (export "inner") (param i32) (result i32)
    (struct.get $inner 0 (struct.get $outer 0 (array.get $list (global.get $list) (local.get 0)))))
  (func (export "same") (result i32)
    (ref.eq (array.get $list (global.get $list) (i32.const 0)) (array.get $list (global.get $list) (i32.const 1)))))
