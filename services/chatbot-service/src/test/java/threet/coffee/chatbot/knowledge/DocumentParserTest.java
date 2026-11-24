package threet.coffee.chatbot.knowledge;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import java.nio.charset.StandardCharsets;
class DocumentParserTest {
    private final DocumentParser parser = new DocumentParser();
    @Test void validatesUtf8AndChunksWithOverlap() {
        var parsed = parser.parse("guide.md", "Cà phê ngon. ".repeat(300).getBytes(StandardCharsets.UTF_8));
        assertThat(parsed.text()).contains("Cà phê");
        assertThat(parsed.chunks()).hasSizeGreaterThan(1);
        assertThat(parsed.chunks()).allMatch(c -> c.length() <= 1800);
        assertThat(parsed.chunks().get(0).substring(1600)).isEqualTo(parsed.chunks().get(1).substring(0,200));
    }
    @Test void rejectsBinaryEmptyAndUnsupportedFiles() {
        assertThatThrownBy(() -> parser.parse("secret.exe", new byte[] {
            1
        }
        )).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("empty.txt", new byte[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("fake.pdf", "hello".getBytes())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("binary.txt", new byte[] {
            0,1,2
        }
        )).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void extractsRealPdfAndDocxAndRejectsScannedPdf() throws Exception {
        var output = new java.io.ByteArrayOutputStream();
        try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument()) {
            var page = new org.apache.pdfbox.pdmodel.PDPage();
            pdf.addPage(page);
            try (var stream = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, page)) {
                stream.beginText();
                stream.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                    org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(30, 700);
                stream.showText("Coffee knowledge");
                stream.endText();
            }
            pdf.save(output);
        }
        assertThat(parser.parse("coffee.pdf", output.toByteArray()).text()).contains("Coffee knowledge");
        output.reset();
        try (var doc = new org.apache.poi.xwpf.usermodel.XWPFDocument()) {
            doc.createParagraph().createRun().setText("Cà phê Việt Nam");
            doc.write(output);
        }
        assertThat(parser.parse("coffee.docx", output.toByteArray()).text()).contains("Cà phê Việt Nam");
        output.reset();
        try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            pdf.save(output);
        }
        assertThatThrownBy(() -> parser.parse("scan.pdf", output.toByteArray()))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("OCR");
    }
    @Test
    void capsExtractedTextAndUploadSize() {
        assertThatThrownBy(() -> parser.parse("large.txt", new byte[DocumentParser.MAX_BYTES + 1]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> parser.parse("long.txt", "a".repeat(DocumentParser.MAX_TEXT + 1).getBytes()))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
