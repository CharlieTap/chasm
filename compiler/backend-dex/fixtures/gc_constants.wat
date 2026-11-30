(module
  (type $point (struct (field i32)))
  (type $bytes (array (mut i8)))
  (global $point (export "point") (ref $point) (struct.new $point (i32.const 7)))
  (global $pair (export "pair") (ref $bytes) (array.new_fixed $bytes 2 (i32.const 1) (i32.const 2)))
  (global $small (export "small") (ref i31) (ref.i31 (i32.const 3)))
  (global $buffer (export "buffer") (ref $bytes) (array.new_default $bytes (i32.const 8))))
