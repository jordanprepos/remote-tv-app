package app.remotetv.control.androidtv

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Just enough protobuf wire format for the Android TV Remote v2 messages
 * (polo pairing + remotemessage), so the app needs no protoc build step.
 */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Long): ProtoWriter = apply {
        writeVarint(out, (field.toLong() shl 3) or 0L)
        writeVarint(out, value)
    }

    fun int(field: Int, value: Int): ProtoWriter = int(field, value.toLong())

    fun bytes(field: Int, value: ByteArray): ProtoWriter = apply {
        writeVarint(out, (field.toLong() shl 3) or 2L)
        writeVarint(out, value.size.toLong())
        out.write(value)
    }

    fun string(field: Int, value: String): ProtoWriter = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun message(field: Int, build: ProtoWriter.() -> Unit): ProtoWriter = bytes(field, ProtoWriter().apply(build).toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()
}

/** A decoded message: field number → values (Long for varints, ByteArray for length-delimited). */
class ProtoMessage(private val fields: Map<Int, List<Any>>) {
    fun has(field: Int) = fields.containsKey(field)
    fun long(field: Int): Long? = fields[field]?.firstOrNull() as? Long
    fun bytes(field: Int): ByteArray? = fields[field]?.firstOrNull() as? ByteArray
    fun message(field: Int): ProtoMessage? = bytes(field)?.let { parse(it) }

    companion object {
        fun parse(data: ByteArray): ProtoMessage {
            val fields = LinkedHashMap<Int, MutableList<Any>>()
            var i = 0
            fun varint(): Long {
                var result = 0L
                var shift = 0
                while (true) {
                    if (i >= data.size) throw EOFException("truncated varint")
                    val b = data[i++].toInt() and 0xFF
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b < 0x80) return result
                    shift += 7
                    if (shift > 63) throw IllegalArgumentException("varint too long")
                }
            }
            while (i < data.size) {
                val key = varint()
                val field = (key ushr 3).toInt()
                val value: Any = when ((key and 7).toInt()) {
                    0 -> varint()
                    1 -> data.copyOfRange(i, i + 8).also { i += 8 }
                    2 -> {
                        val len = varint().toInt()
                        if (len < 0 || i + len > data.size) throw EOFException("truncated field $field")
                        data.copyOfRange(i, i + len).also { i += len }
                    }
                    5 -> data.copyOfRange(i, i + 4).also { i += 4 }
                    else -> throw IllegalArgumentException("unsupported wire type in field $field")
                }
                fields.getOrPut(field) { mutableListOf() }.add(value)
            }
            return ProtoMessage(fields)
        }
    }
}

internal fun writeVarint(out: OutputStream, value: Long) {
    var v = value
    while (true) {
        if (v and 0x7FL.inv() == 0L) {
            out.write(v.toInt())
            return
        }
        out.write(((v and 0x7F) or 0x80).toInt())
        v = v ushr 7
    }
}

/** Messages on both ports are framed by a varint length prefix. */
internal fun writeFrame(out: OutputStream, payload: ByteArray) {
    val buf = ByteArrayOutputStream()
    writeVarint(buf, payload.size.toLong())
    buf.write(payload)
    out.write(buf.toByteArray())
    out.flush()
}

internal fun readFrame(input: InputStream): ByteArray {
    var len = 0
    var shift = 0
    while (true) {
        val b = input.read()
        if (b < 0) throw EOFException("connection closed")
        len = len or ((b and 0x7F) shl shift)
        if (b < 0x80) break
        shift += 7
        if (shift > 28) throw IllegalArgumentException("frame length too long")
    }
    val data = ByteArray(len)
    var read = 0
    while (read < len) {
        val n = input.read(data, read, len - read)
        if (n < 0) throw EOFException("connection closed")
        read += n
    }
    return data
}
