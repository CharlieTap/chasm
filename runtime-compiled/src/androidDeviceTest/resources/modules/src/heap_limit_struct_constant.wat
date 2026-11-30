(module
  (type $point (struct (field i32)))
  (global $point (mut (ref null $point)) (struct.new $point (i32.const 7))))
