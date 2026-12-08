(module
  (type $bytes (array (mut i8)))
  (type $chars (array (mut i16)))
  (type $ints (array (mut i32)))
  (type $longs (array (mut i64)))
  (type $floats (array (mut f32)))
  (type $doubles (array (mut f64)))
  (type $anys (array (mut anyref)))
  (tag $failure (export "failure") (param i32))

  (func (export "throw") (param $value i32)
    (throw $failure (local.get $value))))
