(module
  (type $point (sub (struct (field i32))))
  (global $point (import "owner" "point") (ref null $point))
  (func (export "is_null") (result i32) (ref.is_null (global.get $point)))
)
