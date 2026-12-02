(module
  (type $point (struct (field (mut i32))))
  (type $numbers (array (mut i32)))
  (import "env" "host_null" (func $host_null))
  (import "env" "host_bounds" (func $host_bounds))

  (func $read (param $p (ref null $point)) (result i32)
    (struct.get $point 0 (local.get $p)))

  (func (export "null_read") (result i32)
    (call $read (ref.null $point)))

  (func (export "bounds_read") (param $index i32) (result i32)
    (array.get $numbers (array.new_default $numbers (i32.const 4)) (local.get $index)))

  (func (export "bounds_write") (param $index i32)
    (array.set $numbers (array.new_default $numbers (i32.const 4)) (local.get $index) (i32.const 1)))

  (func (export "null_in_handler_region") (result i32)
    (block $caught
      (try_table (catch_all $caught)
        (return (call $read (ref.null $point)))))
    (i32.const -1))

  (func (export "call_host_null")
    (call $host_null))

  (func (export "call_host_bounds")
    (call $host_bounds))

  (func (export "late_null_read") (param $n i32) (result i32)
    (local $p (ref null $point))
    (local $sum i32)
    (local.set $sum (i32.add (local.get $n) (i32.const 1)))
    (local.set $sum (i32.mul (local.get $sum) (i32.const 3)))
    (local.set $sum (i32.sub (local.get $sum) (i32.const 2)))
    (i32.add (local.get $sum) (struct.get $point 0 (local.get $p))))

  (func (export "late_bounds_read") (param $index i32) (result i32)
    (local $numbers (ref null $numbers))
    (local $sum i32)
    (local.set $numbers (array.new_default $numbers (i32.const 4)))
    (local.set $sum (i32.add (local.get $index) (i32.const 1)))
    (local.set $sum (i32.mul (local.get $sum) (i32.const 3)))
    (i32.add (local.get $sum) (array.get $numbers (local.get $numbers) (local.get $index)))))
