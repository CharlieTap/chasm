(module
  (import "env" "first" (tag $first (param i32)))
  (import "env" "second" (tag $second (param i32)))

  (func (export "aliased") (param $x i32) (result i32)
    (block $by_first (result i32)
      (block $by_second (result i32)
        (try_table (catch $first $by_first) (catch $second $by_second)
          (throw $second (local.get $x)))
        (unreachable))
      (return))
    (i32.add (i32.const 1000))))
