# Đăng nhập Google

Giao diện dùng Google Identity Services (GIS) trên trang đăng nhập và đăng ký. Backend xác minh ID token rồi cấp access token/refresh token của 3T Coffee. Luồng popup này chỉ cần **Google OAuth Client ID**, không dùng Client Secret.

## Cấu hình Google Cloud

1. Chọn OAuth client loại **Web application** trong Google Cloud Console.
2. Thêm **Authorized JavaScript origins** theo địa chỉ thực sự dùng:
   - `http://localhost:5173`
   - `http://127.0.0.1:5173` nếu mở frontend bằng IP này.
   - Origin HTTPS của frontend khi triển khai thật, không kèm đường dẫn.
3. Cấu hình branding/audience cho ứng dụng; nếu dự án đang thử nghiệm, bảo đảm tài khoản thử nằm trong danh sách được phép.
4. Điền Client ID vào `.env.identity.local` (file đã được Git bỏ qua):

```dotenv
GOOGLE_CLIENT_ID=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
```

5. Khởi động lại backend bằng `scripts/start-identity-local.ps1`, rồi tải lại trang đăng nhập.

Khi chạy Compose, điền cùng biến trong `.env` gốc. Frontend lấy Client ID công khai qua API, không cần cấu hình lại hoặc rebuild frontend. Không điền Client Secret vào frontend. Chưa cấu hình Client ID thì nút Google báo tạm thời chưa khả dụng; đăng nhập mật khẩu vẫn hoạt động.

## Hành vi tài khoản

- Đăng nhập Google lần đầu tạo tài khoản `CUSTOMER`.
- Lần sau định danh theo `sub` đã được Google ký, không theo email nhập từ trình duyệt.
- Không tự liên kết tài khoản mật khẩu trùng email. Người dùng được hướng dẫn đăng nhập bằng mật khẩu; tính năng liên kết nhà cung cấp chưa nằm trong phạm vi này.
- Tài khoản bị khóa không đăng nhập được bằng Google.
- Hồ sơ họ tên, số điện thoại và địa chỉ đã sửa được giữ lại khi đăng nhập Google lần sau.
- Email được đồng bộ từ Google khi thay đổi, sau khi kiểm tra không trùng tài khoản khác; định danh tài khoản vẫn theo `sub`.
- Tài khoản chỉ dùng Google quản lý/khôi phục mật khẩu tại Google; không gửi liên kết khôi phục mật khẩu nội bộ tới email có thể đã đổi chủ.
- Khi hai thiết bị đăng nhập Google lần đầu cùng lúc, backend xử lý tranh chấp tạo tài khoản bằng một lần thử lại trong transaction mới, không tạo hai tài khoản.

## Xác minh và phiên đăng nhập

Backend kiểm tra chữ ký RS256 bằng public keys của Google, issuer, audience/authorized party, hạn token, thời điểm phát hành, email đã xác minh và nonce. Nonce ngẫu nhiên tồn tại 10 phút, được ràng buộc với cookie HttpOnly/SameSite Strict cùng origin và chỉ dùng thành công một lần; database chỉ lưu hash. Hai yêu cầu không được sử dụng lại cùng nonce.

Các endpoint:

| Method | Đường dẫn | Nội dung |
| --- | --- | --- |
| GET | `/api/auth/google/config` | Trạng thái bật và Client ID công khai |
| POST JSON | `/api/auth/google/challenge` | Tạo nonce và cookie cho lần đăng nhập |
| POST JSON | `/api/auth/google` | Nhận `{ "credential": "ID_TOKEN" }`, kiểm tra cookie/nonce, trả phiên 3T Coffee |

Không gửi Google credential hoặc token của 3T Coffee trong URL. Production phải dùng HTTPS và phục vụ frontend/API cùng origin, hoặc có reverse proxy `/api` tương ứng. Reverse proxy tin cậy phải đặt/ghi đè `X-Forwarded-Proto` để backend nhận đúng HTTPS và đặt cookie Secure. Khi trình duyệt không dùng FedCM, cấu hình `Cross-Origin-Opener-Policy: same-origin-allow-popups` cho frontend để hỗ trợ popup. Vite dev đã đặt header này.

Migration `V3__google_sign_in.sql` thêm định danh Google và bảng nonce, không xóa tài khoản hiện có. Không cần H2 hoặc token giả trong môi trường thật.

## Kiểm tra

Backend có các test dùng chữ ký RSA thật với khóa thử nghiệm cục bộ: token hợp lệ, chữ ký sai, issuer/audience sai, hết hạn, thiếu claim, email chưa xác minh, nonce sai/hết hạn/dùng lại, trùng email và khóa tài khoản. Các khóa thử chỉ tồn tại trong `src/test`; production luôn dùng JWKS của Google. Frontend có test gửi credential, xử lý lỗi và tải lại SDK sau lỗi mạng.

Các test tự động không thay thế việc thử popup với Client ID thật và một tài khoản Google được phép. Nếu chưa có Client ID hoặc công cụ trình duyệt, không thể xác nhận bước chọn tài khoản/consent đã hoạt động trên trình duyệt.

Nguồn: [Google: Setup](https://developers.google.com/identity/gsi/web/guides/get-google-api-clientid), [Google: Verify ID token](https://developers.google.com/identity/gsi/web/guides/verify-google-id-token), [Google: JavaScript API](https://developers.google.com/identity/gsi/web/reference/js-reference).
