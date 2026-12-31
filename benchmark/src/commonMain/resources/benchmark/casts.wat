(module
  (type $base (sub (struct (field i32))))
  (type $middle (sub $base (struct (field i32) (field i32))))
  (type $leaf (sub $middle (struct (field i32) (field i32) (field i32))))
  (type $other (sub (struct (field i64))))
  (type $function (func (param i32) (result i32)))

  (table funcref (elem $increment))
  (global $object anyref (struct.new $leaf (i32.const 1) (i32.const 2) (i32.const 3)))

  (func $increment (type $function)
    (i32.add (local.get 0) (i32.const 1)))

  (func (export "testConcreteHit") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (ref.test (ref $base) (local.get $object))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "testConcreteMiss") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (ref.test (ref $other) (local.get $object))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "testAbstractHit") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (ref.test (ref struct) (local.get $object))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "testAbstractMiss") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (ref.test (ref array) (local.get $object))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "castConcrete") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (struct.get $middle 1 (ref.cast (ref $middle) (local.get $object)))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "castAbstract") (param $count i32) (result i32)
    (local $object anyref)
    (local $total i32)
    (local.set $object (global.get $object))
    (loop $again
      (local.set $total (i32.add (local.get $total) (ref.is_null (ref.cast (ref struct) (local.get $object)))))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))

  (func (export "callIndirect") (param $count i32) (result i32)
    (local $total i32)
    (loop $again
      (local.set $total (call_indirect (type $function) (local.get $total) (i32.const 0)))
      (br_if $again (local.tee $count (i32.sub (local.get $count) (i32.const 1)))))
    (local.get $total))
)
