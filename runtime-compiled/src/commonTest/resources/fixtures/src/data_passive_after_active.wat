(module
  (memory 1)
  (data $active (i32.const 0) "ab")
  (data $passive "cd")
  (func (export "read_passive") (result i32)
    (memory.init $passive (i32.const 8) (i32.const 0) (i32.const 2))
    (i32.load8_u (i32.const 9))))
