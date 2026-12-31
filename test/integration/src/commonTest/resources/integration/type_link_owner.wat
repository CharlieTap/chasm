(module
  (type $payload (sub (func (param i32))))
  (type $narrow_payload (sub $payload (func (param i32))))
  (type $point (sub (struct (field i32))))
  (tag (export "narrow_tag") (type $narrow_payload))
  (tag (export "tag") (type $payload))
  (global (export "point") (ref $point) (struct.new $point (i32.const 7)))
  (global (export "no_point") (ref null $point) (ref.null $point))
)
