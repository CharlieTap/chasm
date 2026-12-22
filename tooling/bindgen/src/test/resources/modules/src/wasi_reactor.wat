(module
  (import "wasi_snapshot_preview1" "sched_yield" (func (result i32)))
  (func (export "_initialize"))
  (func (export "warm_up"))
  (func (export "work") (result i32)
    (i32.const 1)))
