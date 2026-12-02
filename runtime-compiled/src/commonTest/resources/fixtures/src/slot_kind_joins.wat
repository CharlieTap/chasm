(module
  (func $keep (param f32) (result f32)
    (local.get 0))

  (func (export "bits_first") (param i32 f32) (result f32)
    (local $joined f32)
    (if (local.get 0)
      (then (local.set $joined (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get 1)) (i32.const 1)))))
      (else (local.set $joined (f32.add (local.get 1) (f32.const 1)))))
    (f32.mul (local.get $joined) (f32.const 2)))

  (func (export "bits_last") (param i32 f32) (result f32)
    (local $joined f32)
    (if (i32.eqz (local.get 0))
      (then (local.set $joined (f32.add (local.get 1) (f32.const 1))))
      (else (local.set $joined (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get 1)) (i32.const 1))))))
    (f32.mul (local.get $joined) (f32.const 2)))

  (func (export "wide_bits_first") (param i32 f64) (result f64)
    (local $joined f64)
    (if (local.get 0)
      (then (local.set $joined (f64.reinterpret_i64 (i64.add (i64.reinterpret_f64 (local.get 1)) (i64.const 1)))))
      (else (local.set $joined (f64.add (local.get 1) (f64.const 1)))))
    (f64.mul (local.get $joined) (f64.const 2)))

  (func (export "wide_bits_last") (param i32 f64) (result f64)
    (local $joined f64)
    (if (i32.eqz (local.get 0))
      (then (local.set $joined (f64.add (local.get 1) (f64.const 1))))
      (else (local.set $joined (f64.reinterpret_i64 (i64.add (i64.reinterpret_f64 (local.get 1)) (i64.const 1))))))
    (f64.mul (local.get $joined) (f64.const 2)))

  (func (export "unknown_read") (param i32 f32) (result f32)
    (local $joined f32)
    (local $copy f32)
    (if (local.get 0)
      (then (local.set $joined (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get 1)) (i32.const 1)))))
      (else (local.set $joined (f32.add (local.get 1) (f32.const 1)))))
    (local.set $copy (local.get $joined))
    (f32.add (call $keep (local.get $joined)) (local.get $copy)))

  (func (export "loop_carried") (param i32 f32) (result f32)
    (local $carried f32)
    (local.set $carried (local.get 1))
    (block $done
      (loop $next
        (local.set $carried (f32.add (local.get $carried) (f32.const 1)))
        (br_if $done (i32.eqz (local.get 0)))
        (local.set 0 (i32.sub (local.get 0) (i32.const 1)))
        (local.set $carried (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get $carried)) (i32.const 1))))
        (br $next)))
    (local.get $carried))

  (func $keep_reference (param externref) (result externref)
    (local.get 0))

  (func (export "pinned_object") (param i32 f32) (result f32)
    (drop (call $keep_reference (ref.null extern)))
    (f32.mul
      (if (result f32) (local.get 0)
        (then (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get 1)) (i32.const 1))))
        (else (f32.add (local.get 1) (f32.const 1))))
      (f32.const 2))))
