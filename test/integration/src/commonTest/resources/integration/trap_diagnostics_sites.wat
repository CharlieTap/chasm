(module $sites_fixture
  (tag $boom)
  (tag $other)
  (memory 1)

  (func $callee
    unreachable)

  (func $call_only (export "call_only")
    call $callee)

  (func $branch_table (export "branch_table") (param i32) (result i32)
    block $last
      block $middle
        block $first
          local.get 0
          br_table $first $middle $last
        end
        i32.const 1
        return
      end
      i32.const 1
      i32.const 0
      i32.div_s
      return
    end
    i32.const 3)

  (func $throw_boom
    throw $boom)

  (func $pass_through
    block $caught_other
      try_table (catch $other $caught_other)
        call $throw_boom
      end
      return
    end)

  (func $catch_then_trap (export "catch_then_trap") (param i32) (result i32)
    local.get 0
    i32.load
    drop
    block $caught
      try_table (catch $boom $caught)
        call $pass_through
      end
      i32.const 0
      return
    end
    unreachable)
)
