(module
  (import "owner" "memory" (memory 1))
  (import "owner" "table" (table 4 funcref))
  (func $pending (result i32)
    (memory.init $only (i32.const 16) (i32.const 0) (i32.const 2))
    (i32.load8_u (i32.const 17)))
  (elem (i32.const 0) $pending)
  (elem (i32.const 3) $pending $pending)
  (data $only (i32.const 0) "ab"))
