(module
  (import "env" "observe" (func $observe (param i31ref)))

  (func (export "same") (param i32) (result i32)
    (ref.eq (ref.i31 (local.get 0)) (ref.i31 (local.get 0))))

  (func (export "signed") (param i32) (result i32)
    (i31.get_s (ref.i31 (local.get 0))))

  (func (export "unsigned") (param i32) (result i32)
    (i31.get_u (ref.i31 (local.get 0))))

  (func (export "make") (param i32) (result (ref i31))
    (ref.i31 (local.get 0)))

  (func (export "observe_twice") (param i32)
    (call $observe (ref.i31 (local.get 0)))
    (call $observe (ref.i31 (local.get 0)))))
