# Ranh giới microservice

## Tổ chức code theo layer

Mỗi service tổ chức package theo layer bên dưới package gốc `threet.coffee.<service>`:

```text
controller/   # REST endpoint, nhận request và trả response
service/      # Nghiệp vụ, transaction, phát token và gửi email
repository/   # Truy cập dữ liệu bằng Spring Data JPA
entity/       # JPA entity và enum trạng thái/vai trò
dto/          # Request/response và validation
exception/    # Exception nghiệp vụ và REST exception handler
config/       # Cấu hình Spring, bảo mật, filter và khóa JWT
```

Controller gọi service; service dùng repository và entity. DTO mô tả dữ liệu trao đổi qua API. Không tạo package cấp đầu theo chức năng như `auth`, `user`, `token`, `reset` hoặc `mail`. Ví dụ `AuthController` và `AccountController` cùng nằm trong `controller`, còn `AuthService` và `AccountService` cùng nằm trong `service`.

`identity-service` đã có các layer trên. Các service còn lại hiện chỉ có lớp khởi động và `config`; bổ sung layer khi có class thực tế, không tạo thư mục rỗng. Giữ lớp `*Application` tại package gốc để Spring quét component, entity và repository trong service. Mỗi service vẫn sở hữu dữ liệu và các layer riêng, không dùng chung entity/repository giữa service.

## Sơ đồ

```mermaid
flowchart LR
    Web[Website sẽ triển khai] --> Gateway[Nginx :8080]
    Gateway --> Identity[Identity :8081]
    Gateway --> Catalog[Catalog :8082]
    Gateway --> Cart[Cart :8083]
    Gateway --> Order[Order :8084]
    Gateway --> Payment[Payment :8085]
    Gateway --> Chatbot[Chatbot :8086]
    Identity --> IDB[(Identity MySQL)]
    Catalog --> CDB[(Catalog MySQL)]
    Cart --> CaDB[(Cart MySQL)]
    Order --> ODB[(Order MySQL)]
    Payment --> PDB[(Payment MySQL)]
    Chatbot --> ChDB[(Chatbot MySQL)]
    Chatbot -. RAG sẽ triển khai .-> Qdrant[(Qdrant)]
    Chatbot -. sẽ triển khai .-> Gemini[Google Gemini]
    Chatbot -. tool HTTP sẽ triển khai .-> Catalog
    Order -. HTTP sẽ triển khai .-> Catalog
    Order -. HTTP sẽ triển khai .-> Cart
    Order -. HTTP sẽ triển khai .-> Payment
```

Nét đứt là tích hợp dự kiến, chưa có client thực thi. Giao diện tài khoản React/Vite đã có trong `frontend/` và gọi API identity qua proxy `/api`. Kết nối DB và gateway đã được cấu hình.

## Sở hữu dữ liệu

- Identity: tài khoản, vai trò, hồ sơ. Service khác lưu `userId` tham chiếu logic.
- Catalog: sản phẩm, danh mục, giá hiện tại, tồn kho, đánh giá. Đánh giá lưu `userId`/`orderId`, không ánh xạ JPA sang DB ngoài.
- Cart: giỏ và dòng giỏ; giá trong giỏ chỉ tham khảo.
- Order: đơn, dòng đơn, địa chỉ nhận, lịch sử trạng thái. Lưu snapshot tên/giá khi đặt; doanh thu dựa vào thanh toán đã xác nhận.
- Payment: giao dịch, callback. Không lưu dữ liệu thẻ; bí mật qua biến môi trường.
- Chatbot: hội thoại, metadata tài liệu, trạng thái indexing. Qdrant lưu chunk/embedding; vector dimension phải phù hợp model embedding.

Mỗi MySQL có user, mật khẩu, volume và mạng nội bộ riêng; ứng dụng không dùng root. Không join SQL hoặc tạo foreign key chéo service; không import entity/repository từ service khác. Đối chiếu ID qua API hoặc sự kiện.

## Giao tiếp và nhất quán

Bắt đầu bằng REST đồng bộ có timeout/lỗi rõ ràng. Docker DNS đủ cho Compose. Chưa thêm broker/retry khi chưa có nghiệp vụ; chỉ retry tác vụ an toàn hoặc có idempotency key.

Đề xuất Order điều phối checkout: kiểm tra giỏ → Catalog giữ tồn kho và cung cấp giá tin cậy → tạo đơn chờ thanh toán → tạo giao dịch Payment. Không tin giá từ trình duyệt, giỏ hoặc LLM. Payment kiểm tra chữ ký, số tiền, mã đơn và chống callback trùng; thông báo đến Order qua API nội bộ có xác thực. Khi hủy/lỗi/hết hạn cần bước bù trả tồn kho và hoàn tiền theo chính sách. Không dùng một `@Transactional` cho nhiều service. Đây là hướng phát triển tiếp theo, chưa có trong scaffold.

Chatbot lấy giá/tồn kho từ Catalog API. RAG dùng tài liệu đã kiểm duyệt; nội dung upload hoặc câu trả lời LLM không cấp quyền thực thi. Tool chỉ cho phép thao tác đọc đã định nghĩa, có timeout/giới hạn kết quả; không đưa API key vào prompt. Câu trả lời cần nguồn và thông báo khi thiếu căn cứ.

## Phân công gợi ý theo kế hoạch nhóm

- Đồng Văn Tú: Identity, Chatbot, quản lý tài liệu RAG.
- Lê Minh Tân: Cart, Order, giao diện hồ sơ và tra cứu sản phẩm qua Identity/Catalog API.
- Đỗ Đăng Trường: Catalog, Payment, giao diện quản trị đơn và báo cáo qua Order API.

Phân công giao diện/use case có thể khác ranh giới service. Thống nhất DTO/API trước khi làm song song; không nhân bản entity để tiện chia việc.

## Giới hạn

Identity đã có migration, API tài khoản/JWT và giao diện tài khoản. Test H2 xác minh startup, health, rào chắn HTTP và các luồng tài khoản; chưa chứng minh tương thích MySQL/container hoặc gửi SMTP thật. Frontend có kiểm thử API client và đã kiểm tra kết nối qua Vite proxy với identity trên H2; kiểm tra trực quan trên trình duyệt chưa thực hiện được trong phiên phát triển này. Các service ngoài identity vẫn là bộ khung, chưa có nghiệp vụ callback, nhất quán đơn/tồn kho hoặc Gemini/RAG. Chưa có CI hoặc tracing.
