# Đăng ký với OTP qua Gmail SMTP

Đăng ký bằng mật khẩu gồm hai bước: nhập họ tên, email và mật khẩu; sau đó nhập mã OTP 6 chữ số gửi đến email. Tài khoản và phiên đăng nhập chỉ được tạo sau khi mã hợp lệ. Số điện thoại và địa chỉ có thể bổ sung trong trang hồ sơ.

## Cấu hình Gmail

1. Bật xác minh hai bước cho tài khoản Google, rồi tạo [App Password](https://support.google.com/accounts/answer/185833). Một số tài khoản do tổ chức quản lý có thể không hỗ trợ tùy chọn này.
2. Điền vào `.env.identity.local` ở thư mục gốc:

```dotenv
SMTP_ENABLED=true
SMTP_HOST=smtp.gmail.com
SMTP_PORT=587
SMTP_USERNAME=your-address@gmail.com
SMTP_PASSWORD=your-app-password
SMTP_FROM=your-address@gmail.com
```

`SMTP_PASSWORD` là App Password, không phải mật khẩu đăng nhập Google. Khi sao chép App Password hiển thị theo nhóm, bỏ các dấu cách giữa nhóm. Không đưa mật khẩu vào frontend, Git hoặc chat.

3. Khởi động lại backend bằng `scripts/start-identity-local.ps1`. Nếu chạy Compose, điền các biến trên vào `.env` rồi tạo lại container identity-service.
4. Mở `/register`, đăng ký bằng một email bạn nhận được thư và kiểm tra cả thư mục spam.

SMTP dùng xác thực và STARTTLS bắt buộc, với thời gian chờ hữu hạn. Khi chưa điền thông tin, giữ `SMTP_ENABLED=false`; backend sẽ báo chưa thể gửi OTP, không tự xác thực và không ghi OTP vào log. Không cần cấu hình thêm ở Vite.

## OTP và gửi lại

Mã có hiệu lực 5 phút, dùng một lần. Có thể nhập sai tối đa 5 lần; gửi lại cần chờ ít nhất 60 giây và bị giới hạn theo email. Gửi lại làm mã trước đó mất hiệu lực. Thời gian trên giao diện chỉ là hướng dẫn; backend quyết định mã còn hợp lệ hay không.

Pending registration được lưu riêng với mật khẩu và mã đã băm. Các tài khoản đã tồn tại giữ nguyên cách đăng nhập; đăng nhập Google tiếp tục dựa vào danh tính Google được backend xác minh.

## API

| Yêu cầu | Kết quả |
| --- | --- |
| `POST /api/auth/register` với thông tin tài khoản | `202` và `{registrationId,email,expiresIn,retryAfter}`; chưa có token đăng nhập |
| `POST /api/auth/register/verify` với `{registrationId,otp}` | `201` với token và hồ sơ khi mã đúng |
| `POST /api/auth/register/resend` với `{registrationId}` | Cấp mã mới khi hết thời gian chờ |

Cả ba bước dùng `X-Turnstile-Token` khi Turnstile được bật. API không trả OTP hoặc mật khẩu. Lỗi gửi mail, mã sai/hết hạn và giới hạn gửi được trả riêng để giao diện cho phép thử lại phù hợp.

## Tài liệu

- [Gmail SMTP](https://developers.google.com/workspace/gmail/imap/imap-smtp)
- [Spring Boot gửi email](https://docs.spring.io/spring-boot/reference/io/email.html)
