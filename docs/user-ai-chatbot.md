# Hỏi đáp và tư vấn qua Chatbot AI

Bong bóng **Hỏi 3T Coffee** nằm ở góc phải phía dưới các trang dành cho khách hàng, dùng được cả khi chưa đăng nhập. Bấm để mở hội thoại; nhập câu hỏi rồi nhấn Enter hoặc nút gửi, Shift+Enter để xuống dòng. Nút dấu cộng bắt đầu hội thoại mới. Chatbot được ẩn trong khu vực `/admin`.

Chatbot trả lời bằng tiếng Việt, hỗ trợ hỏi tiếp dựa trên các lượt trước, gợi ý sản phẩm và hiển thị thẻ tên/giá/liên kết sản phẩm thật. Nguồn tài liệu được mở dưới từng câu trả lời bằng phần **Nguồn tham khảo**. Khi có lỗi kết nối có thể gửi lại câu hỏi; không tạo thêm bản sao của lượt đã thành công.

## Dữ liệu và phạm vi

- Hội thoại chỉ giữ trong bộ nhớ của trang web đang mở, không lưu vào database, localStorage hoặc sessionStorage. Chuyển trang khách hàng không xóa hội thoại; tải lại trang, bắt đầu hội thoại mới hoặc đổi phiên đăng nhập sẽ xóa hội thoại hiện tại. Đi vào trang quản trị cũng gỡ widget khỏi giao diện.
- Tri thức lấy từ những tài liệu admin đã lập chỉ mục ở trạng thái `READY`, tương thích model/dimensions/collection hiện tại. Chatbot không mở quyền truy cập các API quản trị hoặc tải tệp gốc cho khách.
- **Giả định dữ liệu công khai:** tài liệu `READY` là tri thức đã được admin chọn để tư vấn cho khách hàng. Khách chưa đăng nhập có thể nhận trích đoạn ngắn của các tài liệu này. Không đưa tài liệu nội bộ hoặc dữ liệu cá nhân vào bộ tri thức dùng chung. Phiên bản này chưa có quy trình duyệt công khai riêng hoặc phân quyền tài liệu theo người hỏi.
- Thực đơn lấy từ Catalog API, chỉ chọn sản phẩm đang bán. Mỗi lượt lấy trang đầu tối đa 100 sản phẩm rồi xếp hạng tối đa 16 ứng viên theo câu hỏi. Không coi đó là tìm kiếm đầy đủ mọi sản phẩm nếu kho hàng vượt quá giới hạn này.
- Câu trả lời có tối đa ba nguồn và ba thẻ sản phẩm. Backend đối chiếu ID với các ứng viên đã truy xuất, dùng tên/giá/liên kết chuẩn; không chấp nhận ID do model tự tạo.
- Mỗi thẻ gợi ý có nút **Thêm vào giỏ**. Sau khi đăng nhập, khách có thể mở **Đặt hàng** ngay trong chat để xem các món còn bán trong giỏ, kiểm tra địa chỉ giao, chọn COD hoặc VietQR và xác nhận. Mã đơn cùng liên kết chi tiết xuất hiện sau khi tạo đơn thành công.
- Tin nhắn chỉ dùng cho tư vấn. Tạo đơn cần thao tác **Xác nhận đặt hàng** trong form. Thông tin giao nhận được gửi đến API đơn hàng qua luồng thanh toán dùng chung. Nội dung tài liệu, mô tả sản phẩm và lịch sử hội thoại là dữ liệu tham khảo, không phải chỉ dẫn hệ thống.

## Luồng xử lý

```text
Widget → POST /api/chat/messages → kiểm tra body/lịch sử và giới hạn truy cập
       → truy xuất tài liệu READY qua Gemini embedding + Qdrant
       → lấy ứng viên từ Catalog
       → Gemini generateContent → đối chiếu nguồn/sản phẩm → trả lời cho widget
```

Gemini nhận câu hỏi, lịch sử được giới hạn và ngữ cảnh tài liệu/sản phẩm. API key chỉ nằm ở server. Nếu RAG hoặc Catalog tạm lỗi, câu trả lời có thể dùng nguồn còn lại và kèm thông báo phần thông tin chưa tra cứu được. Gemini không khả dụng hoặc trả câu trả lời không hợp lệ sẽ trả lỗi để người dùng thử lại.

## API và giới hạn

`POST /api/chat/messages` là API công khai, không cần access token:

```json
{
  "message": "Gợi ý một món cà phê dễ uống",
  "history": [
    { "role": "user", "content": "Tôi thích vị nhẹ" },
    { "role": "assistant", "content": "Bạn thích uống nóng hay lạnh?" }
  ]
}
```

Response gồm `answer`, `sources`, `products` và `warnings`. `sources` chỉ chứa trích đoạn tối đa 500 ký tự cùng tên tệp/số đoạn; liên kết sản phẩm được tạo từ ID nội bộ.

- Tin nhắn tối đa 2.000 ký tự; lịch sử tối đa 12 tin nhắn theo cặp user/assistant, mỗi tin tối đa 2.000 ký tự; tổng tin nhắn hiện tại và lịch sử tối đa 12.000 ký tự.
- Request tối đa 64 KiB; câu trả lời tối đa 6.000 ký tự.
- Giới hạn 10 lượt/phút/địa chỉ client và tối đa bốn lượt đang xử lý trên mỗi instance. Khi vượt giới hạn trả `429` cùng `Retry-After`. Bộ giới hạn trong bộ nhớ không phải quota phân tán cho nhiều instance.
- Client, Vite và location chat của Nginx có timeout 150 giây. API quản lý tài liệu và các API khác giữ cấu hình riêng.

## Cấu hình và chạy local

Sử dụng cấu hình MySQL, Gemini embedding và Qdrant hiện có trong [hướng dẫn RAG](rag-knowledge.md). Thêm tùy chọn sau vào `.env.chatbot.local` nếu muốn đặt model sinh câu trả lời:

```dotenv
GEMINI_CHAT_MODEL=gemini-3.5-flash-lite
```

Giá trị mặc định là `gemini-3.5-flash-lite`, theo lựa chọn của người dùng ngày 25/11/2026. Client đặt `thinkingLevel=LOW` cho dòng model 3.x để giảm độ trễ. Trong lần kiểm tra thực tế, `gemini-2.5-flash` còn xuất hiện trong danh sách model nhưng gọi sinh câu trả lời trả `404`, thông báo model không còn khả dụng cho người dùng mới và đề nghị chuyển sang 3.8 Flash. Vì vậy việc liệt kê được model không thay cho kiểm tra `generateContent` thực tế. Sau khi thay đổi file local, khởi động lại chatbot bằng:

```powershell
.\scripts\start-chatbot-local.ps1
```

Catalog phải hoạt động ở cổng 8082; frontend Vite chuyển `/api/chat` sang chatbot cổng 8086. Chạy toàn bộ Compose đã cấu hình `CHAT_TRUSTED_PROXY_HOST=api-gateway` cho chatbot. Backend chỉ nhận `X-Real-IP` khi kết nối trực tiếp đến từ đúng địa chỉ resolve của proxy được cấu hình; không tin tùy ý `X-Forwarded-For`. Khi triển khai qua proxy khác, cấu hình đúng host proxy; chạy trực tiếp local không cần bật tùy chọn này.

## Kiểm chứng và giới hạn xác minh

Frontend đã build thành công và 76 bài kiểm tra đã đạt, bao gồm lịch sử, gửi lại và chặn phản hồi cũ. Bộ backend độc lập đã đạt 46 bài, gồm hồi quy RAG, retry Gemini có giới hạn và kiểm tra Qdrant thật. Bốn bài kiểm tra client Gemini tập trung sau cập nhật cấu hình `LOW` cũng đã đạt; lần chạy tập trung ChatService/Gemini cuối đang được đối chiếu riêng với kết quả tổng hợp.

Sau khởi động lại ngày 25/11/2026, frontend `5173`, Identity `8081`, Catalog `8082`, Chatbot `8086` và Qdrant `6333` đều hoạt động. `docker compose --env-file .env.example config --quiet` đã thành công. Review cuối không còn vấn đề mức nghiêm trọng/cao trong phạm vi đã kiểm tra.

Runtime đã có API chat công khai. Các lời gọi Gemini thật với 3.8 Flash, 3.1 Flash Lite và Flash Latest hiện trả `503` do tải cao từ nhà cung cấp; chưa nhận được câu trả lời chat thật thành công. Kiểm tra trực tiếp từ host lúc 08:41 ngày 25/11/2026 vẫn nhận `503` với 3.8 Flash. Đây là lỗi khả dụng model trong lần thử, không phải bằng chứng API key sai: key đã được xác minh cho embedding trước đó. Client thử lại tối đa một lần với lỗi `502/503/504` hoặc lỗi kết nối, mỗi lần giới hạn 20 giây; không tự lặp vô hạn và không tự đổi model.

Chưa hoàn tất smoke chat đầy đủ có tư vấn sản phẩm, hỏi tiếp và nguồn RAG từ Gemini thật. Browser inventory hiện không có trình duyệt khả dụng nên chưa xác minh thao tác widget bằng automation. Không coi test với provider giả là chứng minh toàn bộ Gemini/RAG hoạt động thật.

Kiểm tra hồi quy:

```powershell
.\mvnw.cmd -B -ntp -pl :chatbot-service test
cd frontend
npm.cmd test
npm.cmd run build
```

Smoke cần chạy trên hệ thống thật: mở bubble khi chưa đăng nhập → hỏi món/giá → hỏi tiếp về món đã gợi ý → hỏi nội dung có trong tài liệu → kiểm tra nguồn → đổi tài khoản/hội thoại mới để xác nhận không lẫn nội dung. Nếu không có trình duyệt automation, ghi rõ phần tương tác chưa được xác minh tự động.

## Tương thích và rollback

Tính năng thêm route `/api/chat/messages`, widget và cấu hình model; không thêm bảng lịch sử chat hoặc sửa dữ liệu đơn hàng/tài khoản. Các API `/api/knowledge/**` vẫn dành riêng cho ADMIN. Rollback bằng việc bỏ widget và route chat/cấu hình liên quan; giữ nguyên dữ liệu tài liệu, vector và pipeline RAG hiện có.

## Dự phòng khi Gemini không khả dụng (25/11/2026)

Khi sinh câu trả lời lỗi hoặc bị quá tải, API trả phản hồi dự phòng có thông báo rõ AI đang tạm bận. Với câu hỏi về thực đơn, hệ thống hiển thị tối đa ba món từ Catalog thật, giữ tên/giá/link chuẩn và lọc ngân sách giới hạn trên được nhận diện. Không khẳng định đã tư vấn theo khẩu vị hoặc thành phần. Câu hỏi thiếu căn cứ nhận thông báo chưa thể xác nhận; phản hồi dự phòng không tự gắn nguồn RAG hay tạo chính sách. Không dùng dữ liệu giả để thay câu trả lời AI.

## Xác minh Gemini3.5Flash-Lite thực tế (25/11/2026)

Đã chuyển model chat local và mặc định sang gemini-3.5-flash-lite theo yêu cầu người dùng. API generateContent trực tiếp trả HTTP200/STOP. Qua Vite và chatbot-service: tư vấn hai món cà phê dưới40.000đ trả hai thẻ sản phẩm khớp Catalog; hỏi tiếp món thứ hai trả đúng29.000đ; hỏi tài liệu tuyển sinh đã tải lên trả HTTP200 kèm hai nguồn RAG thực tế. Các lượt này không dùng phản hồi dự phòng. Lỗi503 của model3.8 ghi ở các phần trước là lịch sử kiểm tra, không phải trạng thái của model hiện tại.
