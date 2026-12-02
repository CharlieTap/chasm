.method public static f9(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)Ljava/lang/Object;
    .registers 26

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move/from16 v17, p3

    .line 2
    const/16 v9, 0x10

    const-wide/16 v2, 0x30

    iget-object v10, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->allocation:Lio/github/charlietap/chasm/runtime/execution/AllocationMeter;

    iget-wide v0, v10, Lio/github/charlietap/chasm/runtime/execution/AllocationMeter;->remaining:J

    sub-long/2addr v0, v2

    iput-wide v0, v10, Lio/github/charlietap/chasm/runtime/execution/AllocationMeter;->remaining:J

    new-array v10, v9, [B

    move-object/from16 v11, v16

    iget-object v11, v11, Lchasm/dex/WasmModule$Binding;->rtt7:Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    new-instance v12, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;

    invoke-direct {v12, v11, v10}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;[B)V

    move-object/from16 v18, v12

    .line 3
    move-object/from16 v12, v18

    return-object v12

    const/4 v12, 0x0

    return-object v12
.end method
