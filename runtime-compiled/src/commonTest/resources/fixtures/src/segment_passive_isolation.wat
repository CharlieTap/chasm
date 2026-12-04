(module
  (memory 1)
  (data $passive "cd")
  (func (export "drop") (data.drop $passive))
  (func (export "init") (result i32)
    (memory.init $passive (i32.const 0) (i32.const 0) (i32.const 2))
    (i32.load8_u (i32.const 1))))
