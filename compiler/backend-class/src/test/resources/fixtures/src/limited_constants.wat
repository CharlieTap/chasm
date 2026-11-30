(module
  (type $pair (struct (field i32) (field i32)))
  (type $bytes (array (mut i8)))
  (global $record (export "record") (ref $pair) (struct.new_default $pair))
  (global $buffer (export "buffer") (ref $bytes) (array.new_default $bytes (i32.const 8))))
