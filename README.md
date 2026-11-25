# 3T Coffee

Bộ khung web bán cà phê theo kiến trúc microservice, hướng tới tích hợp Gemini và RAG. Đối chiếu với `PC-KH_Nhom05.pdf` và `BTL_JAVAWEB_05.docx` do người dùng cung cấp. Không sửa các tài liệu gốc.

## Đánh giá

Khởi tạo cũ là một Spring Boot application duy nhất, chưa có gateway, service độc lập hoặc cấu hình datasource. Test mặc định không khởi động được vì thiếu datasource. Đã chuyển thành sáu ứng dụng chạy ở sáu JVM/container riêng. Root POM chỉ điều phối build, không tạo ứng dụng gộp.

Giữ Java 21 và Spring Boot 4.1.2 của dự án ban đầu. Nginx làm API gateway; Docker DNS định vị service. Chưa cần Eureka hoặc Config Server cho phạm vi Compose hiện tại.

| Service | Cổng JVM | API gateway | Database riêng | Phạm vi phát triển |
| --- | --- | --- | --- | --- |
| identity-service | 8081 | `/api/auth`, `/api/users` | 3t_coffee | Tài khoản, hồ sơ, đăng ký/nhập/xuất, quên mật khẩu, vai trò |
| catalog-service | 8082 | `/api/products`, `/api/categories`, `/api/reviews` | coffee_catalog | Sản phẩm, danh mục, tồn kho, tìm kiếm, đánh giá |
| cart-service | 8083 | `/api/cart` | coffee_cart | Giỏ hàng, mặt hàng, số lượng |
| order-service | 8084 | `/api/orders` | coffee_order | Đặt hàng, lịch sử, trạng thái, hủy, quản trị đơn, doanh thu |
| payment-service | 8085 | `/api/payments` | coffee_payment | Giao dịch, callback thanh toán, hoàn tiền |
| chatbot-service | 8086 | `/api/chat`, `/api/knowledge` | coffee_chatbot + Qdrant | Hội thoại, tri thức, Gemini, tool calling, RAG |

`identity-service` đã có API đăng ký với OTP qua email, đăng nhập, đăng xuất, refresh token, quên/đặt lại mật khẩu, hồ sơ và quản trị tài khoản. Đăng ký chỉ tạo tài khoản sau khi xác thực OTP; xem [cấu hình Gmail SMTP](docs/registration-otp.md). Giao diện tài khoản React/Vite nằm trong `frontend/`; xem [hướng dẫn chạy frontend](frontend/README.md). Các service sản phẩm, giỏ hàng, đơn hàng và thanh toán có API nghiệp vụ riêng. `chatbot-service` có quản lý tài liệu tại `/admin/knowledge`, embedding Gemini, lập chỉ mục Qdrant và truy xuất có nguồn; xem [cấu hình RAG](docs/rag-knowledge.md). Khách chưa đăng nhập và người đã đăng nhập có thể mở bong bóng [Chatbot AI tư vấn](docs/user-ai-chatbot.md) ở góc phải phía dưới để hỏi đáp nhiều lượt, nhận nguồn tài liệu và thẻ sản phẩm thật. Chatbot chưa có công cụ thay đổi đơn hàng hoặc dữ liệu tài khoản.

## Cấu trúc

```text
pom.xml                     # Maven aggregator, phiên bản Java/Boot
services/pom.xml            # Dependency kỹ thuật chung
services/identity-service/  # Mỗi service có pom, main, config, resources, test riêng
services/catalog-service/
services/cart-service/
services/order-service/
services/payment-service/
services/chatbot-service/
infra/gateway/nginx.conf     # Giữ nguyên API path và query string
compose.yml                 # 6 ứng dụng + 6 MySQL + Qdrant + gateway
compose.dev.yml             # Cổng DB/Qdrant trên loopback cho IDE
Dockerfile                  # Build từng image bằng build arg SERVICE
scripts/smoke.ps1            # Kiểm tra HTTP qua gateway
```

Trong từng service, tạo package `controller`, `service`, `repository`, `entity`, `dto`, `client`, `exception` khi có chức năng thực tế. Không chia sẻ entity/repository hoặc thêm dependency từ service này sang service khác.

## Build và kiểm thử

Cần JDK 21. Maven Wrapper tự tải Maven khi cần. Chạy từ thư mục gốc:

```powershell
.\mvnw.cmd -B -ntp clean verify
```

Các service có test HTTP cho health, readiness, rào chắn API và endpoint quản trị. Identity có thêm kiểm thử luồng tài khoản. Profile `test` dùng H2, không cần Docker/MySQL. H2 không thay thế kiểm thử MySQL cho entity, query và migration. Kiểm thử frontend chạy bằng `npm.cmd test` trong `frontend/`.

Build riêng một service cùng các parent:

```powershell
.\mvnw.cmd -B -ntp -pl :catalog-service -am package
```

## Chạy bằng Docker Compose

Cần Docker Desktop chạy Linux containers và Compose v2. Toàn bộ stack có 14 container; có thể chỉ chạy database/service đang phát triển để giảm tài nguyên.

```powershell
Copy-Item .env.example .env
# Sửa mật khẩu trong .env; giá trị mẫu chỉ dành cho phát triển cục bộ.
docker compose config --quiet
docker compose up -d --build
docker compose ps
.\scripts\smoke.ps1
```

Gateway: `http://localhost:8080`; đổi bằng `GATEWAY_PORT` trong `.env`.

- `GET /health`: trạng thái riêng của gateway.
- `GET /health/services/catalog` và tương tự `identity`, `cart`, `order`, `payment`, `chatbot`: readiness của từng service, gồm DB.
- `GET /api/products` và API nghiệp vụ dự phòng: 403 tới khi có controller và phân quyền.
- `GET /actuator/env`: gateway trả 404; actuator ngoài health không được chuyển tiếp.

Readiness chatbot chỉ phản ánh JVM/MySQL, không xác nhận Gemini/Qdrant sẵn sàng; lỗi xử lý tài liệu được hiển thị riêng trên trang quản trị. Gateway chờ sáu service healthy khi khởi động. Xem log khi chưa truy cập được:

```powershell
docker compose logs --tail 100 catalog-service catalog-db
docker compose stop
```

Dữ liệu nằm trong volume riêng. Đổi mật khẩu `.env` không tự cập nhật tài khoản MySQL trong volume đã khởi tạo; cần đổi tài khoản trong MySQL tương ứng. Không xóa volume khi muốn giữ dữ liệu.

## Phát triển bằng IntelliJ hoặc JVM riêng

Mở root `pom.xml`, chọn JDK 21 và reload Maven. Tạo Run Configuration cho main của từng service. Không còn main application ở root.

Ví dụ chạy catalog bằng Java trên máy và database container:

```powershell
# Compose đọc .env; JVM từ IDE không tự đọc .env.
docker compose -f compose.yml -f compose.dev.yml up -d catalog-db
$env:DB_USERNAME = "catalog_app"
$env:DB_PASSWORD = "<đúng CATALOG_DB_PASSWORD trong .env>"
.\mvnw.cmd -pl :catalog-service spring-boot:run
```

JDBC mặc định dùng cổng 33061–33066 tương ứng identity → chatbot; `DB_URL` cho phép ghi đè. Override dev chỉ publish DB/Qdrant lên `127.0.0.1`. Khi chạy ngoài Docker, gọi trực tiếp `http://localhost:8082/actuator/health`; gateway mặc định dùng service trong Compose.

Mỗi cửa sổ PowerShell/Run Configuration phải có `DB_PASSWORD` riêng. Không dùng profile `test` để chạy ứng dụng thật. Không commit `.env` hoặc API key.

## Phát triển tiếp

1. Thiết kế entity/migration riêng. Cấu hình thật dùng `ddl-auto=validate`; thêm Flyway/Liquibase và migration trước khi đưa entity vào chạy.
2. Identity triển khai token và vai trò CUSTOMER/ADMIN; các service xác minh JWT và khai báo quyền cụ thể thay `denyAll`. Thêm refresh/revoke cho đăng xuất. Chỉ chỉnh CSRF sau khi chốt xác thực.
3. Catalog → Cart → Order → Payment: API, timeout, xử lý lỗi, idempotency, quy trình đặt/hủy/hoàn tiền. Xem [kiến trúc](docs/architecture.md).
4. Chatbot: chọn model Gemini; triển khai upload → chunk → embedding → Qdrant → retrieval → trả lời có nguồn. Tool gọi Catalog API cho giá/tồn kho.
5. Thêm frontend, kiểm thử MySQL/container, đặt hàng/thanh toán và hội thoại RAG.

Tham khảo: [Spring Boot](https://docs.spring.io/spring-boot/), [Actuator](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html), [Qdrant 1.15.5](https://github.com/qdrant/qdrant/releases/tag/v1.15.5).
