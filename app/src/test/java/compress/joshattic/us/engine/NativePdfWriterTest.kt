package compress.joshattic.us.engine

import compress.joshattic.us.model.CompressorUiState
import compress.joshattic.us.model.MediaType
import compress.joshattic.us.model.PdfCompressionMode
import compress.joshattic.us.model.PhotoBackgroundMode
import compress.joshattic.us.model.PhotoCompressionMode
import compress.joshattic.us.model.TargetSizeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

class NativePdfWriterTest {

    @Test
    fun write_generatesValidPdf14WithDctAndFlateStreams() {
        val rawRgb = ByteArray(4 * 4 * 3) { (it % 255).toByte() }
        val flateData = NativePdfWriter.deflateBytes(rawRgb)
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())

        val pages = listOf(
            NativePdfWriter.PdfImagePage(
                pageWidthPt = 595,
                pageHeightPt = 842,
                pixelWidth = 4,
                pixelHeight = 4,
                data = fakeJpeg,
                filter = NativePdfWriter.StreamFilter.DCT_DECODE
            ),
            NativePdfWriter.PdfImagePage(
                pageWidthPt = 595,
                pageHeightPt = 842,
                pixelWidth = 4,
                pixelHeight = 4,
                data = flateData,
                filter = NativePdfWriter.StreamFilter.FLATE_DECODE
            )
        )

        val out = ByteArrayOutputStream()
        NativePdfWriter.write(pages, out)
        val pdfText = out.toByteArray().toString(StandardCharsets.ISO_8859_1)

        assertTrue(pdfText.startsWith("%PDF-1.4\n"))
        assertTrue(pdfText.contains("/Count 2"))
        assertTrue(pdfText.contains("/Filter /DCTDecode"))
        assertTrue(pdfText.contains("/Filter /FlateDecode"))
        assertTrue(pdfText.contains("xref\n"))
        assertTrue(pdfText.trimEnd().endsWith("%%EOF"))
    }

    @Test
    fun uiState_computesTargetBytesAndAllowLargerOutput() {
        val photoState = CompressorUiState(
            mediaType = MediaType.PHOTO,
            photoCompressionMode = PhotoCompressionMode.TARGET_SIZE,
            photoTargetSizeValue = 250f,
            photoTargetSizeUnit = TargetSizeUnit.KB
        )
        assertEquals(250 * 1024L, photoState.photoTargetSizeBytes)
        assertFalse(photoState.allowLargerOutput)

        val cutoutState = photoState.copy(photoBackgroundMode = PhotoBackgroundMode.REMOVE_TRANSPARENT)
        assertTrue(cutoutState.allowLargerOutput)

        val pdfState = CompressorUiState(
            mediaType = MediaType.PDF,
            pdfCompressionMode = PdfCompressionMode.LOSSLESS,
            pdfTargetSizeValue = 3f,
            pdfTargetSizeUnit = TargetSizeUnit.MB
        )
        assertEquals(3 * 1024 * 1024L, pdfState.pdfTargetSizeBytes)
        assertFalse(pdfState.allowLargerOutput)
    }

    @Test
    fun jpegLosslessStripper_removesApp1ExifAndPreservesScanData() {
        // SOI + APP1 (length 6: 00 06 + "EXIF") + SOS (FF DA 01 02 03) + EOI (FF D9)
        val fakeJpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE1.toByte(), 0x00, 0x06, 'E'.code.toByte(), 'X'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(),
            0xFF.toByte(), 0xDA.toByte(), 0x01, 0x02, 0x03,
            0xFF.toByte(), 0xD9.toByte()
        )
        val stripped = PhotoCompressionEngine.stripJpegMetadataLossless(fakeJpeg)
        assertTrue(stripped != null)
        assertTrue(stripped!!.size < fakeJpeg.size)
        // SOI (2) + SOS+data+EOI (7) = 9 bytes
        assertEquals(9, stripped.size)
    }
}
