package io.github.charlietap.chasm.compiler.backend.analysis.form

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.ArrayElement
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.cir.TypeIndex

@InternalChasmApi
sealed interface AggregateForm {

    class StructNew(
        val type: TypeIndex,
        val firstFieldSlot: Int?,
        val destination: Int,
    ) : AggregateForm

    class StructGet(
        val address: Int,
        val type: TypeIndex,
        val field: Int,
        val destination: Int,
        val signed: Boolean?,
    ) : AggregateForm

    class StructSet(
        val address: Int,
        val type: TypeIndex,
        val field: Int,
        val value: Operand,
    ) : AggregateForm

    class RefCastStructGet(
        val reference: Int,
        val typeTest: ReferenceType,
        val type: TypeIndex,
        val field: Int,
        val destination: Int,
    ) : AggregateForm

    class StructGetStructGet(
        val instruction: AggregateInstruction.StructGetStructGetS,
    ) : AggregateForm

    class LocalSetStructGet(
        val local: Int,
        val source: Int,
        val type: TypeIndex,
        val field: Int,
        val destination: Int,
    ) : AggregateForm

    class ArrayNew(
        val type: TypeIndex,
        val size: Operand,
        val value: Operand?,
        val destination: Int,
    ) : AggregateForm

    class ArrayNewFixed(
        val type: TypeIndex,
        val firstElementSlot: Int,
        val size: Int,
        val destination: Int,
    ) : AggregateForm

    class ArrayGet(
        val address: Int,
        val type: TypeIndex,
        val index: Operand,
        val destination: Int,
        val signed: Boolean?,
    ) : AggregateForm

    class ArraySet(
        val address: Int,
        val type: TypeIndex,
        val index: Operand,
        val value: Operand,
    ) : AggregateForm

    class ArrayLen(
        val address: Int,
        val element: ArrayElement?,
        val destination: Int,
    ) : AggregateForm

    class ArrayCopy(
        val destinationAddress: Int,
        val destinationOffset: Operand,
        val sourceAddress: Int,
        val sourceOffset: Operand,
        val count: Operand,
    ) : AggregateForm

    class ArrayFill(
        val address: Int,
        val type: TypeIndex,
        val offset: Operand,
        val value: Operand,
        val count: Operand,
    ) : AggregateForm

    class ArrayNewData(
        val type: TypeIndex,
        val data: Int,
        val fieldWidth: Int,
        val sourceOffset: Operand,
        val length: Operand,
        val destination: Int,
    ) : AggregateForm

    class ArrayNewElements(
        val type: TypeIndex,
        val element: Int,
        val sourceOffset: Operand,
        val length: Operand,
        val destination: Int,
    ) : AggregateForm

    class ArrayInitData(
        val address: Int,
        val destinationOffset: Operand,
        val data: Int,
        val sourceOffset: Operand,
        val count: Operand,
        val fieldWidth: Int,
    ) : AggregateForm

    class ArrayInitElements(
        val address: Int,
        val destinationOffset: Operand,
        val element: Int,
        val sourceOffset: Operand,
        val count: Operand,
    ) : AggregateForm

    class RefI31(
        val value: Operand,
        val destination: Int,
    ) : AggregateForm

    class I31Get(
        val value: Int,
        val destination: Int,
        val signed: Boolean,
    ) : AggregateForm

    class ConvertReference(
        val source: Int,
        val destination: Int,
    ) : AggregateForm
}

@InternalChasmApi
fun AggregateInstruction.aggregateForm(): AggregateForm {
    return when (val i = this) {
        is AggregateInstruction.StructNewS -> AggregateForm.StructNew(i.type, i.firstFieldSlot, i.destinationSlot)
        is AggregateInstruction.StructNewDefaultS -> AggregateForm.StructNew(i.type, null, i.destinationSlot)
        is AggregateInstruction.StructGetS -> AggregateForm.StructGet(i.addressSlot, i.type, i.fieldIndex, i.destinationSlot, null)
        is AggregateInstruction.StructGetSignedS -> AggregateForm.StructGet(i.addressSlot, i.type, i.fieldIndex, i.destinationSlot, true)
        is AggregateInstruction.StructGetUnsignedS -> AggregateForm.StructGet(i.addressSlot, i.type, i.fieldIndex, i.destinationSlot, false)
        is AggregateInstruction.StructSetI -> AggregateForm.StructSet(i.addressSlot, i.type, i.fieldIndex, immediate(i.value))
        is AggregateInstruction.StructSetS -> AggregateForm.StructSet(i.addressSlot, i.type, i.fieldIndex, slot(i.valueSlot))
        is AggregateInstruction.RefCastStructGetS -> AggregateForm.RefCastStructGet(i.referenceSlot, i.typeTest, i.type, i.fieldIndex, i.destinationSlot)
        is AggregateInstruction.StructGetStructGetS -> AggregateForm.StructGetStructGet(i)
        is AggregateInstruction.LocalSetStructGetS -> AggregateForm.LocalSetStructGet(i.localSlot, i.sourceSlot, i.type, i.fieldIndex, i.destinationSlot)
        is AggregateInstruction.ArrayNewDefaultI -> AggregateForm.ArrayNew(i.type, immediate(i.size.toLong()), null, i.destinationSlot)
        is AggregateInstruction.ArrayNewDefaultS -> AggregateForm.ArrayNew(i.type, slot(i.sizeSlot), null, i.destinationSlot)
        is AggregateInstruction.ArrayNewIi -> AggregateForm.ArrayNew(i.type, immediate(i.size.toLong()), immediate(i.value), i.destinationSlot)
        is AggregateInstruction.ArrayNewIs -> AggregateForm.ArrayNew(i.type, immediate(i.size.toLong()), slot(i.valueSlot), i.destinationSlot)
        is AggregateInstruction.ArrayNewSi -> AggregateForm.ArrayNew(i.type, slot(i.sizeSlot), immediate(i.value), i.destinationSlot)
        is AggregateInstruction.ArrayNewSs -> AggregateForm.ArrayNew(i.type, slot(i.sizeSlot), slot(i.valueSlot), i.destinationSlot)
        is AggregateInstruction.ArrayNewFixedS -> AggregateForm.ArrayNewFixed(i.type, i.firstElementSlot, i.size, i.destinationSlot)
        is AggregateInstruction.ArrayGetI -> AggregateForm.ArrayGet(i.addressSlot, i.type, immediate(i.field.toLong()), i.destinationSlot, null)
        is AggregateInstruction.ArrayGetS -> AggregateForm.ArrayGet(i.addressSlot, i.type, slot(i.fieldSlot), i.destinationSlot, null)
        is AggregateInstruction.ArrayGetSignedI -> AggregateForm.ArrayGet(i.addressSlot, i.type, immediate(i.field.toLong()), i.destinationSlot, true)
        is AggregateInstruction.ArrayGetSignedS -> AggregateForm.ArrayGet(i.addressSlot, i.type, slot(i.fieldSlot), i.destinationSlot, true)
        is AggregateInstruction.ArrayGetUnsignedI -> AggregateForm.ArrayGet(i.addressSlot, i.type, immediate(i.field.toLong()), i.destinationSlot, false)
        is AggregateInstruction.ArrayGetUnsignedS -> AggregateForm.ArrayGet(i.addressSlot, i.type, slot(i.fieldSlot), i.destinationSlot, false)
        is AggregateInstruction.ArraySetIi -> AggregateForm.ArraySet(i.addressSlot, i.type, immediate(i.field.toLong()), immediate(i.value))
        is AggregateInstruction.ArraySetIs -> AggregateForm.ArraySet(i.addressSlot, i.type, slot(i.fieldSlot), immediate(i.value))
        is AggregateInstruction.ArraySetSi -> AggregateForm.ArraySet(i.addressSlot, i.type, immediate(i.field.toLong()), slot(i.valueSlot))
        is AggregateInstruction.ArraySetSs -> AggregateForm.ArraySet(i.addressSlot, i.type, slot(i.fieldSlot), slot(i.valueSlot))
        is AggregateInstruction.ArrayLenS -> AggregateForm.ArrayLen(i.addressSlot, i.element, i.destinationSlot)
        is AggregateInstruction.RefI31I -> AggregateForm.RefI31(immediate(i.value.toLong()), i.destinationSlot)
        is AggregateInstruction.RefI31S -> AggregateForm.RefI31(slot(i.valueSlot), i.destinationSlot)
        is AggregateInstruction.I31GetSignedS -> AggregateForm.I31Get(i.valueSlot, i.destinationSlot, signed = true)
        is AggregateInstruction.I31GetUnsignedS -> AggregateForm.I31Get(i.valueSlot, i.destinationSlot, signed = false)
        is AggregateInstruction.AnyConvertExternS -> AggregateForm.ConvertReference(i.valueSlot, i.destinationSlot)
        is AggregateInstruction.ExternConvertAnyS -> AggregateForm.ConvertReference(i.valueSlot, i.destinationSlot)
        is AggregateInstruction.ArrayCopyIii -> AggregateForm.ArrayCopy(i.destinationAddressSlot, immediate(i.destinationOffset.toLong()), i.sourceAddressSlot, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayCopyIis -> AggregateForm.ArrayCopy(i.destinationAddressSlot, slot(i.destinationOffsetSlot), i.sourceAddressSlot, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayCopyIsi -> AggregateForm.ArrayCopy(i.destinationAddressSlot, immediate(i.destinationOffset.toLong()), i.sourceAddressSlot, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayCopyIss -> AggregateForm.ArrayCopy(i.destinationAddressSlot, slot(i.destinationOffsetSlot), i.sourceAddressSlot, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayCopySii -> AggregateForm.ArrayCopy(i.destinationAddressSlot, immediate(i.destinationOffset.toLong()), i.sourceAddressSlot, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayCopySis -> AggregateForm.ArrayCopy(i.destinationAddressSlot, slot(i.destinationOffsetSlot), i.sourceAddressSlot, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayCopySsi -> AggregateForm.ArrayCopy(i.destinationAddressSlot, immediate(i.destinationOffset.toLong()), i.sourceAddressSlot, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayCopySss -> AggregateForm.ArrayCopy(i.destinationAddressSlot, slot(i.destinationOffsetSlot), i.sourceAddressSlot, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayFillIii -> AggregateForm.ArrayFill(i.addressSlot, i.type, immediate(i.arrayElementOffset.toLong()), immediate(i.fillValue), immediate(i.elementsToFill.toLong()))
        is AggregateInstruction.ArrayFillIis -> AggregateForm.ArrayFill(i.addressSlot, i.type, slot(i.arrayElementOffsetSlot), immediate(i.fillValue), immediate(i.elementsToFill.toLong()))
        is AggregateInstruction.ArrayFillIsi -> AggregateForm.ArrayFill(i.addressSlot, i.type, immediate(i.arrayElementOffset.toLong()), slot(i.fillValueSlot), immediate(i.elementsToFill.toLong()))
        is AggregateInstruction.ArrayFillIss -> AggregateForm.ArrayFill(i.addressSlot, i.type, slot(i.arrayElementOffsetSlot), slot(i.fillValueSlot), immediate(i.elementsToFill.toLong()))
        is AggregateInstruction.ArrayFillSii -> AggregateForm.ArrayFill(i.addressSlot, i.type, immediate(i.arrayElementOffset.toLong()), immediate(i.fillValue), slot(i.elementsToFillSlot))
        is AggregateInstruction.ArrayFillSis -> AggregateForm.ArrayFill(i.addressSlot, i.type, slot(i.arrayElementOffsetSlot), immediate(i.fillValue), slot(i.elementsToFillSlot))
        is AggregateInstruction.ArrayFillSsi -> AggregateForm.ArrayFill(i.addressSlot, i.type, immediate(i.arrayElementOffset.toLong()), slot(i.fillValueSlot), slot(i.elementsToFillSlot))
        is AggregateInstruction.ArrayFillSss -> AggregateForm.ArrayFill(i.addressSlot, i.type, slot(i.arrayElementOffsetSlot), slot(i.fillValueSlot), slot(i.elementsToFillSlot))
        is AggregateInstruction.ArrayNewDataIi -> AggregateForm.ArrayNewData(i.type, i.data.index, i.fieldWidthInBytes, immediate(i.sourceOffset.toLong()), immediate(i.arrayLength.toLong()), i.destinationSlot)
        is AggregateInstruction.ArrayNewElementIi -> AggregateForm.ArrayNewElements(i.type, i.element.index, immediate(i.sourceOffset.toLong()), immediate(i.arrayLength.toLong()), i.destinationSlot)
        is AggregateInstruction.ArrayNewDataIs -> AggregateForm.ArrayNewData(i.type, i.data.index, i.fieldWidthInBytes, immediate(i.sourceOffset.toLong()), slot(i.arrayLengthSlot), i.destinationSlot)
        is AggregateInstruction.ArrayNewElementIs -> AggregateForm.ArrayNewElements(i.type, i.element.index, immediate(i.sourceOffset.toLong()), slot(i.arrayLengthSlot), i.destinationSlot)
        is AggregateInstruction.ArrayNewDataSi -> AggregateForm.ArrayNewData(i.type, i.data.index, i.fieldWidthInBytes, slot(i.sourceOffsetSlot), immediate(i.arrayLength.toLong()), i.destinationSlot)
        is AggregateInstruction.ArrayNewElementSi -> AggregateForm.ArrayNewElements(i.type, i.element.index, slot(i.sourceOffsetSlot), immediate(i.arrayLength.toLong()), i.destinationSlot)
        is AggregateInstruction.ArrayNewDataSs -> AggregateForm.ArrayNewData(i.type, i.data.index, i.fieldWidthInBytes, slot(i.sourceOffsetSlot), slot(i.arrayLengthSlot), i.destinationSlot)
        is AggregateInstruction.ArrayNewElementSs -> AggregateForm.ArrayNewElements(i.type, i.element.index, slot(i.sourceOffsetSlot), slot(i.arrayLengthSlot), i.destinationSlot)
        is AggregateInstruction.ArrayInitDataIii -> AggregateForm.ArrayInitData(i.addressSlot, immediate(i.destinationOffset.toLong()), i.data.index, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementIii -> AggregateForm.ArrayInitElements(i.addressSlot, immediate(i.destinationOffset.toLong()), i.element.index, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayInitDataIis -> AggregateForm.ArrayInitData(i.addressSlot, slot(i.destinationOffsetSlot), i.data.index, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementIis -> AggregateForm.ArrayInitElements(i.addressSlot, slot(i.destinationOffsetSlot), i.element.index, immediate(i.sourceOffset.toLong()), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayInitDataIsi -> AggregateForm.ArrayInitData(i.addressSlot, immediate(i.destinationOffset.toLong()), i.data.index, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementIsi -> AggregateForm.ArrayInitElements(i.addressSlot, immediate(i.destinationOffset.toLong()), i.element.index, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayInitDataIss -> AggregateForm.ArrayInitData(i.addressSlot, slot(i.destinationOffsetSlot), i.data.index, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementIss -> AggregateForm.ArrayInitElements(i.addressSlot, slot(i.destinationOffsetSlot), i.element.index, slot(i.sourceOffsetSlot), immediate(i.elementsToCopy.toLong()))
        is AggregateInstruction.ArrayInitDataSii -> AggregateForm.ArrayInitData(i.addressSlot, immediate(i.destinationOffset.toLong()), i.data.index, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementSii -> AggregateForm.ArrayInitElements(i.addressSlot, immediate(i.destinationOffset.toLong()), i.element.index, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayInitDataSis -> AggregateForm.ArrayInitData(i.addressSlot, slot(i.destinationOffsetSlot), i.data.index, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementSis -> AggregateForm.ArrayInitElements(i.addressSlot, slot(i.destinationOffsetSlot), i.element.index, immediate(i.sourceOffset.toLong()), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayInitDataSsi -> AggregateForm.ArrayInitData(i.addressSlot, immediate(i.destinationOffset.toLong()), i.data.index, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementSsi -> AggregateForm.ArrayInitElements(i.addressSlot, immediate(i.destinationOffset.toLong()), i.element.index, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot))
        is AggregateInstruction.ArrayInitDataSss -> AggregateForm.ArrayInitData(i.addressSlot, slot(i.destinationOffsetSlot), i.data.index, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot), i.fieldWidthInBytes)
        is AggregateInstruction.ArrayInitElementSss -> AggregateForm.ArrayInitElements(i.addressSlot, slot(i.destinationOffsetSlot), i.element.index, slot(i.sourceOffsetSlot), slot(i.elementsToCopySlot))
    }
}
