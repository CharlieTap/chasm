(module
  (type $bytes (array (mut i8)))
  (tag $failure (export "failure") (param i32))

  (func (export "throw") (param $value i32)
    (throw $failure (local.get $value))))
