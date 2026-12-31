.class final Lchasm/dex/WasmModule$Binding;
.super Ljava/lang/Object;


# direct methods
.method constructor <init>(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 3

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V

    return-void
.end method

.class final Lchasm/dex/WasmModule$Constants;
.super Ljava/lang/Object;


# direct methods
.method private static global0(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 18

    move-object/from16 v11, p0

    const/4 v4, 0x7

    move v13, v4

    const-wide/16 v2, 0x10

    invoke-virtual {v11, v2, v3}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->chargeAllocation(J)V

    const/4 v6, 0x0

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->rtt(I)Ljava/lang/Object;

    move-result-object v9

    check-cast v9, Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    new-instance v7, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/Struct_I1_R0__I;

    invoke-direct {v7, v9}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/Struct_I1_R0__I;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;)V

    move v4, v13

    iput v4, v7, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/Struct_I1_R0__I;->i0:I

    move-object v13, v7

    const/4 v6, 0x0

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->referenceGlobal(I)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;

    move-object v8, v13

    iput-object v8, v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;->value:Ljava/lang/Object;

    return-void
.end method

.method private static global1(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 20

    move-object/from16 v11, p0

    const/4 v4, 0x1

    move v13, v4

    const/4 v4, 0x2

    move v15, v4

    const-wide/16 v2, 0x22

    invoke-virtual {v11, v2, v3}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->chargeAllocation(J)V

    const/4 v6, 0x2

    new-array v9, v6, [B

    move v4, v13

    int-to-byte v4, v4

    const/4 v6, 0x0

    aput-byte v4, v9, v6

    move v4, v15

    int-to-byte v4, v4

    const/4 v6, 0x1

    aput-byte v4, v9, v6

    const/4 v6, 0x1

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->rtt(I)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    new-instance v7, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;

    invoke-direct {v7, v8, v9}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;[B)V

    move-object v13, v7

    const/4 v6, 0x1

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->referenceGlobal(I)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;

    move-object v8, v13

    iput-object v8, v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;->value:Ljava/lang/Object;

    return-void
.end method

.method private static global2(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 18

    move-object/from16 v11, p0

    const/4 v4, 0x3

    move v13, v4

    move v4, v13

    const-wide/16 v2, 0x10

    invoke-virtual {v11, v2, v3}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->chargeAllocation(J)V

    new-instance v7, Lio/github/charlietap/chasm/reference/I31Reference;

    invoke-direct {v7, v4}, Lio/github/charlietap/chasm/reference/I31Reference;-><init>(I)V

    move-object v13, v7

    const/4 v6, 0x2

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->referenceGlobal(I)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;

    move-object v8, v13

    iput-object v8, v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;->value:Ljava/lang/Object;

    return-void
.end method

.method private static global3(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 18

    move-object/from16 v11, p0

    const/16 v4, 0x8

    move v13, v4

    move v6, v13

    const v5, 0xffffe0

    invoke-static {v6, v5}, Lio/github/charlietap/chasm/runtime/compiled/gc/ManagedOps;->checkArrayLengthWithin(II)I

    const/4 v5, 0x0

    invoke-virtual {v11, v6, v5}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->chargeArray(II)V

    new-array v9, v6, [B

    const/4 v6, 0x1

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->rtt(I)Ljava/lang/Object;

    move-result-object v8

    check-cast v8, Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    new-instance v7, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;

    invoke-direct {v7, v8, v9}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/I8Array;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;[B)V

    move-object v13, v7

    const/4 v6, 0x3

    invoke-virtual {v11, v6}, Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;->referenceGlobal(I)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;

    move-object v8, v13

    iput-object v8, v7, Lio/github/charlietap/chasm/runtime/compiled/gc/ReferenceGlobal;->value:Ljava/lang/Object;

    return-void
.end method

.method static initialize(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V
    .registers 1

    invoke-static {p0}, Lchasm/dex/WasmModule$Constants;->global0(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    invoke-static {p0}, Lchasm/dex/WasmModule$Constants;->global1(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    invoke-static {p0}, Lchasm/dex/WasmModule$Constants;->global2(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    invoke-static {p0}, Lchasm/dex/WasmModule$Constants;->global3(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

    return-void
.end method

.class final Lchasm/dex/WasmModule$Structs0;
.super Ljava/lang/Object;


# direct methods
.method static newStruct(ILio/github/charlietap/chasm/runtime/compiled/gc/Rtt;)Lio/github/charlietap/chasm/runtime/compiled/gc/CompiledStruct;
    .registers 5

    packed-switch p0, :pswitch_data_e

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    const/4 v0, 0x0

    return-object v0

    :pswitch_8
    new-instance v0, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/Struct_I1_R0__I;

    invoke-direct {v0, p1}, Lio/github/charlietap/chasm/runtime/compiled/gc/storage/Struct_I1_R0__I;-><init>(Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;)V

    return-object v0

    :pswitch_data_e
    .packed-switch 0x0
        :pswitch_8
    .end packed-switch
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

    const-string v1, "chasm.dex.WasmModule$Binding"

    aput-object v1, p0, v0

    const/4 v0, 0x1

    const-string v1, "chasm.dex.WasmModule$Structs0"

    aput-object v1, p0, v0

    const/4 v0, 0x2

    const-string v1, "chasm.dex.WasmModule$Constants"

    aput-object v1, p0, v0

    return-void
.end method


# virtual methods
.method public byteArrayBaseOffset()J
    .registers 3

    const-wide/16 v0, -0x1

    return-wide v0
.end method

.method public classes()[Ljava/lang/String;
    .registers 3

    const/4 v0, 0x3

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

    const-wide/32 v0, 0x1000000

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

    invoke-static {p1}, Lchasm/dex/WasmModule$Constants;->initialize(Lio/github/charlietap/chasm/runtime/compiled/CodeInstallation;)V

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

.method public moduleKey()J
    .registers 3

    const-wide v0, 0x20ef3327b773a821L    # 4.765673962357409E-150

    return-wide v0
.end method

.method public newStruct(ILjava/lang/Object;)Ljava/lang/Object;
    .registers 5

    div-int/lit16 v0, p1, 0x80

    packed-switch v0, :pswitch_data_12

    invoke-static {}, Lio/github/charlietap/chasm/runtime/compiled/CompiledRuntime;->unreachable()Ljava/lang/Void;

    const/4 v0, 0x0

    return-object v0

    :pswitch_a
    move-object v1, p2

    check-cast v1, Lio/github/charlietap/chasm/runtime/compiled/gc/Rtt;

    invoke-static {p1, v1}, Lchasm/dex/WasmModule$Structs0;->newStruct(ILio/github/charlietap/chasm/runtime/compiled/gc/Rtt;)Lio/github/charlietap/chasm/runtime/compiled/gc/CompiledStruct;

    move-result-object v0

    return-object v0

    :pswitch_data_12
    .packed-switch 0x0
        :pswitch_a
    .end packed-switch
.end method

.method public resourceRoot()Ljava/lang/String;
    .registers 3

    const-string v0, "chasm/dex/WasmModule"

    return-object v0
.end method

.method public runtimeAbi()I
    .registers 3

    const/16 v0, 0xc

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

.method public trapSitesStamp()J
    .registers 3

    const-wide v0, 0x10d3a73e2eL

    return-wide v0
.end method
