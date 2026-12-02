(module
  (type $leaf (struct (field i64)))
  (rec
    (type $first (struct (field (ref null $leaf))))
    (type $second (struct (field (ref null $first)))))
  (memory 1)
  (data (i32.const 0) "type plan")
  (global $made (ref null $leaf) (struct.new $leaf (i64.const 7)))
  (func (export "read") (result i64)
    (struct.get $leaf 0 (ref.as_non_null (global.get $made))))
)
