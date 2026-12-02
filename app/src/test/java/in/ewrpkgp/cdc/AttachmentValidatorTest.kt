package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.model.PreviewKind
import `in`.ewrpkgp.cdc.data.security.AttachmentValidator
import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentValidatorTest {

    @Test
    fun acceptsValidPdfMagicBytes() {
        val pdfBytes = "%PDF-1.7\n1 0 obj\n<<>>\nendobj".toByteArray(Charsets.US_ASCII)
        val res = AttachmentValidator.inspectBytes(pdfBytes, "Test / JD: PDF")
        assertEquals("pdf", res.extension)
        assertEquals("application/pdf", res.mimeType)
        assertEquals(PreviewKind.PDF, res.previewKind)
        assertEquals("Test_JD_PDF.pdf", res.filename)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsHtmlSessionRedirectDisguisedAsAttachment() {
        val html = "<html><body>SSOAdministration login</body></html>".toByteArray(Charsets.UTF_8)
        AttachmentValidator.inspectBytes(html, "Notice")
    }

    @Test
    fun identifiesXlsxFromZipEntries() {
        val fakeZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "xl/workbook.xml".toByteArray(Charsets.ISO_8859_1)
        val res = AttachmentValidator.inspectBytes(fakeZip, "Shortlist")
        assertEquals("xlsx", res.extension)
        assertEquals(PreviewKind.DOWNLOAD, res.previewKind)
    }
}
