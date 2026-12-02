(module
  (func (export "overwritten_conflict") (param i32 f32) (result f32)
    (local $joined f32)
    (if (local.get 0)
      (then (local.set $joined (f32.reinterpret_i32 (i32.add (i32.reinterpret_f32 (local.get 1)) (i32.const 1)))))
      (else (local.set $joined (f32.add (local.get 1) (f32.const 1)))))
    (local.set $joined (f32.const 2))
    (local.get $joined)))
