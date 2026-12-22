(module
  (memory 1)
  (data (i32.const 0) "\01\02\03\01\04\06\03\00")
  (data (i32.const 16) "\01\03\05")
  (data (i32.const 32) "\02\09")
  (func $identity (param $value i32) (result i32) (local.get $value))
  (func (export "run") (param $pc i32) (param $x i32) (result i64)
    (local $sum i64)
    (local $scale f32)
    (local $seen funcref)
    (loop $next
      (block $unknown
        (block $remember
          (block $escape
            (block $grow
              (block $branch
                (block $double
                  (block $add
                    (block $finish
                      (br_table $finish $add $double $branch $grow $escape $remember $unknown
                        (i32.load8_u (local.get $pc))))
                    (return
                      (i64.add
                        (i64.add (local.get $sum) (i64.trunc_sat_f32_s (local.get $scale)))
                        (i64.extend_i32_u (ref.is_null (local.get $seen))))))
                  (local.set $sum (i64.add (local.get $sum) (i64.extend_i32_s (local.get $x))))
                  (local.set $pc (i32.add (local.get $pc) (i32.const 1)))
                  (br $next))
                (local.set $x (i32.mul (local.get $x) (i32.const 2)))
                (local.set $pc (i32.add (local.get $pc) (i32.const 1)))
                (br $next))
              (local.set $pc (i32.add (local.get $pc) (i32.const 1)))
              (br_if $next (i32.and (local.get $x) (i32.const 1)))
              (local.set $sum (i64.mul (local.get $sum) (i64.const 3)))
              (br $next))
            (local.set $scale (f32.add (local.get $scale) (f32.const 1.5)))
            (local.set $pc (i32.add (local.get $pc) (i32.const 1)))
            (br $next))
          (local.set $pc (i32.const -1))
          (br $next))
        (local.set $seen (ref.func $identity))
        (local.set $pc (i32.add (local.get $pc) (i32.const 1)))
        (br $next)))
    (unreachable))
  (elem declare func $identity))
