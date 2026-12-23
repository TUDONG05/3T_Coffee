<div align="center">
  <img src="logo.png" alt="3T Coffee Logo" width="96" />
  <h1>3T Coffee — Microservices Coffee Ordering Platform</h1>
  <p>
    Hệ thống web bán cà phê theo kiến trúc microservices sử dụng <strong>Java 21</strong>, <strong>Spring Boot 4.1.2</strong>,
    <strong>React + TypeScript + Ant Design</strong>, tích hợp thanh toán <strong>VietQR thật qua payOS API v2</strong> và <strong>Chatbot AI RAG (Gemini + Qdrant)</strong>.
  </p>
</div>

---

## Tổng quan kiến trúc

Hệ thống tách thành **6 microservice độc lập** (6 JVM / container riêng, không dùng chung entity/database), đứng sau **Nginx API Gateway** (`http://localhost:8080`) khi chạy Docker Compose hoặc proxy trực tiếp từ Vite (`http://localhost:5173`) khi phát triển cục bộ.

| Service | Port | Gateway Route | Database | Phạm vi chức năng |
| --- | --- | --- | --- | --- |
| `identity-service` | `8081` | `/api/auth`, `/api/users` | `3t_coffee` | Đăng ký OTP email, đăng nhập RS256 JWT, Google OAuth, Turnstile, refresh/quên mật khẩu, hồ sơ, quản trị |
| `catalog-service` | `8082` | `/api/products`, `/api/categories`, `/api/reviews` | `coffee_catalog` | Sản phẩm, danh mục, tồn kho, tìm kiếm, đánh giá |
| `cart-service` | `8083` | `/api/cart` | `coffee_cart` | Giỏ hàng, ghi chú món, cập nhật số lượng |
| `order-service` | `8084` | `/api/orders` | `coffee_order` | Đặt hàng idempotent, lịch sử đơn, hủy đơn, refresh QR, webhook đồng bộ thanh toán |
| `payment-service` | `8085` | `/api/payments` | `coffee_payment` | Tích hợp **payOS API v2** (QR động, webhook HMAC-SHA256, đồng bộ chủ động, hủy link) |
| `chatbot-service` | `8086` | `/api/chat`, `/api/knowledge` | `coffee_chatbot` + Qdrant | Trợ lý AI tư vấn món, quản lý tri thức, Gemini embedding + Qdrant RAG |

> **Bảo mật giao tiếp nội bộ:** Toàn bộ endpoint nội bộ (`/api/payments/internal/**`, `/api/orders/webhook/payment-status`) được bảo vệ hai lớp: chặn `403` từ Nginx Gateway bên ngoài và xác thực header `X-Internal-Secret` (`MessageDigest.isEqual`) kèm từ chối `Cf-Connecting-Ip`. Người dùng xác thực bằng RS256 JWT từ `identity-service`.

---

## Cấu trúc dự án

```text
3T_Coffee/
├── pom.xml                         # Maven aggregator (Java 21, Spring Boot 4.1.2)
├── services/
│   ├── pom.xml                     # Dependency chung cho backend services
│   ├── identity-service/           # Port 8081
│   ├── catalog-service/            # Port 8082
│   ├── cart-service/               # Port 8083
│   ├── order-service/              # Port 8084
│   ├── payment-service/            # Port 8085 (payOS v2 + Flyway V1/V2)
│   └── chatbot-service/            # Port 8086 (Gemini + Qdrant RAG)
├── frontend/                       # React 19 + TypeScript + Vite + Ant Design
├── infra/gateway/nginx.conf        # API Gateway + chặn route nội bộ (/internal, /webhook)
├── docs/                           # Tài liệu kiến trúc & cấu hình chi tiết từng tính năng
├── scripts/
│   ├── start-all-local.ps1         # Khởi chạy nhanh 6 service + frontend trên Windows
│   └── smoke.ps1                   # Kiểm tra HTTP qua API Gateway
├── compose.yml                     # Stack đầy đủ 14 container (6 app + 6 MySQL + Qdrant + Nginx)
├── compose.dev.yml                 # Expose port DB/Qdrant về 127.0.0.1 khi dev bằng IDE
├── Dockerfile                      # Multi-stage build image theo --build-arg SERVICE
└── .env.example                    # Mẫu biến môi trường (không commit .env lên Git)
```

---

## Hướng dẫn chạy Local trên Windows & Test VietQR thật (payOS)

Phù hợp nhất khi phát triển hoặc demo trực tiếp trên máy cá nhân với **MySQL 8** cài sẵn trên port `3306`.

### 1. Chuẩn bị môi trường (làm 1 lần)

1. Đảm bảo dịch vụ **MySQL 8** đang chạy ở `localhost:3306` (`Start-Service MySQL80` nếu cần) và đã tạo các schema:
   `3t_coffee`, `coffee_catalog`, `coffee_cart`, `coffee_order`, `coffee_payment`.
2. Tạo file `.env` từ `.env.example`:
   ```powershell
   Copy-Item .env.example .env
   ```
3. Mở `.env` và điền thông tin kênh thanh toán từ [my.payos.vn](https://my.payos.vn):
   ```ini
   PAYOS_CLIENT_ID=<client-id-cua-ban>
   PAYOS_API_KEY=<api-key-cua-ban>
   PAYOS_CHECKSUM_KEY=<checksum-key-cua-ban>
   ```
   *(Biến `INTERNAL_WEBHOOK_SECRET` sẽ được `scripts/start-all-local.ps1` tự động sinh ngẫu nhiên và lưu vào `.env` nếu chưa có; nếu máy bạn dùng mật khẩu root MySQL khác `12345678`, thêm `DB_PASSWORD=<mat-khau-mysql>` vào `.env`).*

### 2. Khởi chạy toàn bộ Backend + Frontend

```powershell
.\scripts\start-all-local.ps1
```

Script tự nạp `.env` an toàn và mở 6 cửa sổ riêng:
- Identity (`8081`), Catalog (`8082`), Cart (`8083`), Order (`8084`), Payment (`8085`), Frontend (`5173`).
- **Đợi ~15–25 giây** cho đến khi cả 5 cửa sổ Java in ra `Started ...Application in ... seconds` (nếu mở trình duyệt sớm hơn khi Vite vừa lên, Vite có thể log `ECONNREFUSED` tạm thời — chỉ cần chờ thêm vài giây rồi nhấn `F5`).

### 3. Bật HTTPS Tunnel nhận Webhook từ payOS

Mở một cửa sổ PowerShell mới để mở tunnel HTTPS trỏ về `payment-service` (port `8085`):

- **Cách 1 — Dùng ngrok (khuyên dùng với Dev Domain tĩnh miễn phí):**
  ```powershell
  # Chỉ cần cấu hình authtoken 1 lần từ https://dashboard.ngrok.com/get-started/your-authtoken
  ngrok config add-authtoken <YOUR_NGROK_AUTHTOKEN>

  # Chạy tunnel với domain tĩnh (hoặc `ngrok http 8085` nếu dùng domain động)
  ngrok http --url=<your-static-domain>.ngrok-free.dev 8085
  ```
- **Cách 2 — Dùng Cloudflare Tunnel:**
  ```powershell
  cloudflared tunnel --url http://localhost:8085
  ```

Sau đó vào kênh thanh toán trên **my.payos.vn → Webhook**, dán URL sau và bấm **Lưu** *(hệ thống sẽ trả về `200 OK` xác nhận chữ ký ping hợp lệ)*:

```text
https://<tunnel-domain>/api/payments/payos/webhook
```

*(Nếu dùng static domain của ngrok, bạn chỉ cần lưu Webhook trên payOS 1 lần duy nhất; những lần sau chỉ cần chạy lại Bước 2 và lệnh `ngrok` ở Bước 3).*

### 4. Kịch bản kiểm thử End-to-End

1. Truy cập **`http://localhost:5173`**.
2. Đăng nhập tài khoản mẫu:
   - **Khách hàng:** `khachhang@gmail.com` / `Admin12345`
   - **Quản trị viên:** `admin@3tcoffee.vn` / `Admin12345`
3. Thêm sản phẩm vào giỏ hàng → **Đặt hàng** → chọn phương thức **VietQR**.
4. Modal thanh toán hiển thị mã QR động của **payOS**, STK ảo thật, nội dung chuyển khoản và bộ đếm ngược **15 phút**.
5. Quét mã QR bằng app ngân hàng và chuyển đúng số tiền:
   - Cửa sổ tunnel ghi nhận `POST /api/payments/payos/webhook 200`.
   - Giao diện tự polling mỗi 3 giây và tự chuyển sang màn hình **"Thanh toán thành công!"**.
   - Đơn hàng trong **Lịch sử đơn hàng** và trang Admin cập nhật thành **`PAID`** / **`CONFIRMED`**.

---

## Chạy bằng Docker Compose (14 container)

Yêu cầu Docker Desktop (Linux containers) và Docker Compose v2:

```powershell
Copy-Item .env.example .env
# Điền mật khẩu DB, INTERNAL_WEBHOOK_SECRET (khác giá trị mẫu) và PAYOS_* trong .env
docker compose config --quiet
docker compose up -d --build
docker compose ps
.\scripts\smoke.ps1
```

API Gateway mặc định tại `http://localhost:8080` (đổi qua `GATEWAY_PORT` trong `.env`):
- `GET /health`: trạng thái của Nginx Gateway.
- `GET /health/services/{identity|catalog|cart|order|payment|chatbot}`: readiness của từng service và DB.
- Nếu mở tunnel bằng Docker Compose, trỏ tunnel về **`http://localhost:8080`** (Nginx đã chặn `403` các endpoint `/api/payments/internal/*` và `/api/orders/webhook/*`, đồng thời vẫn mở `/api/payments/payos/webhook`).

Xem log hoặc dừng stack:

```powershell
docker compose logs --tail 100 payment-service order-service
docker compose stop
```

---

## Build và kiểm thử tự động

Chạy từ thư mục gốc `3T_Coffee/` (cần JDK 21, profile `test` dùng H2 + Flyway `ddl-auto=validate`):

```powershell
# Kiểm thử toàn bộ microservices backend
.\mvnw.cmd -B -ntp clean verify

# Hoặc chạy riêng module đơn hàng & thanh toán
.\mvnw.cmd -pl :payment-service,:order-service clean test
```

Kiểm thử và build Frontend tại `frontend/`:

```powershell
cd frontend
npm test
npm run build
```

---

## Triển khai VPS (CI/CD)

Website production: https://coffee.tudv.tech/. Hai workflow GitHub Actions được tách riêng:

- [CI](.github/workflows/ci.yml) kiểm thử PR vào `main`, `develop` và các commit push lên `main`.
- [CD](.github/workflows/cd.yml) chạy khi có push lên `develop`. CD gọi workflow CI theo cơ chế reusable workflow, sau đó triển khai chính artifact đã kiểm thử nếu tất cả job CI thành công. Mỗi lần push lên `develop` chỉ thực hiện một lượt build và integration trên GitHub Actions.

Các bước CI/CD:

1. Kiểm tra cú pháp workflow, các script triển khai, Docker Compose và cấu hình Nginx. Test luồng đóng gói, deployment lỗi và rollback bằng môi trường mô phỏng.
2. Chạy kiểm thử sáu backend Java 21, test frontend Node 22 và build các artifact JAR/Vite.
3. Tạo gói release có commit SHA, checksum SHA-256 và file `release.json` trong frontend. Khởi chạy toàn bộ stack production trên GitHub-hosted runner với `.env.example` và secret webhook nội bộ ngẫu nhiên dành riêng cho lần chạy CI, kiểm tra HTML, JavaScript, readiness của sáu service và các endpoint bảo mật. Các container và volume trên runner được dọn sau khi chạy.
4. Lưu báo cáo kiểm thử và audit thư viện npm. Bước audit chỉ cung cấp báo cáo để review, không chặn deployment vì cảnh báo lỗ hổng hoặc lỗi tải dữ liệu audit. Việc quét lỗ hổng HIGH/CRITICAL bằng Trivy (image nền và thư viện Maven/npm) chạy riêng mỗi đêm trong workflow **Security scan** để không làm chậm CI/CD; có thể chạy tay từ tab Actions và báo cáo lưu 14 ngày.
5. Sau khi integration thành công, kiểm tra checksum và commit mới nhất của `develop`, gửi chính gói release đã kiểm thử qua SSH, rồi kiểm tra lại HTTPS, chuyển hướng HTTP và commit đang phục vụ tại `/release.json`.

Các artifact, báo cáo và trạng thái từng job có trong tab **Actions**, dưới tên CI hoặc CD tương ứng. Gói release đã kiểm thử được lưu 14 ngày. Có thể chạy CD thủ công trên `develop` từ Actions khi file workflow CD đã có trên nhánh mặc định `main`. Job deploy sẽ từ chối triển khai lại commit cũ nếu `develop` đã có commit mới hơn.

- VPS sử dụng Docker Compose với `compose.yml` và `compose.prod.yml`. Nginx trên VPS chuyển tiếp domain về `127.0.0.1:8183`; các database và API gateway nằm trong mạng Docker.
- Khóa SSH triển khai được lưu trong GitHub secret `COFFEE_SSH_PRIVATE_KEY`, khóa công khai của máy chủ trong variable `COFFEE_SSH_KNOWN_HOSTS`. VPS nhận bản phát hành qua `scripts/receive-release.sh`.
- Cấu hình production và mật khẩu nằm trong `.env` trên VPS. Điền các biến SMTP, Google, Turnstile, Gemini và payOS theo nhu cầu; webhook payOS sử dụng `https://coffee.tudv.tech/api/payments/payos/webhook`.
- VPS kiểm tra readiness, commit và các route public/nội bộ bằng `scripts/smoke-deployment.sh` trong gói release. Nếu bước khởi động hoặc smoke tại VPS lỗi, `scripts/receive-release.sh` thử khôi phục bản phát hành trước đó, giữ nguyên volume database. Bản release cũ chưa có script smoke chung vẫn được hỗ trợ khi rollback. Kiểm tra HTTPS từ GitHub Actions sẽ báo job lỗi nếu truy cập public hoặc commit đang phục vụ không đúng.
- Đồng bộ `scripts/receive-release.sh` trên VPS với bản đã merge vào `develop` để receiver sử dụng cùng các kiểm tra như job integration. SSH vẫn dùng khóa và `known_hosts` đã thiết lập.

Kiểm tra container đang chạy từ VPS:

```bash
docker ps --filter label=com.docker.compose.project=threet-coffee
bash scripts/smoke-deployment.sh https://coffee.tudv.tech
```

## Tài liệu bổ sung

- [Kiến trúc hệ thống](docs/architecture.md)
- [Hướng dẫn chạy Frontend](frontend/README.md)
- [Cấu hình Gmail SMTP & OTP đăng ký](docs/registration-otp.md)
- [Đăng nhập Google](docs/google-sign-in.md) & [Cloudflare Turnstile](docs/turnstile.md)
- [Chatbot AI tư vấn](docs/user-ai-chatbot.md) & [Cấu hình RAG / Qdrant](docs/rag-knowledge.md)

## Gi?m s?t v?i Prometheus v? Grafana

Stack gi?m s?t l? t?y ch?n, ch?y c?ng Docker Compose. Th?m `GRAFANA_ADMIN_PASSWORD=<m?t-kh?u-m?nh>` v?o `.env` (c? th? ??t `GRAFANA_ADMIN_USER`, m?c ??nh `admin`). Sau ?? ch?y:

```powershell
docker compose -f compose.yml -f compose.monitoring.yml up -d --build
```

Truy c?p Grafana t?i http://localhost:3000 v? m? dashboard **3T Coffee - Services**; Prometheus t?i http://localhost:9090/targets hi?n th? tr?ng th?i thu th?p c?a s?u d?ch v?. Dashboard th? hi?n tr?ng th?i, l?u l??ng, l?i HTTP 5xx, ?? tr? trung b?nh, b? nh? heap v? CPU JVM. D? li?u Prometheus ???c gi? 15 ng?y; d? li?u Grafana v? Prometheus l?u trong Docker volumes. C? th? ??i c?ng b?ng `GRAFANA_PORT` v? `PROMETHEUS_PORT`. ?? d?ng stack: `docker compose -f compose.yml -f compose.monitoring.yml down` (kh?ng th?m `-v` n?u mu?n gi? d? li?u).

C?c endpoint metrics kh?ng y?u c?u ??ng nh?p v? ch? d?nh cho m?ng n?i b? Docker; kh?ng c?ng khai c?ng d?ch v? hay route `/actuator/prometheus` qua gateway. Giao di?n gi?m s?t ch? bind `127.0.0.1`; mu?n truy c?p t? xa c?n tunnel b?o m?t ho?c c? ch? ki?m so?t truy c?p ph? h?p. M?t kh?u qu?n tr? Grafana ch? ???c kh?i t?o khi volume Grafana m?i ???c t?o; thay bi?n m?i tr??ng sau ?? kh?ng ??i m?t kh?u ?? l?u.
