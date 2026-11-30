(module
  (type $point (struct (field i32)))
  (type $bytes (array (mut i8)))
  (global $point (mut (ref null $point)) (struct.new $point (i32.const 7)))
  (global $pair (mut (ref null $bytes)) (array.new_fixed $bytes 2 (i32.const 1) (i32.const 2)))
  (global $small (mut (ref null i31)) (ref.i31 (i32.const 3)))
  (global $buffer (mut (ref null $bytes)) (array.new_default $bytes (i32.const 8)))

  (func (export "clear")
    (global.set $point (ref.null $point))
    (global.set $pair (ref.null $bytes))
    (global.set $small (ref.null i31))
    (global.set $buffer (ref.null $bytes))))
