(module
  (type $point (struct (field (mut i32))))
  (type $numbers (array (mut i32)))

  (func $opaque (param (ref null $point)) (result (ref null $point))
    (local.get 0))

  (func $after_new (result i32)
    (struct.get $point 0 (struct.new $point (i32.const 1))))

  (func $twice (param $p (ref null $point)) (result i32)
    (drop (struct.get $point 0 (local.get $p)))
    (struct.get $point 0 (local.get $p)))

  (func $after_call (param $p (ref null $point)) (result i32)
    (struct.get $point 0 (call $opaque (local.get $p))))

  (func $killed (param $p (ref null $point)) (param $q (ref null $point)) (result i32)
    (drop (struct.get $point 0 (local.get $p)))
    (local.set $p (local.get $q))
    (struct.get $point 0 (local.get $p)))

  (func $join (param $c i32) (param $p (ref null $point)) (result i32)
    (if (local.get $c)
      (then (drop (struct.get $point 0 (local.get $p)))))
    (struct.get $point 0 (local.get $p)))

  (func $non_null_edge (param $p (ref null $point)) (result i32)
    (block $null
      (return (struct.get $point 0 (br_on_null $null (local.get $p)))))
    (i32.const -1))

  (func $bounds (result i32)
    (local $a (ref null $numbers))
    (local.set $a (array.new_default $numbers (i32.const 4)))
    (array.get $numbers (local.get $a) (i32.const 2))
    (array.get $numbers (local.get $a) (i32.const 9))
    (i32.add)))
