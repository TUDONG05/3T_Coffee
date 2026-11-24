# Quản lý tài liệu tri thức RAG — thiết kế đã chốt

Trạng thái: người dùng đã chọn phạm vi đầy đủ gồm quản lý/tải lên, embedding Gemini và lập chỉ mục Qdrant. Code đã triển khai và kiểm chứng trên `feature/admin-rag-knowledge`; chỉ kiểm chứng đầu-cuối với Gemini thật còn chờ API key người dùng cấu hình.

## Điểm xuất phát trước triển khai

- React, TypeScript, Ant Design; trang quản trị có tìm kiếm khi gõ, phân trang, thanh thao tác gọn.
- Spring Boot/Java 21, chatbot-service cổng 8086, database coffee_chatbot riêng.
- Chatbot chưa có API nghiệp vụ; hiện chặn tất cả request ngoài health.
- Gemini/Qdrant mới có hợp đồng cấu hình; chưa có client hoặc pipeline RAG.

## Phạm vi đã chốt: quản lý tài liệu và lập chỉ mục RAG

Màn hình `/admin/knowledge`, chỉ ADMIN được sử dụng cả ở giao diện lẫn API:

- Tải lên PDF, DOCX, TXT, Markdown; tối đa 10 MiB/tệp. Kiểm tra nội dung thực tế, không chỉ phần mở rộng.
- Nhập tiêu đề, mô tả; tìm theo tiêu đề/tên tệp, phân trang và xem tổng bản ghi.
- Xem thông tin, nội dung đã trích xuất, số đoạn; tải xuống tệp gốc.
- Sửa tiêu đề/mô tả; xóa có xác nhận, dọn cả tệp và các đoạn liên quan.
- Trích xuất văn bản, chia đoạn có overlap; phân biệt rõ tài liệu đã xử lý, lỗi, và chưa lập chỉ mục vector.
- Tệp scan không có văn bản hiển thị lỗi cần OCR; OCR chưa nằm trong phạm vi.
- Lưu metadata, tệp gốc và các đoạn trong database của chatbot-service, không phụ thuộc thư mục tạm.
- Dữ liệu lỗi được báo rõ; không hiển thị tài liệu là sẵn sàng RAG khi chưa có embedding/vector index.

API đã triển khai:

| Method | Đường dẫn | Chức năng |
| --- | --- | --- |
| GET | /api/knowledge/documents?q=&page=&size= | Danh sách có phân trang |
| POST | /api/knowledge/documents | Multipart: file, title, description |
| GET | /api/knowledge/documents/{id} | Metadata và nội dung đã trích xuất |
| GET | /api/knowledge/documents/{id}/download | Tệp gốc |
| PATCH | /api/knowledge/documents/{id} | Sửa tiêu đề/mô tả |
| DELETE | /api/knowledge/documents/{id} | Xóa chỉ mục, tài liệu và dữ liệu liên quan; giữ ý định xóa khi lỗi |
| POST | /api/knowledge/documents/{id}/reindex | Xếp hàng lập lại chỉ mục |
| POST | /api/knowledge/search | Tra cứu ngữ nghĩa từ tài liệu READY, có nguồn |
| GET | /api/knowledge/config | Trạng thái có cấu hình, model và số chiều; không trả key |

## Lập chỉ mục thực tế

Dùng Gemini `gemini-embedding-001`, vector 768 chiều mặc định và Qdrant cosine. Tệp/chunks lưu ở MySQL, tác vụ xử lý có owner/lease/heartbeat và chỉ khôi phục lease hết hạn. Lưu collection đích trước khi ghi vector để dọn được cả lần lập chỉ mục dở; kết quả tra cứu lọc tài liệu READY tương thích ngay trong Qdrant rồi kiểm tra lại database.

Cần API key và Qdrant hoạt động để xác minh đầu-cuối thật; không dùng embedding giả làm kết quả nghiệm thu. Hội thoại sinh câu trả lời và OCR ngoài phạm vi.

## Các điểm tích hợp

- chatbot-service: JWT RS256 xác minh bằng public key Identity, kiểm tra vai trò ADMIN, migration database, parser và API.
- frontend: trang quản trị tài liệu, navigation `/admin/knowledge`, cho phép redirect đăng nhập đúng trang.
- Vite: proxy `/api/knowledge` tới 8086. Nginx đã có route `/api/knowledge`.
- Compose: cấu hình giới hạn upload và Identity URL phù hợp môi trường container.
- Không thay đổi API sản phẩm, tài khoản, giỏ hàng, đơn hàng hoặc thanh toán.

## Trình tự thực hiện

1. Tạo `feature/admin-rag-knowledge` từ develop, đưa commit giao diện `7338039` vào làm nền để giữ các chỉnh sửa người dùng đã duyệt.
2. Viết kiểm thử phân quyền và vòng đời upload/xem/sửa/xóa, sau đó triển khai API và migration.
3. Kiểm thử parser, giới hạn dung lượng, tệp sai định dạng, chia đoạn và phân trang.
4. Triển khai UI theo quy ước admin hiện có, xử lý multipart bằng API client không ép JSON Content-Type.
5. Kiểm tra build/test backend và frontend, thử API thực tế và giao diện; ghi lại giới hạn xác minh.

## Nghiệm thu

- Không đăng nhập hoặc CUSTOMER không thể đọc/tải lên/sửa/xóa tài liệu.
- Tài liệu hợp lệ lưu được, tìm được, xem/tải xuống đúng; dữ liệu tồn tại sau khởi động lại.
- Tệp quá lớn, định dạng sai, rỗng, hoặc PDF không có văn bản được xử lý có thông báo rõ.
- Xóa hết phần tử trang cuối đưa danh sách về trang hợp lệ.
- Không còn dữ liệu tài liệu bị xóa; không lộ chi tiết cấu hình hoặc key qua response.
- Build/test phù hợp đều đạt; các route và chức năng hiện có vẫn hoạt động.

## Trạng thái kiểm chứng

Frontend build và 65/65 bài kiểm tra đạt. Backend suite độc lập đạt 27/27, gồm Qdrant thật (tạo/upsert/tìm có lọc/xóa), client contract và lifecycle/lease/parser/auth. Review cuối không còn vấn đề critical/high.

MySQL 8.0 chạy migration V1 thành công. Smoke HTTP riêng cổng 18086 xác minh anonymous401/CUSTOMER403/ADMIN200, upload202, tải xuống đúng byte, thiếu Gemini key chuyển FAILED có thông báo, sửa→QUEUED, xóa204 rồi404. Dữ liệu mẫu được xóa sạch khỏi cả ba bảng tài liệu; service chính 8086 dùng Identity thật, không dùng khóa ký giả từ smoke.

Gemini API key trong cấu hình local vẫn trống nên chưa xác minh upload→READY→truy xuất→xóa với Gemini thật. Browser không khả dụng để kiểm tra tương tác trực quan. Các giới hạn này vẫn được giữ mở, không coi kiểm thử provider giả là bằng chứng Gemini thật. Xem hướng dẫn [vận hành RAG](rag-knowledge.md).

Runtime chính đã kiểm tra: chatbot cổng 8086 health `UP`, frontend `/admin/knowledge` trả HTTP200, Vite `/api/knowledge/documents` trả401 khi chưa đăng nhập. Service chính từ chối khóa ký của smoke (401), xác nhận đang xác minh qua Identity thật. `docker compose --env-file .env.example config --quiet` đạt.
