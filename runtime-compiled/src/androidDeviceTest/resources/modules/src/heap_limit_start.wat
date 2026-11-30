(module
  (type $bytes (array (mut i8)))
  (type $node (struct (field (ref null $node)) (field (ref $bytes))))
  (global $head (export "head") (mut (ref null $node)) (ref.null $node))

  (func $retain (param $count i32) (param $length i32)
    (loop $continue
      (global.set $head
        (struct.new $node (global.get $head) (array.new_default $bytes (local.get $length))))
      (local.set $count (i32.sub (local.get $count) (i32.const 1)))
      (br_if $continue (local.get $count))))

  (func $start
    (call $retain (i32.const 512) (i32.const 4096)))

  (func (export "release")
    (global.set $head (ref.null $node)))

  (start $start))
