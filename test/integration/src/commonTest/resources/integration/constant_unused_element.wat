(module
  (type $bytes (array (mut i8)))
  (elem $unused (ref null $bytes) (item (array.new_default $bytes (i32.const 1048576))))
  (func (export "run") (result i32) (i32.const 1)))
