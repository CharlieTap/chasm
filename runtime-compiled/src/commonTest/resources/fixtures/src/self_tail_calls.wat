(module
  (tag $failure (param i32))

  (func $countdown (export "countdown") (param $n i32) (param $sum i32) (result i32)
    (if (result i32) (i32.eqz (local.get $n))
      (then (local.get $sum))
      (else (return_call $countdown (i32.sub (local.get $n) (i32.const 1)) (i32.add (local.get $sum) (local.get $n))))))

  (func $guarded (export "guarded") (param $n i32) (param $sum i32) (result i32)
    (block $caught (result i32)
      (try_table (catch $failure $caught)
        (if (i32.eqz (local.get $n)) (then (throw $failure (local.get $sum))))
        (return_call $guarded (i32.sub (local.get $n) (i32.const 1)) (i32.add (local.get $sum) (local.get $n))))
      (unreachable))
    (i32.add (i32.const 1000))))
