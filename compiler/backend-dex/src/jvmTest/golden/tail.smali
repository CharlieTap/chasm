.class final Lchasm/dex/WasmModule$Binding;
.super Ljava/lang/Object;


# instance fields
.field function1:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

.field function2:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

.field function6:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

.field instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

.field referenceTable0:Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;

.field type0:I


# direct methods
.method constructor <init>(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 3

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    invoke-static {p0, p1}, Lchasm/dex/WasmModule$Binding;->bind0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    return-void
.end method

.method private static bind0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 5

    invoke-virtual {p1}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->getInstance()Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    const/4 v2, 0x1

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->function(I)Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->function1:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    const/4 v2, 0x2

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->function(I)Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->function2:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    const/4 v2, 0x6

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->function(I)Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->function6:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    const/4 v2, 0x0

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->referenceTable(I)Ljava/lang/Object;

    move-result-object v0

    check-cast v0, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->referenceTable0:Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;

    const/4 v2, 0x0

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->runtimeType(I)I

    move-result v0

    iput v0, p0, Lchasm/dex/WasmModule$Binding;->type0:I

    return-void
.end method

.class public final Lchasm/dex/WasmModule$Code0;
.super Ljava/lang/Object;
.source "module.wasm"


# direct methods
.method public static f0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J
    .registers 39

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x12

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-wide/from16 v17, p3

    move-wide/from16 v19, p5

    .line 2
    :goto_17
    const-wide/16 v2, 0x0

    cmp-long v8, v17, v2

    if-nez v8, :cond_21

    .line 3
    move-wide/from16 v21, v19

    .line 4
    goto/16 :goto_30

    .line 5
    :cond_21
    const-wide/16 v2, 0x1

    sub-long v21, v17, v2

    .line 6
    add-long v23, v19, v17

    .line 7
    move-wide/from16 v25, v21

    move-wide/from16 v27, v23

    move-wide/from16 v17, v25

    move-wide/from16 v19, v27

    goto :goto_17

    .line 8
    :goto_30
    move-wide/from16 v0, v21

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f1(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J
    .registers 35

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x11

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-wide/from16 v17, p3

    .line 2
    const-wide/16 v2, 0x0

    cmp-long v8, v17, v2

    if-nez v8, :cond_1f

    .line 3
    const-wide/16 v19, 0x1

    .line 4
    goto/16 :goto_44

    .line 5
    :cond_1f
    const-wide/16 v2, 0x1

    sub-long v19, v17, v2

    .line 6
    const/4 v8, 0x3

    new-array v10, v8, [J

    const/4 v11, 0x0

    const/4 v9, 0x0

    move-wide/from16 v0, v19

    aput-wide v0, v10, v9

    const/4 v9, 0x1

    const-wide/16 v0, 0x7

    aput-wide v0, v10, v9

    const/4 v9, 0x2

    const-wide/16 v0, 0x3

    aput-wide v0, v10, v9

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-object/from16 v3, v16

    iget-object v3, v3, Lchasm/dex/WasmModule$Binding;->function2:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    invoke-static {v14, v2, v3, v10, v11}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->requestTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;[J[Ljava/lang/Object;)V

    const-wide/16 v0, 0x0

    return-wide v0

    .line 7
    :goto_44
    move-wide/from16 v0, v19

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f2(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJI)J
    .registers 37

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x12

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-wide/from16 v17, p3

    move-wide/from16 v19, p5

    move/from16 v21, p7

    .line 2
    const-wide/16 v2, 0x0

    cmp-long v8, v17, v2

    if-nez v8, :cond_23

    .line 3
    const-wide/16 v22, 0x2

    .line 4
    goto/16 :goto_3e

    .line 5
    :cond_23
    const-wide/16 v2, 0x1

    sub-long v22, v17, v2

    .line 6
    const/4 v8, 0x1

    new-array v10, v8, [J

    const/4 v11, 0x0

    const/4 v9, 0x0

    move-wide/from16 v0, v22

    aput-wide v0, v10, v9

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-object/from16 v3, v16

    iget-object v3, v3, Lchasm/dex/WasmModule$Binding;->function1:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    invoke-static {v14, v2, v3, v10, v11}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->requestTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;[J[Ljava/lang/Object;)V

    const-wide/16 v0, 0x0

    return-wide v0

    .line 7
    :goto_3e
    move-wide/from16 v0, v22

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f3(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J
    .registers 41

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x13

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-wide/from16 v17, p3

    move-wide/from16 v19, p5

    .line 2
    const-wide/16 v2, 0x0

    cmp-long v8, v17, v2

    if-nez v8, :cond_21

    .line 3
    move-wide/from16 v21, v19

    .line 4
    goto/16 :goto_58

    .line 5
    :cond_21
    const-wide/16 v2, 0x1

    sub-long v21, v17, v2

    .line 6
    const-wide/16 v2, 0x2

    add-long v23, v19, v2

    .line 7
    const/4 v8, 0x2

    new-array v10, v8, [J

    const/4 v11, 0x0

    const/4 v9, 0x0

    move-wide/from16 v0, v21

    aput-wide v0, v10, v9

    const/4 v9, 0x1

    move-wide/from16 v0, v23

    aput-wide v0, v10, v9

    move-object/from16 v26, v14

    move-object/from16 v31, v10

    move-object/from16 v32, v11

    move-object/from16 v8, v16

    iget v8, v8, Lchasm/dex/WasmModule$Binding;->type0:I

    move/from16 v29, v8

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-object/from16 v27, v2

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->referenceTable0:Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;

    move-object/from16 v28, v2

    const/4 v8, 0x1

    move/from16 v30, v8

    invoke-static/range {v26 .. v32}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->requestTailIndirectObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;II[J[Ljava/lang/Object;)V

    const-wide/16 v0, 0x0

    return-wide v0

    .line 8
    :goto_58
    move-wide/from16 v0, v21

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f4(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J
    .registers 39

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x12

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-wide/from16 v17, p3

    move-wide/from16 v19, p5

    .line 2
    const-wide/16 v2, 0x0

    cmp-long v8, v17, v2

    if-nez v8, :cond_21

    .line 3
    move-wide/from16 v21, v19

    .line 4
    goto/16 :goto_54

    .line 5
    :cond_21
    const-wide/16 v2, 0x1

    sub-long v21, v17, v2

    .line 6
    const/4 v8, 0x2

    new-array v10, v8, [J

    const/4 v11, 0x0

    const/4 v9, 0x0

    move-wide/from16 v0, v21

    aput-wide v0, v10, v9

    const/4 v9, 0x1

    move-wide/from16 v0, v19

    aput-wide v0, v10, v9

    move-object/from16 v24, v14

    move-object/from16 v29, v10

    move-object/from16 v30, v11

    move-object/from16 v8, v16

    iget v8, v8, Lchasm/dex/WasmModule$Binding;->type0:I

    move/from16 v27, v8

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-object/from16 v25, v2

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->referenceTable0:Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;

    move-object/from16 v26, v2

    const/4 v8, 0x0

    move/from16 v28, v8

    invoke-static/range {v24 .. v30}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->requestTailIndirectObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceTable;II[J[Ljava/lang/Object;)V

    const-wide/16 v0, 0x0

    return-wide v0

    .line 7
    :goto_54
    move-wide/from16 v0, v21

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f5(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J
    .registers 33

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x11

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-object/from16 v21, v16

    move-object/from16 v22, v14

    move/from16 v23, v13

    move-wide/from16 v17, p3

    .line 2
    move-wide/from16 v24, v17

    const-wide/16 v26, 0x0

    invoke-static/range {v21 .. v27}, Lchasm/dex/WasmModule$Code0;->f3(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J

    move-result-wide v0

    iget-object v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->pendingTailFunction:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    if-eqz v8, :cond_38

    const/4 v8, 0x1

    new-array v10, v8, [J

    const/4 v11, 0x0

    invoke-static {v14, v10, v11, v13}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->completeTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V

    iget-boolean v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledUnwinding:Z

    if-eqz v8, :cond_35

    invoke-static {v14}, Lio/github/charlietap/chasm/runtime/compiled/CompiledCalls;->raiseUnwinding(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;)V

    :cond_35
    const/4 v8, 0x0

    aget-wide v0, v10, v8

    :cond_38
    move-wide/from16 v19, v0

    .line 3
    move-wide/from16 v0, v19

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f6(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)[J
    .registers 27

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move/from16 v17, p3

    move/from16 v18, p4

    .line 2
    const/4 v8, 0x2

    new-array v12, v8, [J

    move/from16 v0, v18

    int-to-long v0, v0

    const/4 v10, 0x0

    aput-wide v0, v12, v10

    move/from16 v0, v17

    int-to-long v0, v0

    const/4 v10, 0x1

    aput-wide v0, v12, v10

    return-object v12

    const/4 v8, 0x0

    return-object v8
.end method

.method public static f7(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)[J
    .registers 33

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x11

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_11

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const/4 v8, 0x0

    return-object v8

    :cond_11
    move v13, v8

    move/from16 v17, p3

    move/from16 v18, p4

    .line 2
    :goto_16
    if-nez v17, :cond_34

    .line 3
    const/4 v8, 0x2

    new-array v10, v8, [J

    const/4 v11, 0x0

    const/4 v9, 0x0

    move/from16 v0, v18

    int-to-long v0, v0

    aput-wide v0, v10, v9

    const/4 v9, 0x1

    const-wide/16 v0, 0x9

    aput-wide v0, v10, v9

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->instance:Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;

    move-object/from16 v3, v16

    iget-object v3, v3, Lchasm/dex/WasmModule$Binding;->function6:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    invoke-static {v14, v2, v3, v10, v11}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->requestTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/ModuleInstance;Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;[J[Ljava/lang/Object;)V

    const/4 v8, 0x0

    return-object v8

    .line 4
    :cond_34
    add-int/lit8 v19, v17, -0x1

    .line 5
    add-int/lit8 v20, v18, 0x1

    .line 6
    move/from16 v21, v19

    move/from16 v23, v20

    move/from16 v17, v21

    move/from16 v18, v23

    goto :goto_16

    const/4 v8, 0x0

    return-object v8
.end method

.method public static f8(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I
    .registers 29

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x10

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_11

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const/4 v8, 0x0

    return v8

    :cond_11
    move v13, v8

    move-object/from16 v20, v16

    move-object/from16 v21, v14

    move/from16 v22, v13

    move/from16 v17, p3

    .line 2
    move/from16 v23, v17

    const/16 v24, 0x0

    invoke-static/range {v20 .. v24}, Lchasm/dex/WasmModule$Code0;->f7(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)[J

    move-result-object v12

    iget-object v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->pendingTailFunction:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    if-eqz v8, :cond_35

    const/4 v8, 0x2

    new-array v10, v8, [J

    const/4 v11, 0x0

    invoke-static {v14, v10, v11, v13}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->completeTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V

    iget-boolean v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledUnwinding:Z

    if-eqz v8, :cond_34

    invoke-static {v14}, Lio/github/charlietap/chasm/runtime/compiled/CompiledCalls;->raiseUnwinding(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;)V

    :cond_34
    move-object v12, v10

    :cond_35
    const/4 v10, 0x0

    aget-wide v0, v12, v10

    long-to-int v15, v0

    move/from16 v18, v15

    const/4 v10, 0x1

    aget-wide v0, v12, v10

    long-to-int v15, v0

    move/from16 v19, v15

    .line 3
    sub-int v17, v18, v19

    .line 4
    move/from16 v8, v17

    return v8

    const/4 v8, 0x0

    return v8
.end method

.method public static f9(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J
    .registers 31

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    add-int/lit16 v8, v13, 0x10

    iget v9, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledStackLimit:I

    if-le v8, v9, :cond_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    :cond_12
    move v13, v8

    move-object/from16 v21, v16

    move-object/from16 v22, v14

    move/from16 v23, v13

    move-wide/from16 v17, p3

    .line 2
    move-wide/from16 v24, v17

    invoke-static/range {v21 .. v25}, Lchasm/dex/WasmModule$Code0;->f1(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J

    move-result-wide v0

    iget-object v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->pendingTailFunction:Lio/github/charlietap/chasm/runtime/instance/FunctionInstance;

    if-eqz v8, :cond_36

    const/4 v8, 0x1

    new-array v10, v8, [J

    const/4 v11, 0x0

    invoke-static {v14, v10, v11, v13}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->completeTailObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V

    iget-boolean v8, v14, Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;->compiledUnwinding:Z

    if-eqz v8, :cond_33

    invoke-static {v14}, Lio/github/charlietap/chasm/runtime/compiled/CompiledCalls;->raiseUnwinding(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;)V

    :cond_33
    const/4 v8, 0x0

    aget-wide v0, v10, v8

    :cond_36
    move-wide/from16 v19, v0

    .line 3
    const-wide/16 v2, 0x64

    add-long v17, v19, v2

    .line 4
    move-wide/from16 v0, v17

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.class final Lchasm/dex/WasmModule$Declare0;
.super Ljava/lang/Object;


# direct methods
.method static declare(Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;)V
    .registers 12

    move-object v0, p0

    const-string v1, "sumpingindirectpairdirect"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->strings(Ljava/lang/String;)V

    const-string v1, "\u0003\u0004\u0008\u0004\u0006"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->stringLengths(Ljava/lang/String;)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->endStrings()V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->group(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x2

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x0

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x0

    const-string v2, "908385d9121956062a8797f8d6580f8f"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x2

    const/4 v2, 0x2

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x1

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x1

    const-string v2, "51462af8b8f500d303e52aa4d7d89a3b"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x2

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x2

    const-string v2, "82a91a2f478c809296e56d431dca9766"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x3

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x3

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x3

    const-string v2, "d878cafb3d58c570939721c1a8e55e3f"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    const/4 v2, 0x2

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x4

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x4

    const-string v2, "fd9ab2f566486b43fd71c2d9c4316ce7"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x5

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x5

    const-string v2, "0ef75fe501975ab105bb8f78dea59994"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const-string v1, "\u0000\u0002\u0003\u0000\u0000\u0002\u0001\u0001\u0005\u0002"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functions(Ljava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->abstractHeapType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->referenceType(Z)V

    const-wide/16 v1, 0x2

    const/4 v3, 0x0

    const-wide/16 v4, 0x0

    invoke-virtual/range {v0 .. v5}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->limits(JZJ)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->tableType(Z)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->abstractHeapType(I)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->refNull()V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->constantExpression(I)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->table()V

    const-string v1, "\u0000\u0000\u0000\u0000\u0000"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportKinds(Ljava/lang/String;)V

    const-string v1, "\u0000\u0001\u0005\u0008\t"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportIndices(Ljava/lang/String;)V

    const-string v1, "\u0000\u0001\u0002\u0003\u0004"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportNames(Ljava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->abstractHeapType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->referenceType(Z)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->i32Const(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->constantExpression(I)V

    const-string v1, "\u0003\u0004"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->refFuncConstantExpressions(Ljava/lang/String;)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    const/4 v3, 0x2

    invoke-virtual/range {v0 .. v3}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->elementSegment(III)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->abstractHeapType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->referenceType(Z)V

    const-string v1, "\u0006"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->refFuncConstantExpressions(Ljava/lang/String;)V

    const/4 v1, 0x2

    const/4 v2, 0x0

    const/4 v3, 0x1

    invoke-virtual/range {v0 .. v3}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->elementSegment(III)V

    return-void
.end method

.class public final Lchasm/dex/WasmModule$Entry0;
.super Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;


# instance fields
.field private final binding:Lchasm/dex/WasmModule$Binding;

.field private final id:I


# direct methods
.method public constructor <init>(Lchasm/dex/WasmModule$Binding;I)V
    .registers 3

    invoke-direct {p0}, Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;-><init>()V

    iput-object p1, p0, Lchasm/dex/WasmModule$Entry0;->binding:Lchasm/dex/WasmModule$Binding;

    iput p2, p0, Lchasm/dex/WasmModule$Entry0;->id:I

    return-void
.end method


# virtual methods
.method public callObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V
    .registers 17

    :try_start_0
    move-object v2, p0

    iget v4, v2, Lchasm/dex/WasmModule$Entry0;->id:I

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry0;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move/from16 v7, p4

    const/4 v3, 0x0

    aget-wide v8, p2, v3

    const/4 v3, 0x1

    aget-wide v10, p2, v3

    packed-switch v4, :pswitch_data_34

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    goto/16 :goto_16

    :goto_16
    :pswitch_16
    invoke-static/range {v5 .. v11}, Lchasm/dex/WasmModule$Code0;->f0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J

    move-result-wide v0

    goto/16 :goto_28

    :pswitch_1c
    invoke-static/range {v5 .. v11}, Lchasm/dex/WasmModule$Code0;->f3(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J

    move-result-wide v0

    goto/16 :goto_28

    :pswitch_22
    invoke-static/range {v5 .. v11}, Lchasm/dex/WasmModule$Code0;->f4(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJ)J

    move-result-wide v0

    goto/16 :goto_28

    :goto_28
    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_2b
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_2b} :catch_2c
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_2b} :catch_30

    return-void

    :catch_2c
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_30
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void

    :pswitch_data_34
    .packed-switch 0x0
        :pswitch_16
        :pswitch_1c
        :pswitch_22
    .end packed-switch
.end method

.class public final Lchasm/dex/WasmModule$Entry1;
.super Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;


# instance fields
.field private final binding:Lchasm/dex/WasmModule$Binding;

.field private final id:I


# direct methods
.method public constructor <init>(Lchasm/dex/WasmModule$Binding;I)V
    .registers 3

    invoke-direct {p0}, Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;-><init>()V

    iput-object p1, p0, Lchasm/dex/WasmModule$Entry1;->binding:Lchasm/dex/WasmModule$Binding;

    iput p2, p0, Lchasm/dex/WasmModule$Entry1;->id:I

    return-void
.end method


# virtual methods
.method public callObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V
    .registers 15

    :try_start_0
    move-object v2, p0

    iget v4, v2, Lchasm/dex/WasmModule$Entry1;->id:I

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry1;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move v7, p4

    const/4 v3, 0x0

    aget-wide v8, p2, v3

    packed-switch v4, :pswitch_data_30

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    goto/16 :goto_12

    :goto_12
    :pswitch_12
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f1(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J

    move-result-wide v0

    goto/16 :goto_24

    :pswitch_18
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f5(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J

    move-result-wide v0

    goto/16 :goto_24

    :pswitch_1e
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f9(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJ)J

    move-result-wide v0

    goto/16 :goto_24

    :goto_24
    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_27
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_27} :catch_28
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_27} :catch_2c

    return-void

    :catch_28
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_2c
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void

    :pswitch_data_30
    .packed-switch 0x0
        :pswitch_12
        :pswitch_18
        :pswitch_1e
    .end packed-switch
.end method

.class public final Lchasm/dex/WasmModule$Entry2;
.super Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;


# instance fields
.field private final binding:Lchasm/dex/WasmModule$Binding;

.field private final id:I


# direct methods
.method public constructor <init>(Lchasm/dex/WasmModule$Binding;I)V
    .registers 3

    invoke-direct {p0}, Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;-><init>()V

    iput-object p1, p0, Lchasm/dex/WasmModule$Entry2;->binding:Lchasm/dex/WasmModule$Binding;

    iput p2, p0, Lchasm/dex/WasmModule$Entry2;->id:I

    return-void
.end method


# virtual methods
.method public callObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V
    .registers 18

    :try_start_0
    move-object v2, p0

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry2;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move/from16 v7, p4

    const/4 v3, 0x0

    aget-wide v8, p2, v3

    const/4 v3, 0x1

    aget-wide v10, p2, v3

    const/4 v3, 0x2

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v12, v2

    invoke-static/range {v5 .. v12}, Lchasm/dex/WasmModule$Code0;->f2(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IJJI)J

    move-result-wide v0

    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_18
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_18} :catch_19
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_18} :catch_1d

    return-void

    :catch_19
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_1d
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void
.end method

.class public final Lchasm/dex/WasmModule$Entry3;
.super Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;


# instance fields
.field private final binding:Lchasm/dex/WasmModule$Binding;

.field private final id:I


# direct methods
.method public constructor <init>(Lchasm/dex/WasmModule$Binding;I)V
    .registers 3

    invoke-direct {p0}, Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;-><init>()V

    iput-object p1, p0, Lchasm/dex/WasmModule$Entry3;->binding:Lchasm/dex/WasmModule$Binding;

    iput p2, p0, Lchasm/dex/WasmModule$Entry3;->id:I

    return-void
.end method


# virtual methods
.method public callObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V
    .registers 15

    :try_start_0
    move-object v2, p0

    iget v4, v2, Lchasm/dex/WasmModule$Entry3;->id:I

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry3;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move v7, p4

    const/4 v3, 0x0

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v8, v2

    const/4 v3, 0x1

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v9, v2

    packed-switch v4, :pswitch_data_3a

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    goto/16 :goto_19

    :goto_19
    :pswitch_19
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f6(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)[J

    move-result-object v2

    goto/16 :goto_25

    :pswitch_1f
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f7(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)[J

    move-result-object v2

    goto/16 :goto_25

    :goto_25
    if-eqz v2, :cond_31

    const/4 v3, 0x0

    aget-wide v0, v2, v3

    aput-wide v0, p2, v3

    const/4 v3, 0x1

    aget-wide v0, v2, v3

    aput-wide v0, p2, v3
    :try_end_31
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_31} :catch_32
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_31} :catch_36

    :cond_31
    return-void

    :catch_32
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_36
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void

    :pswitch_data_3a
    .packed-switch 0x0
        :pswitch_19
        :pswitch_1f
    .end packed-switch
.end method

.class public final Lchasm/dex/WasmModule$Entry4;
.super Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;


# instance fields
.field private final binding:Lchasm/dex/WasmModule$Binding;

.field private final id:I


# direct methods
.method public constructor <init>(Lchasm/dex/WasmModule$Binding;I)V
    .registers 3

    invoke-direct {p0}, Lio/github/charlietap/chasm/runtime/compiled/ObjectEntry;-><init>()V

    iput-object p1, p0, Lchasm/dex/WasmModule$Entry4;->binding:Lchasm/dex/WasmModule$Binding;

    iput p2, p0, Lchasm/dex/WasmModule$Entry4;->id:I

    return-void
.end method


# virtual methods
.method public callObjects(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;[J[Ljava/lang/Object;I)V
    .registers 14

    :try_start_0
    move-object v2, p0

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry4;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move v7, p4

    const/4 v3, 0x0

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v8, v2

    invoke-static/range {v5 .. v8}, Lchasm/dex/WasmModule$Code0;->f8(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I

    move-result v2

    int-to-long v0, v2

    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_12
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_12} :catch_13
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_12} :catch_17

    return-void

    :catch_13
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_17
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void
.end method

.class final Lchasm/dex/WasmModule$InstallEntries0;
.super Ljava/lang/Object;


# direct methods
.method static installEntries0(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;Lchasm/dex/WasmModule$Binding;)V
    .registers 8

    invoke-static {p0, p1}, Lchasm/dex/WasmModule$InstallEntries0;->installEntries1(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;Lchasm/dex/WasmModule$Binding;)V

    return-void
.end method

.method private static installEntries1(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;Lchasm/dex/WasmModule$Binding;)V
    .registers 8

    new-instance v4, Lchasm/dex/WasmModule$Entry0;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry0;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x0

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry1;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry1;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x1

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry2;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry2;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x2

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry0;

    const/4 v3, 0x1

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry0;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x3

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry0;

    const/4 v3, 0x2

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry0;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x4

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry1;

    const/4 v3, 0x1

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry1;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x5

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry3;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry3;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x6

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry3;

    const/4 v3, 0x1

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry3;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x7

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry4;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry4;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/16 v2, 0x8

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry1;

    const/4 v3, 0x2

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry1;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/16 v2, 0x9

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    return-void
.end method

.class public final Lchasm/dex/WasmModule;
.super Ljava/lang/Object;

# interfaces
.implements Lio/github/charlietap/chasm/compiled/CompiledModule;


# static fields
.field public static final COMPILED:Lchasm/dex/WasmModule;


# direct methods
.method static constructor <clinit>()V
    .registers 1

    new-instance v0, Lchasm/dex/WasmModule;

    invoke-direct {v0}, Lchasm/dex/WasmModule;-><init>()V

    sput-object v0, Lchasm/dex/WasmModule;->COMPILED:Lchasm/dex/WasmModule;

    return-void
.end method

.method private constructor <init>()V
    .registers 1

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.method private static classes0([Ljava/lang/String;)V
    .registers 3

    const/4 v0, 0x0

    const-string v1, "chasm.dex.WasmModule$Code0"

    aput-object v1, p0, v0

    const/4 v0, 0x1

    const-string v1, "chasm.dex.WasmModule$Entry0"

    aput-object v1, p0, v0

    const/4 v0, 0x2

    const-string v1, "chasm.dex.WasmModule$Entry1"

    aput-object v1, p0, v0

    const/4 v0, 0x3

    const-string v1, "chasm.dex.WasmModule$Entry2"

    aput-object v1, p0, v0

    const/4 v0, 0x4

    const-string v1, "chasm.dex.WasmModule$Entry3"

    aput-object v1, p0, v0

    const/4 v0, 0x5

    const-string v1, "chasm.dex.WasmModule$Entry4"

    aput-object v1, p0, v0

    const/4 v0, 0x6

    const-string v1, "chasm.dex.WasmModule$InstallEntries0"

    aput-object v1, p0, v0

    const/4 v0, 0x7

    const-string v1, "chasm.dex.WasmModule$Binding"

    aput-object v1, p0, v0

    const/16 v0, 0x8

    const-string v1, "chasm.dex.WasmModule$Declare0"

    aput-object v1, p0, v0

    return-void
.end method


# virtual methods
.method public buildDeclarations(Lio/github/charlietap/chasm/declarations/DataSource;)Lio/github/charlietap/chasm/declarations/ModuleDeclarations;
    .registers 3

    new-instance v0, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;

    invoke-direct {v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;-><init>()V

    invoke-static {v0}, Lchasm/dex/WasmModule$Declare0;->declare(Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;)V

    invoke-virtual {v0, p1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->build(Lio/github/charlietap/chasm/declarations/DataSource;)Lio/github/charlietap/chasm/declarations/ModuleDeclarations;

    move-result-object v0

    return-object v0
.end method

.method public byteArrayBaseOffset()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public classes()[Ljava/lang/String;
    .registers 3

    const/16 v0, 0x9

    new-array v1, v0, [Ljava/lang/String;

    invoke-static {v1}, Lchasm/dex/WasmModule;->classes0([Ljava/lang/String;)V

    return-object v1
.end method

.method public fuel()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public gcHeapBytes()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public initializesEagerly()Z
    .registers 3

    const/4 v0, 0x1

    return v0
.end method

.method public install(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 4

    new-instance v1, Lchasm/dex/WasmModule$Binding;

    invoke-direct {v1, p1}, Lchasm/dex/WasmModule$Binding;-><init>(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    invoke-static {p1, v1}, Lchasm/dex/WasmModule$InstallEntries0;->installEntries0(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;Lchasm/dex/WasmModule$Binding;)V

    return-void
.end method

.method public interrupts()Z
    .registers 3

    const/4 v0, 0x0

    return v0
.end method

.method public linearMemoryBytes()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public mapsFaults()Z
    .registers 3

    const/4 v0, 0x1

    return v0
.end method

.method public newStruct(ILjava/lang/Object;)Ljava/lang/Object;
    .registers 5

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    const/4 v0, 0x0

    return-object v0
.end method

.method public resourceRoot()Ljava/lang/String;
    .registers 3

    const-string v0, "chasm/dex/WasmModule"

    return-object v0
.end method

.method public runtimeAbi()I
    .registers 3

    const/4 v0, 0x7

    return v0
.end method

.method public stackBytes()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public stacktraces()Z
    .registers 3

    const/4 v0, 0x1

    return v0
.end method

.method public structLanes()[J
    .registers 3

    const/4 v0, 0x0

    new-array v1, v0, [J

    return-object v1
.end method

.method public tableBytes()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public target()I
    .registers 3

    const/4 v0, 0x1

    return v0
.end method

.method public trapOnGrowthFailure()Z
    .registers 3

    const/4 v0, 0x0

    return v0
.end method
