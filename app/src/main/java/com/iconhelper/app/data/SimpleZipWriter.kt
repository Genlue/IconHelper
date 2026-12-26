package com.iconhelper.app.data

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Pure Kotlin ZIP 2.0 writer producing archives byte-level compatible with
 * HyperOS / MIUI Theme Manager (`com.android.thememanager`):
 * - NO streaming data descriptor (`flag_bits = 0x0000`, except UTF-8 `0x0800` only when non-ASCII)
 * - Exact `CRC32`, `compressedSize`, and `uncompressedSize` in BOTH Local File Header and Central Directory
 * - `versionMadeBy = 20` / `versionNeeded = 20` / `createSystem = 0` (matches reference MTZ)
 * - Explicit directory entries with `externalAttr = 0x10`, regular files with `externalAttr = 0x20`
 * - Supports `STORED` (zero double-compression for PNG/JPEG/nested `icons`) and pre-deflated `DEFLATED` for XMLs
 */
class SimpleZipWriter(private val target: OutputStream) : Closeable {

    private data class EntryRecord(
        val nameBytes: ByteArray,
        val isUtf8: Boolean,
        val method: Int,
        val dosTime: Int,
        val dosDate: Int,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localHeaderOffset: Long,
        val externalAttr: Int,
    )

    private val records = mutableListOf<EntryRecord>()
    private val writtenDirs = hashSetOf<String>()
    private var offset = 0L
    private var closed = false
    private val dosDateTime: Pair<Int, Int> = currentDosDateTime()

    val bytesWritten: Long get() = offset

    /** Writes explicit directory entry (and any missing parent directories). */
    fun addDirectory(rawPath: String) {
        val clean = rawPath.replace('\\', '/').trim('/').ifEmpty { return }
        val parts = clean.split('/')
        var current = ""
        for (part in parts) {
            current = if (current.isEmpty()) "$part/" else "$current$part/"
            if (!writtenDirs.add(current)) continue
            writeRawEntry(
                name = current,
                method = METHOD_STORED,
                crc = 0L,
                uncompressedSize = 0L,
                compressedData = ByteArray(0),
                externalAttr = ATTR_DIR,
            )
        }
    }

    /** Writes a byte-array entry; compresses with DEFLATE level 6 when [compress] is true and smaller. */
    fun addBytes(rawPath: String, data: ByteArray, compress: Boolean = false) {
        val name = rawPath.replace('\\', '/').trimStart('/')
        if (name.contains('/')) {
            addDirectory(name.substringBeforeLast('/'))
        }
        val crc = computeCrc(data)
        if (compress && data.isNotEmpty()) {
            val deflated = deflateRaw(data)
            if (deflated.size < data.size) {
                writeRawEntry(
                    name = name,
                    method = METHOD_DEFLATED,
                    crc = crc,
                    uncompressedSize = data.size.toLong(),
                    compressedData = deflated,
                    externalAttr = ATTR_FILE,
                )
                return
            }
        }
        writeRawEntry(
            name = name,
            method = METHOD_STORED,
            crc = crc,
            uncompressedSize = data.size.toLong(),
            compressedData = data,
            externalAttr = ATTR_FILE,
        )
    }

    /** Streams a [File] entry using STORED method (computes CRC in a first fast streaming pass). */
    fun addFileStored(rawPath: String, file: File) {
        val name = rawPath.replace('\\', '/').trimStart('/')
        if (name.contains('/')) {
            addDirectory(name.substringBeforeLast('/'))
        }
        val crc32 = CRC32()
        val buf = ByteArray(64 * 1024)
        var size = 0L
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                crc32.update(buf, 0, n)
                size += n
            }
        }
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val isUtf8 = nameBytes.any { it.toInt() < 0 }
        val flags = if (isUtf8) FLAG_UTF8 else 0
        val crc = crc32.value
        val localOffset = offset

        writeLocalHeader(nameBytes, flags, METHOD_STORED, dosDateTime.first, dosDateTime.second, crc, size, size)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                target.write(buf, 0, n)
                offset += n
            }
        }
        records += EntryRecord(
            nameBytes = nameBytes,
            isUtf8 = isUtf8,
            method = METHOD_STORED,
            dosTime = dosDateTime.first,
            dosDate = dosDateTime.second,
            crc = crc,
            compressedSize = size,
            uncompressedSize = size,
            localHeaderOffset = localOffset,
            externalAttr = ATTR_FILE,
        )
    }

    private fun writeRawEntry(
        name: String,
        method: Int,
        crc: Long,
        uncompressedSize: Long,
        compressedData: ByteArray,
        externalAttr: Int,
    ) {
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val isUtf8 = nameBytes.any { it.toInt() < 0 }
        val flags = if (isUtf8) FLAG_UTF8 else 0
        val localOffset = offset
        val compSize = compressedData.size.toLong()

        writeLocalHeader(nameBytes, flags, method, dosDateTime.first, dosDateTime.second, crc, compSize, uncompressedSize)
        if (compressedData.isNotEmpty()) {
            target.write(compressedData)
            offset += compSize
        }
        records += EntryRecord(
            nameBytes = nameBytes,
            isUtf8 = isUtf8,
            method = method,
            dosTime = dosDateTime.first,
            dosDate = dosDateTime.second,
            crc = crc,
            compressedSize = compSize,
            uncompressedSize = uncompressedSize,
            localHeaderOffset = localOffset,
            externalAttr = externalAttr,
        )
    }

    private fun writeLocalHeader(
        nameBytes: ByteArray,
        flags: Int,
        method: Int,
        dosTime: Int,
        dosDate: Int,
        crc: Long,
        compressedSize: Long,
        uncompressedSize: Long,
    ) {
        val hdr = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putInt(0x04034B50)                    // Local file header signature
        hdr.putShort(20)                          // Version needed to extract (2.0)
        hdr.putShort(flags.toShort())             // General purpose bit flag (no bit 3!)
        hdr.putShort(method.toShort())            // Compression method
        hdr.putShort(dosTime.toShort())
        hdr.putShort(dosDate.toShort())
        hdr.putInt(crc.toInt())
        hdr.putInt(compressedSize.toInt())
        hdr.putInt(uncompressedSize.toInt())
        hdr.putShort(nameBytes.size.toShort())
        hdr.putShort(0)                           // Extra field length
        target.write(hdr.array())
        target.write(nameBytes)
        offset += 30L + nameBytes.size
    }

    override fun close() {
        if (closed) return
        closed = true
        val cdOffset = offset
        var cdSize = 0L

        for (r in records) {
            val flags = if (r.isUtf8) FLAG_UTF8 else 0
            val cd = ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN)
            cd.putInt(0x02014B50)                 // Central file header signature
            cd.putShort(20)                       // Version made by (2.0, MS-DOS/FAT = 0)
            cd.putShort(20)                       // Version needed to extract (2.0)
            cd.putShort(flags.toShort())          // General purpose bit flag
            cd.putShort(r.method.toShort())
            cd.putShort(r.dosTime.toShort())
            cd.putShort(r.dosDate.toShort())
            cd.putInt(r.crc.toInt())
            cd.putInt(r.compressedSize.toInt())
            cd.putInt(r.uncompressedSize.toInt())
            cd.putShort(r.nameBytes.size.toShort())
            cd.putShort(0)                        // Extra field length
            cd.putShort(0)                        // File comment length
            cd.putShort(0)                        // Disk number start
            cd.putShort(0)                        // Internal file attributes
            cd.putInt(r.externalAttr)             // External file attributes
            cd.putInt(r.localHeaderOffset.toInt())
            target.write(cd.array())
            target.write(r.nameBytes)
            cdSize += 46L + r.nameBytes.size
        }

        val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocd.putInt(0x06054B50)                   // End of central dir signature
        eocd.putShort(0)                          // Number of this disk
        eocd.putShort(0)                          // Disk where central directory starts
        eocd.putShort(records.size.toShort())     // Entries on this disk
        eocd.putShort(records.size.toShort())     // Total entries
        eocd.putInt(cdSize.toInt())
        eocd.putInt(cdOffset.toInt())
        eocd.putShort(0)                          // Comment length
        target.write(eocd.array())
        offset += cdSize + 22L
        target.flush()
    }

    private fun computeCrc(data: ByteArray): Long {
        val c = CRC32()
        c.update(data)
        return c.value
    }

    private fun deflateRaw(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        return try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream(data.size)
            val buf = ByteArray(8192)
            while (!deflater.finished()) {
                val count = deflater.deflate(buf)
                if (count > 0) out.write(buf, 0, count)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun currentDosDateTime(): Pair<Int, Int> {
        val cal = Calendar.getInstance()
        val year = (cal.get(Calendar.YEAR) - 1980).coerceIn(0, 127)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val second = cal.get(Calendar.SECOND) / 2
        val dosTime = (hour shl 11) or (minute shl 5) or second
        val dosDate = (year shl 9) or (month shl 5) or day
        return dosTime to dosDate
    }

    companion object {
        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8
        private const val FLAG_UTF8 = 0x0800
        private const val ATTR_DIR = 0x10
        private const val ATTR_FILE = 0x20
    }
}
