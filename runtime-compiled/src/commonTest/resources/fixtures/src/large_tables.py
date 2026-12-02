#!/usr/bin/env python3


def chain(steps):
    body = "\n".join(
        f"    (local.set $n (i32.add (i32.mul (local.get $n) (i32.const {index % 7 + 2})) (i32.const {index % 13 + 1})))"
        for index in range(steps)
    )
    return f"""  (func (export "chain") (param $n i32) (result i32)
{body}
    (local.get $n))"""


def switch(cases):
    opening = "\n".join(f"    (block $case{index}" for index in reversed(range(1, cases + 1)))
    labels = " ".join(f"$case{index}" for index in range(cases + 1))
    closing = "\n".join(
        f"    (return (i32.add (local.get $n) (i32.const {index * 11 + 3}))))"
        for index in range(cases)
    )
    return f"""  (func (export "switch") (param $n i32) (result i32)
{opening}
    (block $case0 (br_table {labels} (local.get $n)))
{closing}
    (i32.add (local.get $n) (i32.const {cases * 11 + 3})))"""


print("(module")
print(chain(1800))
print(switch(40))
print(")")
