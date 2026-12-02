(module
  (tag $failure (param i32 i64))

  (func $raise (param i32)
    (throw $failure (local.get 0) (i64.const 1)))

  (func (export "nested") (param i32) (result i32)
    (block $outer
      (try_table (catch_all $outer)
        (block $inner (result i32 i64)
          (try_table (catch $failure $inner)
            (call $raise (local.get 0)))
          (return (i32.const 0)))
        (drop)
        (return)))
    (i32.const 2))

  (func (export "referenced") (param i32) (result i32)
    (block $caught (result i32 i64 exnref)
      (try_table (catch_ref $failure $caught)
        (call $raise (local.get 0)))
      (return (i32.const 0)))
    (drop)
    (drop))

  (func $identity (param i32) (result i32)
    (local.get 0))

  (func (export "tail_in_region") (param i32) (result i32)
    (block $caught
      (try_table (catch_all $caught)
        (return_call $identity (local.get 0))))
    (i32.const 7)))
