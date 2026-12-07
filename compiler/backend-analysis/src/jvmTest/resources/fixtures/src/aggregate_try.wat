(module
  (type $numbers (array (mut i32)))

  (func $guarded (result i32)
    (local $a (ref null $numbers))
    (local.set $a (array.new_default $numbers (i32.const 4)))
    (block $caught
      (try_table (catch_all $caught)
        (return (array.get $numbers (local.get $a) (i32.const 2)))))
    (i32.const -1)))
