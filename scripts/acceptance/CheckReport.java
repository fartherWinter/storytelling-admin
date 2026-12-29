import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;

// Read the downloaded PDF, including its embedded Chinese font's character map.
class CheckReport {
    public static void main(String[] args) throws Exception {
        PdfReader reader = new PdfReader(args[0]);
        StringBuilder text = new StringBuilder();
        try {
            for (int n = 1; n <= reader.getNumberOfPages(); n++) text.append(PdfTextExtractor.getTextFromPage(reader, n));
        } finally { reader.close(); }
        String content = text.toString().replaceAll("\\s+", "");
        if (!content.contains("客户名称") || !content.contains(args[1]) || content.contains(args[2])) {
            throw new IllegalStateException("PDF content did not match the selected customers");
        }
    }
}
