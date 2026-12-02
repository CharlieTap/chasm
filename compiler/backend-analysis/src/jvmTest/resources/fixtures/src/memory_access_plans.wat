(module
  (memory 1)

  (func (param $p i32) (result i32)
    (i32.load (i32.const 16))
    (i32.load (i32.const 70000))
    (i32.add)
    (i32.load (local.get $p))
    (i32.add)
    (i32.load (local.get $p))
    (i32.add)))
