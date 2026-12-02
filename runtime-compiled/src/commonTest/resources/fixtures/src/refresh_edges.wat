(module
  (memory 1)
  (tag $grown)

  (func $grow (result i32)
    (memory.grow (i32.const 1)))

  (func (export "caught_after_grow") (result i32)
    (block $caught
      (try_table (catch $grown $caught)
        (drop (call $grow))
        (throw $grown)))
    (i32.store (i32.const 70000) (i32.const 7))
    (i32.load (i32.const 70000)))

  (func $restart (export "restart_after_grow") (param $n i32) (result i32)
    (if (result i32) (i32.eqz (local.get $n))
      (then
        (i32.store (i32.const 70000) (i32.const 9))
        (i32.load (i32.const 70000)))
      (else
        (drop (call $grow))
        (return_call $restart (i32.sub (local.get $n) (i32.const 1)))))))
