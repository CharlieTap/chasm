(module
  (type $bytes (array (mut i8)))
  (global $large (mut (ref null $bytes)) (array.new_default $bytes (i32.const 1024))))
