# Cloudflare Turnstile

Giao diện dùng widget chính thức của Cloudflare. Backend kiểm tra token bằng Siteverify trước khi xử lý đăng nhập, bắt đầu đăng ký, xác thực/gửi lại OTP đăng ký, quên mật khẩu, đặt lại mật khẩu và đăng nhập Google. Refresh token, đăng xuất và lấy cấu hình không cần challenge.

## Cấu hình local

Trong `.env.identity.local` ở thư mục gốc, điền key của widget do bạn tạo trong Cloudflare Dashboard:

```dotenv
TURNSTILE_ENABLED=true
TURNSTILE_SITE_KEY=your-site-key
TURNSTILE_SECRET_KEY=your-secret-key
TURNSTILE_ALLOWED_HOSTNAMES=localhost,127.0.0.1
```

Thêm hostname bạn dùng vào danh sách hostname của widget trong Cloudflare. Khi triển khai, thay danh sách bằng tên miền thực tế. Secret key chỉ nằm ở backend; không thêm vào biến `VITE_*` và không commit file cấu hình riêng.

Khởi động lại backend bằng `scripts/start-identity-local.ps1` sau khi sửa. Frontend đọc Site key từ `GET /api/auth/turnstile/config`, không cần lưu key riêng trong cấu hình Vite. API này chỉ trả `enabled` và `siteKey`.

Chạy Docker Compose: điền cùng các biến trong `.env` gốc và tạo lại container identity-service. Mặc định `TURNSTILE_ENABLED=false` để cấu hình chưa có key không làm gián đoạn phát triển. Khi tắt, widget được ẩn và các yêu cầu không được bảo vệ bằng Turnstile.

## Hành vi

Frontend gửi token trong header `X-Turnstile-Token`; các trường JSON tài khoản giữ nguyên. Token được làm mới sau mỗi lần gửi vì token Cloudflare chỉ dùng một lần. Token hết hạn hoặc widget không tải được sẽ yêu cầu xác minh lại. Khi bảo vệ đã bật, backend từ chối yêu cầu thiếu token, token không hợp lệ hoặc không xác minh được với Cloudflare.

Việc xác minh Cloudflare cần kết nối mạng ở cả trình duyệt và backend. Widget hiển thị kết quả thật; ứng dụng không tự vẽ dấu “Thành công”.

## Kiểm thử

Kiểm thử tự động dùng upstream giả lập để xác nhận logic xác minh và lỗi, không giải CAPTCHA thật. Cloudflare có [khóa thử nghiệm chính thức](https://developers.cloudflare.com/turnstile/troubleshooting/testing/) để kiểm tra local; khóa thử nghiệm không bảo vệ môi trường thật. Nếu dùng khóa thử nghiệm, lưu ý hostname trả về là `example.com` theo tài liệu Cloudflare, nên cấu hình allowlist kiểm thử tương ứng.

## Tài liệu

- [Nhúng widget](https://developers.cloudflare.com/turnstile/get-started/client-side-rendering/)
- [Xác minh token ở server](https://developers.cloudflare.com/turnstile/get-started/server-side-validation/)
