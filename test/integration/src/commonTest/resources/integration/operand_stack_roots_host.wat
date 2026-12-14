(module
  (type $box (struct (field i32)))
  (type $longs (array (mut i64)))

  (import "host" "callback" (func $callback))

  (func $noop)

  (func $survives (param anyref) (result i32)
    (ref.test (ref $box) (local.get 0)))

  (func (export "churn") (param $rounds i32)
    (loop $again
      (drop (array.new $longs (i64.const 0) (i32.const 256)))
      (br_if $again (local.tee $rounds (i32.sub (local.get $rounds) (i32.const 1))))))

  (func (export "host_call_after_call") (result i32)
    (call $noop)
    (struct.new $box (i32.const 7))
    (call $callback)
    (call $survives))
)
