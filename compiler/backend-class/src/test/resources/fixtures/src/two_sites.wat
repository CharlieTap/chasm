(module
  (func (export "divide_twice") (param i32 i32 i32) (result i32)
    local.get 0
    local.get 1
    local.get 2
    i32.div_s
    i32.div_s))
