(module
  (type $box (struct (field i32)))
  (type $array (array (mut i32)))

  (type $arrays (struct
    (field (ref $array)) (field (ref $array)) (field (ref $array))
    (field (ref $array)) (field (ref $array)) (field (ref $array))))

  (import "env" "host" (func $host))

  ;; Leaves garbage, so that a collection has something to free and reuse.
  (func (export "allocate")
    (local $count i32)
    (local.set $count (i32.const 100))
    (loop $again
      (drop (array.new $array (i32.const 7) (i32.const 4)))
      (drop (struct.new $box (i32.const 7)))
      (br_if $again
        (local.tee $count (i32.sub (local.get $count) (i32.const 1))))))

  ;; Only this activation refers to the struct while the host runs.
  (func (export "hold") (result i32)
    (local $held (ref null $box))
    (local.set $held (struct.new $box (i32.const 42)))
    (call $host)
    (struct.get $box 0 (local.get $held)))

  (func $nothing)

  ;; Only temporaries refer to the operands, in a frame that a call has returned to. The large arrays make the collector
  ;; run, and the small one after them takes the place of whatever it freed.
  (func (export "hold-after-call") (result i32)
    (local $arrays (ref null $arrays))
    (call $nothing)
    (local.set $arrays
      (struct.new $arrays
        (array.new $array (i32.const 1) (i32.const 8))
        (array.new $array (i32.const 2) (i32.const 8))
        (array.new_default $array (i32.const 5000))
        (array.new_default $array (i32.const 10000))
        (array.new_default $array (i32.const 20000))
        (array.new $array (i32.const 7) (i32.const 8))))
    (i32.add
      (i32.mul (i32.const 10) (array.get $array (struct.get $arrays 1 (local.get $arrays)) (i32.const 0)))
      (array.get $array (struct.get $arrays 0 (local.get $arrays)) (i32.const 0)))))
