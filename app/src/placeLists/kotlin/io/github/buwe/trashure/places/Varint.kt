package io.github.buwe.trashure.places

import java.io.DataOutputStream

/** Writes [value] zigzag-encoded as a varint: small numbers of either sign take one byte. */
internal fun DataOutputStream.writeVarint(value: Long) {
    var rest = (value shl 1) xor (value shr Long.SIZE_BITS - 1)
    while (rest and LOW_BITS.inv() != 0L) {
        writeByte(((rest and LOW_BITS) or MORE).toInt())
        rest = rest ushr BITS_PER_BYTE
    }
    writeByte(rest.toInt())
}

private const val BITS_PER_BYTE = 7
private const val LOW_BITS = 0x7FL
private const val MORE = 0x80L
