package com.rpgforge.app

import com.rpgforge.app.core.detector.BinaryIconExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BinaryIconExtractorTest {

    // Valid 67-byte 1x1 transparent PNG
    private val samplePng = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
        0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
        0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
        0x42, 0x60, 0x82.toByte()
    )

    @Test
    fun extractsEmbeddedPngFromIco() {
        val tmpDir = createTempDir("ico_test")
        try {
            val icoFile = File(tmpDir, "test.ico")
            val outPng = File(tmpDir, "out.png")

            // Build valid ICONDIR + 1 ICONDIRENTRY pointing at samplePng
            val bb = ByteBuffer.allocate(6 + 16 + samplePng.size).order(ByteOrder.LITTLE_ENDIAN)
            bb.putShort(0) // reserved
            bb.putShort(1) // type = ICO
            bb.putShort(1) // count = 1
            bb.put(0)      // width 256
            bb.put(0)      // height 256
            bb.put(0)      // colors
            bb.put(0)      // reserved
            bb.putShort(1) // planes
            bb.putShort(32) // bpp
            bb.putInt(samplePng.size)
            bb.putInt(22)  // offset
            bb.put(samplePng)
            icoFile.writeBytes(bb.array())

            assertTrue(BinaryIconExtractor.extractFromIco(icoFile, outPng))
            assertTrue(outPng.exists())
            assertEquals(samplePng.size, outPng.readBytes().size)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun decodes32BitDibPixelsCorrectly() {
        // 2x2 32-bit BGRA DIB (height=4 in header because ICO doubles height for XOR+AND)
        val bb = ByteBuffer.allocate(40 + 2 * 2 * 4 + 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(40) // header size
        bb.putInt(2)  // width
        bb.putInt(4)  // height * 2 (bottom-up)
        bb.putShort(1) // planes
        bb.putShort(32) // bpp
        bb.putInt(0)  // BI_RGB
        bb.putInt(16) // image size
        bb.putInt(0); bb.putInt(0); bb.putInt(0); bb.putInt(0)
        // Bottom row (y=1): Blue, Green
        bb.put(byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0xFF.toByte())) // BGRA -> Blue
        bb.put(byteArrayOf(0x00, 0xFF.toByte(), 0x00, 0xFF.toByte())) // BGRA -> Green
        // Top row (y=0): Red, White
        bb.put(byteArrayOf(0x00, 0x00, 0xFF.toByte(), 0xFF.toByte())) // BGRA -> Red
        bb.put(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())) // White

        val decoded = BinaryIconExtractor.decodeDibToArgb(bb.array())
        assertNotNull(decoded)
        val (w, h, pixels) = decoded!!
        assertEquals(2, w)
        assertEquals(2, h)
        assertEquals(0xFFFF0000.toInt(), pixels[0]) // top-left = Red
        assertEquals(0xFFFFFFFF.toInt(), pixels[1]) // top-right = White
        assertEquals(0xFF0000FF.toInt(), pixels[2]) // bottom-left = Blue
        assertEquals(0xFF00FF00.toInt(), pixels[3]) // bottom-right = Green
    }

    @Test
    fun extractsRtIconFromSyntheticPe32PlusExe() {
        val tmpDir = createTempDir("pe_test")
        try {
            val exeFile = File(tmpDir, "Game.exe")
            val outPng = File(tmpDir, "pe_icon.png")

            // Construct a minimal spec-compliant PE32+ executable with a .rsrc section at file offset 0x200 / RVA 0x1000
            val rsrcRva = 0x1000
            val rsrcFileOff = 0x200
            val peOff = 0x80
            val optSize = 240 // PE32+ optional header with 16 data directories
            val secTableOff = peOff + 4 + 20 + optSize

            // Build .rsrc tree:
            // 0x00: Level1 Dir (1 ID entry: id=3 RT_ICON -> subdir at 0x18)
            // 0x18: Level2 Dir (1 ID entry: id=1 -> subdir at 0x30)
            // 0x30: Level3 Dir (1 ID entry: lang=1033 -> data entry at 0x48)
            // 0x48: IMAGE_RESOURCE_DATA_ENTRY (rva = rsrcRva + 0x58, size = samplePng.size)
            // 0x58: samplePng bytes
            val rsrc = ByteBuffer.allocate(0x58 + samplePng.size).order(ByteOrder.LITTLE_ENDIAN)
            // Level 1 (0x00)
            rsrc.putShort(12, 0); rsrc.putShort(14, 1)
            rsrc.putInt(16, 3); rsrc.putInt(20, (0x80000000L or 0x18L).toInt())
            // Level 2 (0x18)
            rsrc.putShort(0x18 + 12, 0); rsrc.putShort(0x18 + 14, 1)
            rsrc.putInt(0x18 + 16, 1); rsrc.putInt(0x18 + 20, (0x80000000L or 0x30L).toInt())
            // Level 3 (0x30)
            rsrc.putShort(0x30 + 12, 0); rsrc.putShort(0x30 + 14, 1)
            rsrc.putInt(0x30 + 16, 1033); rsrc.putInt(0x30 + 20, 0x48)
            // Data Entry (0x48)
            rsrc.putInt(0x48, rsrcRva + 0x58)
            rsrc.putInt(0x48 + 4, samplePng.size)
            // Payload (0x58)
            rsrc.position(0x58)
            rsrc.put(samplePng)

            val totalSize = rsrcFileOff + rsrc.capacity()
            val pe = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
            // DOS header
            pe.putShort(0, 0x5A4D) // "MZ"
            pe.putInt(0x3C, peOff)
            // PE signature
            pe.putInt(peOff, 0x00004550) // "PE\0\0"
            // COFF header
            pe.putShort(peOff + 4 + 2, 1) // 1 section
            pe.putShort(peOff + 4 + 16, optSize.toShort())
            // Optional header (PE32+)
            val optOff = peOff + 24
            pe.putShort(optOff, 0x020B)
            // DataDirectory[2] (Resource Table) at optOff + 112 + 16
            pe.putInt(optOff + 112 + 16, rsrcRva)
            pe.putInt(optOff + 112 + 20, rsrc.capacity())
            // Section[0]: ".rsrc"
            pe.position(secTableOff)
            pe.put(".rsrc\u0000\u0000\u0000".toByteArray())
            pe.putInt(secTableOff + 8, rsrc.capacity())
            pe.putInt(secTableOff + 12, rsrcRva)
            pe.putInt(secTableOff + 16, rsrc.capacity())
            pe.putInt(secTableOff + 20, rsrcFileOff)
            // Copy .rsrc bytes
            pe.position(rsrcFileOff)
            pe.put(rsrc.array())

            exeFile.writeBytes(pe.array())

            assertTrue(BinaryIconExtractor.extractFromPeExecutable(exeFile, outPng))
            assertTrue(outPng.exists())
            assertEquals(samplePng.size, outPng.readBytes().size)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
