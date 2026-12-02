.class final Lchasm/dex/WasmModule$Binding;
.super Ljava/lang/Object;


# instance fields
.field data0:Lio/github/charlietap/chasm/runtime/instance/DataInstance;

.field global0:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

.field global1:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

.field memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;


# direct methods
.method constructor <init>(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 3

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    invoke-static {p0, p1}, Lchasm/dex/WasmModule$Binding;->bind0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    return-void
.end method

.method private static bind0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 5

    const/4 v2, 0x0

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->memory(I)Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    const/4 v2, 0x0

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->global(I)Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->global0:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    const/4 v2, 0x1

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->global(I)Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->global1:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    const/4 v2, 0x0

    invoke-virtual {p1, v2}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->data(I)Lio/github/charlietap/chasm/runtime/instance/DataInstance;

    move-result-object v0

    iput-object v0, p0, Lchasm/dex/WasmModule$Binding;->data0:Lio/github/charlietap/chasm/runtime/instance/DataInstance;

    return-void
.end method

.class public final Lchasm/dex/WasmModule$Code0;
.super Ljava/lang/Object;
.source "module.wasm"


# direct methods
.method public static f0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IIJ)J
    .registers 38

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    iget-object v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->byteArray:[B

    move-object/from16 v18, v8

    iget v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->size:I

    move/from16 v17, v8

    move/from16 v21, p3

    move-wide/from16 v22, p4

    .line 2
    move/from16 v8, v21

    if-ltz v8, :cond_c5

    add-int/lit8 v11, v17, -0xc

    if-gt v8, v11, :cond_c5

    add-int/lit16 v8, v8, 0x4

    move-wide/from16 v2, v22

    long-to-int v9, v2

    aput-byte v9, v18, v8

    ushr-int/lit8 v10, v9, 0x8

    add-int/lit16 v11, v8, 0x1

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x10

    add-int/lit16 v11, v8, 0x2

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x18

    add-int/lit16 v11, v8, 0x3

    aput-byte v10, v18, v11

    const/16 v10, 0x20

    ushr-long v4, v2, v10

    long-to-int v9, v4

    add-int/lit16 v11, v8, 0x4

    aput-byte v9, v18, v11

    ushr-int/lit8 v10, v9, 0x8

    add-int/lit16 v11, v8, 0x5

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x10

    add-int/lit16 v11, v8, 0x6

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x18

    add-int/lit16 v11, v8, 0x7

    aput-byte v10, v18, v11

    .line 3
    move/from16 v8, v21

    add-int/lit16 v8, v8, 0x4

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x1

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x2

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x3

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    add-int/lit16 v11, v8, 0x4

    aget-byte v9, v18, v11

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x5

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x6

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x7

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    int-to-long v0, v9

    const/16 v11, 0x20

    shl-long/2addr v0, v11

    or-long/2addr v0, v2

    move-wide/from16 v24, v0

    .line 4
    move/from16 v8, v21

    add-int/lit16 v8, v8, 0x5

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x1

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    move/from16 v28, v9

    .line 5
    move/from16 v0, v28

    int-to-long v0, v0

    const-wide v2, 0xffffffffL

    and-long v26, v0, v2

    .line 6
    add-long v19, v24, v26

    .line 7
    move-wide/from16 v0, v19

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0

    .line 2
    :cond_c5
    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    const/4 v10, 0x1

    move/from16 v9, v21

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    const-wide/16 v4, 0x4

    add-long/2addr v2, v4

    const/16 v11, 0x8

    invoke-static {v12, v10, v2, v3, v11}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryAccessOutOfBounds(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;IJI)Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f1(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)I
    .registers 31

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    iget-object v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->byteArray:[B

    move-object/from16 v18, v8

    iget v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->size:I

    move/from16 v17, v8

    move/from16 v19, p3

    move/from16 v20, p4

    .line 2
    move/from16 v8, v19

    if-ltz v8, :cond_35

    add-int/lit8 v11, v17, -0x1

    if-gt v8, v11, :cond_35

    aput-byte v20, v18, v8

    .line 3
    move/from16 v8, v19

    aget-byte v9, v18, v8

    move/from16 v21, v9

    .line 4
    move/from16 v8, v19

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    move/from16 v22, v9

    .line 5
    add-int v19, v21, v22

    .line 6
    move/from16 v8, v19

    return v8

    const/4 v8, 0x0

    return v8

    .line 2
    :cond_35
    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    const/4 v10, 0x1

    move/from16 v9, v19

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    const-wide/16 v4, 0x0

    add-long/2addr v2, v4

    const/4 v11, 0x1

    invoke-static {v12, v10, v2, v3, v11}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryAccessOutOfBounds(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;IJI)Ljava/lang/Void;

    const/4 v8, 0x0

    return v8
.end method

.method public static f2(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IIFD)D
    .registers 40

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    iget-object v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->byteArray:[B

    move-object/from16 v18, v8

    iget v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->size:I

    move/from16 v17, v8

    move/from16 v19, p3

    move/from16 v22, p4

    move-wide/from16 v23, p5

    .line 2
    move/from16 v8, v19

    if-ltz v8, :cond_fa

    add-int/lit8 v11, v17, -0x4

    if-gt v8, v11, :cond_fa

    move/from16 v9, v22

    invoke-static {v9}, Ljava/lang/Float;->floatToRawIntBits(F)I

    move-result v9

    aput-byte v9, v18, v8

    ushr-int/lit8 v10, v9, 0x8

    add-int/lit16 v11, v8, 0x1

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x10

    add-int/lit16 v11, v8, 0x2

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x18

    add-int/lit16 v11, v8, 0x3

    aput-byte v10, v18, v11

    .line 3
    move/from16 v8, v19

    if-ltz v8, :cond_112

    add-int/lit8 v11, v17, -0x10

    if-gt v8, v11, :cond_112

    add-int/lit16 v8, v8, 0x8

    move-wide/from16 v2, v23

    invoke-static {v2, v3}, Ljava/lang/Double;->doubleToRawLongBits(D)J

    move-result-wide v2

    long-to-int v9, v2

    aput-byte v9, v18, v8

    ushr-int/lit8 v10, v9, 0x8

    add-int/lit16 v11, v8, 0x1

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x10

    add-int/lit16 v11, v8, 0x2

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x18

    add-int/lit16 v11, v8, 0x3

    aput-byte v10, v18, v11

    const/16 v10, 0x20

    ushr-long v4, v2, v10

    long-to-int v9, v4

    add-int/lit16 v11, v8, 0x4

    aput-byte v9, v18, v11

    ushr-int/lit8 v10, v9, 0x8

    add-int/lit16 v11, v8, 0x5

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x10

    add-int/lit16 v11, v8, 0x6

    aput-byte v10, v18, v11

    ushr-int/lit8 v10, v9, 0x18

    add-int/lit16 v11, v8, 0x7

    aput-byte v10, v18, v11

    .line 4
    move/from16 v8, v19

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x1

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x2

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x3

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    invoke-static {v9}, Ljava/lang/Float;->intBitsToFloat(I)F

    move-result v25

    .line 5
    move/from16 v8, v25

    float-to-double v4, v8

    move-wide/from16 v26, v4

    .line 6
    move/from16 v8, v19

    add-int/lit16 v8, v8, 0x8

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x1

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x2

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x3

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    add-int/lit16 v11, v8, 0x4

    aget-byte v9, v18, v11

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x5

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x6

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x7

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    int-to-long v0, v9

    const/16 v11, 0x20

    shl-long/2addr v0, v11

    or-long/2addr v0, v2

    invoke-static {v0, v1}, Ljava/lang/Double;->longBitsToDouble(J)D

    move-result-wide v28

    .line 7
    add-double v20, v26, v28

    .line 8
    move-wide/from16 v0, v20

    return-wide v0

    const-wide/16 v0, 0x0

    return-wide v0

    .line 2
    :cond_fa
    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    const/4 v10, 0x1

    move/from16 v9, v19

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    const-wide/16 v4, 0x0

    add-long/2addr v2, v4

    const/4 v11, 0x4

    invoke-static {v12, v10, v2, v3, v11}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryAccessOutOfBounds(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;IJI)Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0

    .line 3
    :cond_112
    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    const/4 v10, 0x1

    move/from16 v9, v19

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    const-wide/16 v4, 0x8

    add-long/2addr v2, v4

    const/16 v11, 0x8

    invoke-static {v12, v10, v2, v3, v11}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryAccessOutOfBounds(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;IJI)Ljava/lang/Void;

    const-wide/16 v0, 0x0

    return-wide v0
.end method

.method public static f3(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I
    .registers 27

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move/from16 v17, p3

    .line 2
    move-object/from16 v20, v14

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    move-object/from16 v21, v2

    move/from16 v22, v17

    invoke-static/range {v20 .. v22}, Lio/github/charlietap/chasm/runtime/compiled/CompiledOps;->memoryGrow(Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;I)J

    move-result-wide v0

    long-to-int v15, v0

    move/from16 v18, v15

    .line 3
    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    move-object/from16 v20, v2

    invoke-static/range {v20 .. v20}, Lio/github/charlietap/chasm/runtime/compiled/CompiledOps;->memorySize(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;)J

    move-result-wide v0

    long-to-int v15, v0

    move/from16 v17, v15

    .line 4
    move/from16 v8, v17

    return v8

    const/4 v8, 0x0

    return v8
.end method

.method public static f4(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)I
    .registers 34

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->memory0:Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    iget-object v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->byteArray:[B

    move-object/from16 v18, v8

    iget v8, v12, Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;->size:I

    move/from16 v17, v8

    move-object/from16 v22, v12

    move/from16 v19, p3

    move/from16 v20, p4

    .line 2
    move-object/from16 v0, v22

    move/from16 v8, v20

    const/16 v9, 0x41

    move/from16 v10, v19

    invoke-static {v0, v10, v9, v8}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryFill(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;III)V

    .line 3
    add-int/lit8 v21, v19, 0x3

    .line 4
    move-object/from16 v0, v22

    move-object/from16 v1, v22

    move/from16 v8, v20

    move/from16 v9, v19

    move/from16 v10, v21

    invoke-static {v0, v1, v9, v10, v8}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryCopy(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;III)V

    .line 5
    move-object/from16 v2, v22

    move-object/from16 v24, v2

    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->data0:Lio/github/charlietap/chasm/runtime/instance/DataInstance;

    move-object/from16 v25, v2

    const/16 v26, 0x0

    move/from16 v27, v19

    const/16 v28, 0x5

    invoke-static/range {v24 .. v28}, Lio/github/charlietap/chasm/runtime/compiled/CompiledOps;->memoryInit(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;Lio/github/charlietap/chasm/runtime/instance/DataInstance;III)V

    .line 6
    add-int/lit8 v21, v19, 0x2

    .line 7
    move/from16 v8, v21

    if-ltz v8, :cond_73

    add-int/lit8 v11, v17, -0x4

    if-gt v8, v11, :cond_73

    aget-byte v9, v18, v8

    and-int/lit16 v9, v9, 0xff

    add-int/lit16 v11, v8, 0x1

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x8

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x2

    aget-byte v10, v18, v11

    and-int/lit16 v10, v10, 0xff

    shl-int/lit8 v10, v10, 0x10

    or-int/2addr v9, v10

    add-int/lit16 v11, v8, 0x3

    aget-byte v10, v18, v11

    shl-int/lit8 v10, v10, 0x18

    or-int/2addr v9, v10

    move/from16 v19, v9

    .line 8
    move/from16 v8, v19

    return v8

    const/4 v8, 0x0

    return v8

    .line 7
    :cond_73
    move-object/from16 v12, v22

    const/4 v10, 0x0

    move/from16 v9, v21

    int-to-long v2, v9

    const-wide v4, 0xffffffffL

    and-long/2addr v2, v4

    const-wide/16 v4, 0x0

    add-long/2addr v2, v4

    const/4 v11, 0x4

    invoke-static {v12, v10, v2, v3, v11}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->memoryAccessOutOfBounds(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;IJI)Ljava/lang/Void;

    const/4 v8, 0x0

    return v8
.end method

.method public static f5(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;I)V
    .registers 23

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    .line 2
    move-object/from16 v2, v16

    iget-object v2, v2, Lchasm/dex/WasmModule$Binding;->data0:Lio/github/charlietap/chasm/runtime/instance/DataInstance;

    move-object/from16 v18, v2

    invoke-static/range {v18 .. v18}, Lio/github/charlietap/chasm/runtime/compiled/CompiledOps;->dataDrop(Lio/github/charlietap/chasm/runtime/instance/DataInstance;)V

    .line 3
    return-void

    return-void
.end method

.method public static f6(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I
    .registers 33

    move-object/from16 v14, p1

    move/from16 v13, p2

    move-object/from16 v16, p0

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->global0:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    move-object/from16 v24, v12

    move-object/from16 v12, v16

    iget-object v12, v12, Lchasm/dex/WasmModule$Binding;->global1:Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;

    move-object/from16 v25, v12

    move/from16 v17, p3

    .line 2
    move-object/from16 v12, v24

    iget-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    long-to-int v15, v0

    move/from16 v20, v15

    .line 3
    add-int v20, v20, v17

    .line 4
    move-object/from16 v12, v24

    move/from16 v0, v20

    int-to-long v0, v0

    iput-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    .line 5
    move-object/from16 v12, v25

    iget-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    move-wide/from16 v18, v0

    .line 6
    const-wide/16 v2, 0x3

    mul-long v18, v18, v2

    .line 7
    move-object/from16 v12, v25

    move-wide/from16 v0, v18

    iput-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    .line 8
    move-object/from16 v12, v24

    iget-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    long-to-int v15, v0

    move/from16 v20, v15

    .line 9
    move-object/from16 v12, v25

    iget-wide v0, v12, Lio/github/charlietap/chasm/runtime/instance/GlobalInstance;->value:J

    move-wide/from16 v21, v0

    .line 10
    move-wide/from16 v0, v21

    long-to-int v8, v0

    move/from16 v23, v8

    .line 11
    add-int v17, v20, v23

    .line 12
    move/from16 v8, v17

    return v8

    const/4 v8, 0x0

    return v8
.end method

.class final Lchasm/dex/WasmModule$Declare0;
.super Ljava/lang/Object;


# direct methods
.method static declare(Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;)V
    .registers 12

    move-object v0, p0

    const-string v1, "store_loadnarrowfloatsgrowbulkdrop_datacount"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->strings(Ljava/lang/String;)V

    const-string v1, "\n\u0006\u0006\u0004\u0004\t\u0005"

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

    const/4 v1, 0x0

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

    const-string v2, "86010a575a00de869bf02ee4326641e9"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x2

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x1

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x1

    const-string v2, "cf82dc9bf03d8bcf2bd2284ea54f52fa"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x2

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x3

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x3

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x3

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x2

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x2

    const-string v2, "a8d12a3c4d1e68a68c9977b4cfe270ca"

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

    const/4 v1, 0x3

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x3

    const-string v2, "0ef75fe501975ab105bb8f78dea59994"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const/4 v1, 0x0

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functionComposite(II)V

    const/4 v1, 0x1

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->subType(ZI)V

    const/4 v1, 0x4

    const/4 v2, 0x1

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupBody(II)V

    const/4 v1, 0x4

    const-string v2, "c663c838ba102d405623fdadf53aeb86"

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->groupKey(ILjava/lang/String;)V

    const-string v1, "\u0000\u0001\u0002\u0003\u0001\u0004\u0003"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->functions(Ljava/lang/String;)V

    const-wide/16 v1, 0x1

    const/4 v3, 0x1

    const-wide/16 v4, 0x3

    invoke-virtual/range {v0 .. v5}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->limits(JZJ)V

    const/4 v1, 0x0

    const/4 v2, 0x0

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->memoryType(ZZ)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->memory()V

    const/4 v1, 0x0

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->globalType(Z)V

    const/4 v1, 0x7

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->i32Const(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->constantExpression(I)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->global()V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->numberType(I)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->globalType(Z)V

    const-wide/16 v1, -0x5

    invoke-virtual/range {v0 .. v2}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->i64Const(J)V

    const/4 v1, 0x1

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->constantExpression(I)V

    invoke-virtual/range {v0 .. v0}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->global()V

    const-string v1, "\u0000\u0000\u0000\u0000\u0000\u0000\u0000"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportKinds(Ljava/lang/String;)V

    const-string v1, "\u0000\u0001\u0002\u0003\u0004\u0005\u0006"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportIndices(Ljava/lang/String;)V

    const-string v1, "\u0000\u0001\u0002\u0003\u0004\u0005\u0006"

    invoke-virtual/range {v0 .. v1}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->exportNames(Ljava/lang/String;)V

    const/4 v1, 0x0

    const/4 v2, 0x0

    const-wide/16 v3, 0x0

    const/16 v5, 0xb

    invoke-virtual/range {v0 .. v5}, Lio/github/charlietap/chasm/declarations/construction/DeclarationsBuilder;->dataSegment(ZIJI)V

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
    .registers 16

    :try_start_0
    move-object v2, p0

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry0;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move v7, p4

    const/4 v3, 0x0

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v8, v2

    const/4 v3, 0x1

    aget-wide v9, p2, v3

    invoke-static/range {v5 .. v10}, Lchasm/dex/WasmModule$Code0;->f0(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IIJ)J

    move-result-wide v0

    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_14
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_14} :catch_15
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_14} :catch_19

    return-void

    :catch_15
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_19
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void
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

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v8, v2

    const/4 v3, 0x1

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v9, v2

    packed-switch v4, :pswitch_data_32

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    goto/16 :goto_19

    :goto_19
    :pswitch_19
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f1(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)I

    move-result v2

    goto/16 :goto_25

    :pswitch_1f
    invoke-static/range {v5 .. v9}, Lchasm/dex/WasmModule$Code0;->f4(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;III)I

    move-result v2

    goto/16 :goto_25

    :goto_25
    int-to-long v0, v2

    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_29
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_29} :catch_2a
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_29} :catch_2e

    return-void

    :catch_2a
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_2e
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void

    :pswitch_data_32
    .packed-switch 0x0
        :pswitch_19
        :pswitch_1f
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
    .registers 17

    :try_start_0
    move-object v2, p0

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry2;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move/from16 v7, p4

    const/4 v3, 0x0

    aget-wide v0, p2, v3

    long-to-int v2, v0

    move v8, v2

    const/4 v3, 0x1

    aget-wide v0, p2, v3

    long-to-int v2, v0

    invoke-static {v2}, Ljava/lang/Float;->intBitsToFloat(I)F

    move-result v2

    move v9, v2

    const/4 v3, 0x2

    aget-wide v0, p2, v3

    invoke-static {v0, v1}, Ljava/lang/Double;->longBitsToDouble(J)D

    move-result-wide v0

    move-wide v10, v0

    invoke-static/range {v5 .. v11}, Lchasm/dex/WasmModule$Code0;->f2(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;IIFD)D

    move-result-wide v0

    invoke-static {v0, v1}, Ljava/lang/Double;->doubleToRawLongBits(D)J

    move-result-wide v0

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
    .registers 14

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

    packed-switch v4, :pswitch_data_2e

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    goto/16 :goto_14

    :goto_14
    :pswitch_14
    invoke-static/range {v5 .. v8}, Lchasm/dex/WasmModule$Code0;->f3(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I

    move-result v2

    goto/16 :goto_20

    :pswitch_1a
    invoke-static/range {v5 .. v8}, Lchasm/dex/WasmModule$Code0;->f6(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;II)I

    move-result v2

    goto/16 :goto_20

    :goto_20
    int-to-long v0, v2

    const/4 v3, 0x0

    aput-wide v0, p2, v3
    :try_end_24
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_24} :catch_25
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_24} :catch_29

    return-void

    :catch_25
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_29
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->guestHeapExhausted()Ljava/lang/Void;

    return-void

    nop

    :pswitch_data_2e
    .packed-switch 0x0
        :pswitch_14
        :pswitch_1a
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
    .registers 13

    :try_start_0
    move-object v2, p0

    iget-object v5, v2, Lchasm/dex/WasmModule$Entry4;->binding:Lchasm/dex/WasmModule$Binding;

    move-object v6, p1

    move v7, p4

    invoke-static/range {v5 .. v7}, Lchasm/dex/WasmModule$Code0;->f5(Lchasm/dex/WasmModule$Binding;Lio/github/charlietap/chasm/runtime/execution/ExecutionContext;I)V
    :try_end_8
    .catch Ljava/lang/StackOverflowError; {:try_start_0 .. :try_end_8} :catch_9
    .catch Ljava/lang/OutOfMemoryError; {:try_start_0 .. :try_end_8} :catch_d

    return-void

    :catch_9
    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->callStackExhausted()Ljava/lang/Void;

    return-void

    :catch_d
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

    new-instance v4, Lchasm/dex/WasmModule$Entry3;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry3;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x3

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry1;

    const/4 v3, 0x1

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry1;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x4

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry4;

    const/4 v3, 0x0

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry4;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x5

    invoke-virtual {p0, v2, v4}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->install(ILio/github/charlietap/chasm/runtime/function/CompiledFunction;)V

    new-instance v4, Lchasm/dex/WasmModule$Entry3;

    const/4 v3, 0x1

    invoke-direct {v4, p1, v3}, Lchasm/dex/WasmModule$Entry3;-><init>(Lchasm/dex/WasmModule$Binding;I)V

    const/4 v2, 0x6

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

    const/4 v0, 0x0

    invoke-virtual {p1, v0}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->memory(I)Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;

    move-result-object v1

    invoke-static {v1}, Lio/github/charlietap/chasm/runtime/compiled/CompiledMemory;->requireByteArray(Lio/github/charlietap/chasm/runtime/instance/MemoryInstance;)V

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
