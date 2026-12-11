(module $split_sites
  (func $exit_trap (export "exit_trap") (param $skip i32) (result i32)
    (local $acc i32)
    block $out
      local.get $skip
      br_if $out
      (local.set $acc (i32.add (local.get $acc) (i32.const 1)))
      (local.set $acc (i32.add (local.get $acc) (i32.const 2)))
      (local.set $acc (i32.add (local.get $acc) (i32.const 3)))
      (local.set $acc (i32.add (local.get $acc) (i32.const 4)))
    end
    i32.const 1
    local.get $acc
    i32.div_s)

  (func $recurse (export "recurse") (param $depth i32) (result i32)
    (local $acc i32)
    (local.set $acc (i32.add (local.get $depth) (i32.const 1)))
    (local.set $acc (i32.add (local.get $acc) (i32.const 2)))
    (local.set $acc (i32.add (local.get $acc) (i32.const 3)))
    local.get $acc
    call $recurse
    local.get $acc
    i32.add)
)
