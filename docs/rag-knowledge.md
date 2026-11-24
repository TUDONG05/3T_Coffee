# Quản lý tri thức RAG

Admin truy cập `/admin/knowledge` từ menu quản trị. Tải PDF/DOCX/TXT/MD (UTF-8), giữ tên tệp gốc, tải bản gốc, xóa tài liệu, thử lại lập chỉ mục và tra cứu ngữ nghĩa có trích nguồn. Chức năng này chuẩn bị và truy xuất tri thức; chưa triển khai hội thoại sinh câu trả lời.

Có thể chọn tối đa 20 tệp trong một lần tải lên, mỗi tệp tối đa 10 MiB. Giao diện hiển thị kết quả riêng, tiếp tục tải các tệp còn lại khi một tệp lỗi và cho thử lại riêng các tệp chưa thành công. Tên tài liệu giữ nguyên tên gốc của tệp.

## Pipeline

Tệp → kiểm tra/trích xuất → chia đoạn có overlap → lưu MySQL → hàng đợi bền vững → Gemini embedding → Qdrant → trạng thái sẵn sàng.

Tệp tối đa 10 MiB, văn bản tối đa 200.000 ký tự, PDF tối đa 200 trang. DOCX được kiểm tra giới hạn giải nén 20 MiB/1.000 thành phần. PDF scan cần OCR trước khi tải lên; không hỗ trợ OCR hoặc PDF mã hóa trong phiên bản này.

Tác vụ được claim bằng khóa bản ghi và owner/lease 5 phút, heartbeat 30 giây; chỉ khôi phục tác vụ có lease hết hạn. Các thay đổi vector được kiểm tra quyền sở hữu tác vụ để tránh hai worker cùng ghi. `READY` chỉ được ghi sau khi Qdrant xác nhận cập nhật hoàn tất. Gemini/Qdrant không khả dụng sẽ tạo trạng thái lỗi và cho admin thử lại. Khi xóa lỗi, giữ bản ghi và ý định xóa để thử lại, không tự chuyển sang lập chỉ mục. Chỉ tài liệu sẵn sàng và tương thích không gian embedding hiện tại được đưa vào kết quả tra cứu.

## Chạy local

1. MySQL và Identity phải hoạt động. Tạo database `coffee_chatbot` nếu chưa có; Flyway tự tạo bảng.
2. Tạo `.env.chatbot.local` (file này bị Git bỏ qua):

```dotenv
DB_URL=jdbc:mysql://127.0.0.1:3306/coffee_chatbot?connectionTimeZone=UTC&allowPublicKeyRetrieval=true&sslMode=PREFERRED
DB_USERNAME=<database-user>
DB_PASSWORD=<database-password>
SERVER_PORT=8086
IDENTITY_SERVICE_URL=http://localhost:8081
GEMINI_API_KEY=<your-key>
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
GEMINI_EMBEDDING_DIMENSIONS=768
QDRANT_URL=http://localhost:6333
QDRANT_COLLECTION=coffee_knowledge
QDRANT_API_KEY=
```

3. Chạy Qdrant bằng Docker Desktop (Linux containers):

```powershell
docker run -d --name threet-rag-qdrant -p 127.0.0.1:6333:6333 -v threet-rag-qdrant-data:/qdrant/storage qdrant/qdrant:v1.15.5
```

Nếu đã có Qdrant, dùng URL hiện có; không cần tạo thêm container. Giữ volume để bảo toàn vector. Không đưa API key vào giao diện hay commit.

4. Chạy backend và frontend:

```powershell
.\scripts\start-chatbot-local.ps1
# Trong terminal khác:
cd frontend
npm.cmd run dev
```

Vite chuyển `/api/knowledge` tới cổng 8086. Nginx Compose đã có route tương ứng; giới hạn request 12 MiB để chứa tệp 10 MiB cùng multipart metadata.

## Gemini và Qdrant

Dùng REST Gemini `batchEmbedContents` với `RETRIEVAL_DOCUMENT`, `embedContent` với `RETRIEVAL_QUERY`; vector được kiểm tra số chiều/giá trị và chuẩn hóa. Model hiện hỗ trợ `gemini-embedding-001`, số chiều mặc định 768. Batch 16 đoạn để giới hạn kích thước request. Tài liệu được gửi tới Gemini khi lập chỉ mục; thao tác thử truy xuất cũng gọi embedding cho câu hỏi.

Qdrant sử dụng cosine distance. Tên collection thực tế là `<QDRANT_COLLECTION>_<model>_<dimensions>`, ví dụ `coffee_knowledge_gemini-embedding-001_768`, để tách các không gian embedding. Collection tồn tại sai dimension/distance bị từ chối, không bị ghi đè. Point ID ổn định theo tài liệu/đoạn; payload chứa nguồn, tên tệp, số đoạn và nội dung. Xóa/upsert chờ xác nhận (`wait=true`).

Đổi model/dimensions hoặc prefix `QDRANT_COLLECTION` cần lập lại chỉ mục tài liệu; không trộn vector khác không gian. Database lưu đầy đủ collection đích trước khi ghi vector, kể cả lần ghi dở. Khi lập lại chỉ mục sang collection mới, hệ thống xóa vector tài liệu trong collection đã lưu trước; khi xóa tài liệu, dọn đúng collection đó. Không tự xóa toàn bộ collection. Nếu đổi cả máy/URL Qdrant, cần giữ máy cũ và dọn/di chuyển dữ liệu có chủ đích vì collection identity không chứa địa chỉ máy chủ.

## Kiểm tra

```powershell
.\mvnw.cmd -B -ntp -pl :chatbot-service -am test
# Test Qdrant thật (cần localhost:6333; tạo rồi dọn collection test riêng):
.\mvnw.cmd -B -ntp -pl :chatbot-service -am test '-Dqdrant.live=true'
cd frontend
npm.cmd test
npm.cmd run build
```

Kiểm thử HTTP với provider giả xác minh request/response, lỗi, kích thước vector và trạng thái lưu trữ; không thay cho thử nghiệm tài khoản Gemini thật. Smoke thật: tải tệp mẫu → chờ sẵn sàng → tìm ngữ nghĩa có nguồn đúng → xóa → nguồn không còn trong kết quả. Chưa có key hoặc Qdrant thì không được ghi nhận smoke thật là đã đạt.

## Kết quả kiểm chứng ngày 24/11/2026

- Frontend: build thành công, 65/65 tests đạt.
- Backend: suite độc lập 27/27 tests đạt; Qdrant thật xác minh tạo collection, upsert, lọc nguồn READY, truy xuất và xóa.
- MySQL 8.0: migration V1 thành công. Smoke HTTP riêng xác minh phân quyền, upload/tải xuống đúng byte, lỗi thiếu key, sửa/xếp hàng lại và xóa; dữ liệu thử được dọn sạch.
- Review cuối: không còn phát hiện critical/high.
- Sau khi cấu hình key và khởi động lại chatbot, gọi Gemini thật trực tiếp đã trả embedding 768 chiều. Chưa xác minh toàn bộ luồng upload → READY → tìm ngữ nghĩa → xóa bằng Gemini thật. Chưa xác minh tương tác trình duyệt vì browser automation không khả dụng.

Tài liệu API: [Gemini embeddings](https://ai.google.dev/api/embeddings), [Qdrant points](https://qdrant.tech/documentation/concepts/points/).

Runtime chính đã kiểm tra: chatbot cổng 8086 health `UP`, frontend `/admin/knowledge` trả HTTP200, Vite `/api/knowledge/documents` trả401 khi chưa đăng nhập. Service chính từ chối khóa ký của smoke (401), xác nhận đang xác minh qua Identity thật. `docker compose --env-file .env.example config --quiet` đạt.
