#!/usr/bin/env python3


def jump_table(name, targets, statements):
    labels = " ".join("$inner" if index % 2 == 0 else "$exit" for index in range(targets))
    body = "\n".join(
        f"    (local.set $sum (i32.add (i32.mul (local.get $sum) (i32.const {index % 97 + 3})) (local.get $n)))"
        for index in range(statements)
    )
    return f"""  (func ${name} (export "{name}") (param $n i32) (result i32)
    (local $sum i32)
    (block $exit
      (block $inner
        (br_table {labels} $inner (local.get $n))))
{body}
    (local.get $sum))"""


print("(module")
print(jump_table("over_limit", 4000, 560))
print(jump_table("over_guard", 4000, 3000))
print(")")
