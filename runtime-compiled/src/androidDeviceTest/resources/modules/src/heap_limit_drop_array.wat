(module
  (type $bytes (array (mut i8)))

  (func (export "drop-array") (param $length i32)
    (drop (array.new_default $bytes (local.get $length)))))
