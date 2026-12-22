(module
  (tag $local (param i32))
  (tag $other (param i32))
  (global $marker (mut i32) (i32.const 0))

  (func (export "by_tag") (param $x i32) (result i32)
    (block $caught (result i32)
      (try_table (catch $other $caught) (catch $local $caught)
        (throw $local (i32.add (local.get $x) (i32.const 1))))
      (unreachable))
    (i32.add (i32.const 10)))

  (func (export "by_catch_all") (param $x i32) (result i32)
    (local $kept i32)
    (local.set $kept (i32.mul (local.get $x) (i32.const 3)))
    (block $caught
      (try_table (catch_all $caught)
        (throw $local (local.get $x)))
      (unreachable))
    (local.get $kept))

  (func (export "by_catch_ref") (param $x i32) (result i32)
    (local $reference exnref)
    (block $caught (result i32 exnref)
      (try_table (catch_ref $local $caught)
        (throw $local (i32.add (local.get $x) (i32.const 2))))
      (unreachable))
    (local.set $reference)
    (i32.add (i32.eqz (ref.is_null (local.get $reference)))))

  (func (export "outer_by_tag") (param $x i32) (result i32)
    (block $outer (result i32)
      (block $inner (result i32)
        (try_table (catch $local $outer)
          (try_table (catch $other $inner)
            (throw $local (local.get $x))))
        (unreachable))
      (drop)
      (return (i32.const -1)))
    (i32.add (i32.const 20)))

  (func (export "unraised") (param $x i32) (result i32)
    (block $done
      (block $caught
        (try_table (catch_all $caught)
          (br $done)))
      (global.set $marker (i32.const 1))
      (unreachable))
    (local.get $x)))
