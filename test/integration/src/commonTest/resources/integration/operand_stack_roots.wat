(module
  (type $box (struct (field i32)))
  (type $longs (array (mut i64)))

  (tag $signal)

  (func $noop)

  (func $survives (param anyref) (result i32)
    (ref.test (ref $box) (local.get 0)))

  (func (export "allocation_after_call") (param $rounds i32) (result i32)
    (call $noop)
    (struct.new $box (i32.const 7))
    (loop $again
      (drop (array.new $longs (i64.const 0) (i32.const 256)))
      (br_if $again (local.tee $rounds (i32.sub (local.get $rounds) (i32.const 1)))))
    (call $survives))

  (func (export "allocation_after_catch") (param $rounds i32) (result i32)
    (block $caught
      (try_table (catch $signal $caught)
        (throw $signal)))
    (struct.new $box (i32.const 7))
    (loop $again
      (drop (array.new $longs (i64.const 0) (i32.const 256)))
      (br_if $again (local.tee $rounds (i32.sub (local.get $rounds) (i32.const 1)))))
    (call $survives))
)
