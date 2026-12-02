.method public static f7(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)Ljava/lang/Object;
    .registers 26

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move/from16 v17, p3

    move/from16 v9, v17

    if-ltz v9, :cond_23

    const v1, 0x7fffffdf

    if-gt v9, v1, :cond_23

    new-array v10, v9, [B

    move-object/from16 v11, v16

    iget-object v11, v11, Lchasm/dex/WasmModule$Binding;->rtt7:Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    new-instance v12, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;

    invoke-direct {v12, v11, v10}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;[B)V

    move-object/from16 v18, v12

    move-object/from16 v12, v18

    return-object v12

    const/4 v12, 0x0

    return-object v12

    :cond_23
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    const/4 v12, 0x0

    return-object v12
.end method
