(module
  (import "env" "host" (global $host externref))
  (global $copy externref (global.get $host))
  (func (export "copy") (result externref) (global.get $copy)))
