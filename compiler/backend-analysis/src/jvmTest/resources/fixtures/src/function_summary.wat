(module
  (type $box (struct (field i32)))
  (type $unary (func (param i32) (result i32)))
  (tag $failure)
  (memory 1)
  (global $counter (mut i32) (i32.const 0))
  (table $functions 1 funcref)

  (func $callee (param i32) (result i32)
    (local.get 0))

  (func $twice (param i32) (result i32)
    (drop (call $callee (local.get 0)))
    (call $callee (local.get 0)))

  (func $loop (param i32) (result i32)
    (if (result i32) (local.get 0)
      (then (return_call $loop (i32.sub (local.get 0) (i32.const 1))))
      (else (i32.const 0))))

  (func $guarded (param i32) (result i32)
    (block $caught
      (try_table (catch $failure $caught)
        (return_call $guarded (local.get 0))))
    (i32.const 1))

  (func $resources (param i32 anyref) (result i32)
    (global.set $counter (i32.add (global.get $counter) (global.get $counter)))
    (drop (call_indirect $functions (type $unary) (local.get 0) (i32.const 0)))
    (drop (call_indirect $functions (type $unary) (local.get 0) (i32.const 0)))
    (drop (ref.cast (ref $box) (local.get 1)))
    (drop (ref.test (ref $box) (local.get 1)))
    (drop (struct.new $box (i32.load (local.get 0))))
    (i32.load offset=4 (local.get 0))))
