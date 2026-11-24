package threet.coffee.chatbot.knowledge;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.util.*;
import java.util.zip.*;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.springframework.stereotype.Component;
@Component public class DocumentParser {
    public static final int MAX_BYTES=10*1024*1024, MAX_TEXT=200_000;
    public record Parsed(String text,String contentType,List<String> chunks) {
    }
    public Parsed parse(String filename,byte[] bytes) {
        if(bytes.length==0) throw new IllegalArgumentException("Tệp không có nội dung.");
        if(bytes.length>MAX_BYTES) throw new IllegalArgumentException("Tệp vượt quá giới hạn 10 MB.");
        String lower=filename.toLowerCase(Locale.ROOT), text, type;
        try {
            if(lower.endsWith(".pdf")) {
                if(bytes.length<5 || !new String(bytes,0,5,StandardCharsets.US_ASCII).equals("%PDF-")) throw new IllegalArgumentException("Tệp PDF không hợp lệ.");
                try(var pdf=Loader.loadPDF(bytes)) {
                    if(pdf.isEncrypted() || pdf.getNumberOfPages()>200) throw new IllegalArgumentException("PDF phải không mã hóa và không quá 200 trang.");
                    var writer=new BoundedWriter();
                    new PDFTextStripper().writeText(pdf,writer);
                    text=writer.toString();
                }
                type="application/pdf";
            }
            else if(lower.endsWith(".docx")) {
                validateZip(bytes);
                try(var doc=new XWPFDocument(new ByteArrayInputStream(bytes));
                var extractor=new XWPFWordExtractor(doc)) {
                    text=extractor.getText();
                }
                type="application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            }
            else if(lower.endsWith(".txt") || lower.endsWith(".md")) {
                text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
                if(text.chars().anyMatch(c -> c==0 || (c<32 && c!='\n' && c!='\r' && c!='\t'))) throw new IllegalArgumentException("Tệp văn bản phải là UTF-8 hợp lệ.");
                type=lower.endsWith(".md")?"text/markdown":"text/plain";
            }
            else throw new IllegalArgumentException("Chỉ hỗ trợ PDF, DOCX, TXT và Markdown.");
        }
        catch(IllegalArgumentException ex) {
            throw ex;
        }
        catch(Exception ex) {
            throw new IllegalArgumentException("Không đọc được tài liệu. Kiểm tra định dạng hoặc mã hóa UTF-8.");
        }
        text=text.replace("\r\n","\n").replace('\r','\n').replace("\u0000","").strip();
        if(text.isBlank()) throw new IllegalArgumentException("Không tìm thấy văn bản. PDF scan cần được OCR trước khi tải lên.");
        if(text.length()>MAX_TEXT) throw new IllegalArgumentException("Tài liệu vượt quá giới hạn 200.000 ký tự.");
        List<String> chunks=new ArrayList<>();
        for(int start=0;
        start<text.length();
        start+=1600) {
            int end=Math.min(text.length(),start+1800);
            chunks.add(text.substring(start,end));
            if(end==text.length()) break;
        }
        return new Parsed(text,type,List.copyOf(chunks));
    }
    private void validateZip(byte[] bytes) throws IOException {
        long total=0;
        int entries=0;
        boolean document=false;
        try(var zip=new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for(ZipEntry entry;
            (entry=zip.getNextEntry())!=null;
            ) {
                if(++entries>1000) throw new IllegalArgumentException("DOCX có quá nhiều thành phần.");
                if(entry.getName().equals("word/document.xml")) document=true;
                byte[] buffer=new byte[8192];
                int n;
                while((n=zip.read(buffer))!=-1) {
                    total+=n;
                    if(total>20*1024*1024) throw new IllegalArgumentException("DOCX giải nén vượt quá giới hạn 20 MB.");
                }
            }
        }
        if(!document) throw new IllegalArgumentException("Tệp DOCX không hợp lệ.");
    }
    private static class BoundedWriter extends Writer {
        private final StringBuilder value=new StringBuilder();
        public void write(char[] c,int off,int len) {
            if(value.length()+len>MAX_TEXT) throw new IllegalArgumentException("Tài liệu vượt quá giới hạn 200.000 ký tự.");
            value.append(c,off,len);
        }
        public void flush() {
        }
        public void close() {
        }
        public String toString() {
            return value.toString();
        }
    }
}
