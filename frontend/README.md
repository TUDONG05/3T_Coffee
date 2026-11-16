# 3T Coffee Frontend

Giao diện tài khoản React + TypeScript + Vite, dùng Ant Design 6 (`antd`), tiếng Việt, hỗ trợ máy tính và điện thoại. Các màn hình gọi API thật của `identity-service`, không tạo dữ liệu tài khoản giả.

## Thành phần giao diện

`src/main.tsx` thiết lập `ConfigProvider` với locale `vi_VN` và theme đỏ–trắng từ `src/theme.ts`. Chỉnh màu sắc, font, chiều cao điều khiển và token của từng component trong file theme để áp dụng thống nhất.

Các trường dùng chung trong `src/components/ui.tsx` dùng `Input`, `Input.Password`, `Input.TextArea` và `Form.Item`; thông báo dùng `Alert`, nút gửi dùng `Button`. Trang xác thực dùng `Tabs`. Trang quản trị dùng `Table`, `Tag`, `Avatar`, `Empty` và `Modal`, giữ tìm kiếm và phân trang từ máy chủ. `CustomersPage` được tải bằng `lazy` khi cần trang quản trị.

Biểu mẫu vẫn dùng phần tử `<form>`, `FormData` và ràng buộc HTML để giữ cách gửi dữ liệu hiện có; `Form.Item` phục vụ bố cục, nhãn và gợi ý, không chuyển sang kho giá trị của Ant Design Form. Nút đăng nhập Google thật vẫn do Google Identity SDK hiển thị.

Trang chủ có thanh điều hướng và lời giới thiệu; đăng nhập/đăng ký hiển thị trong hộp thoại ở giữa, đóng để trở về trang chủ. Cloudflare Turnstile dùng widget thật và xác minh token ở backend khi được bật. Xem [cấu hình Turnstile](../docs/turnstile.md) để điền Site key và Secret key; mặc định tắt khi chưa có key.

## Chạy cục bộ

Cần Node.js 24 để chạy cả bộ kiểm thử TypeScript trực tiếp bằng Node.

```powershell
cd frontend
npm.cmd install
Copy-Item .env.example .env.local
npm.cmd run dev
```

Mở địa chỉ Local mà Vite in ra (mặc định `http://localhost:5173`). PowerShell dùng `npm.cmd` nếu chính sách máy chặn `npm.ps1`.

- Mặc định `/api` được proxy đến gateway `http://localhost:8080`.
- Nếu chỉ chạy identity-service trên máy, đặt `API_PROXY_TARGET=http://localhost:8081` trong `frontend/.env.local`, rồi khởi động lại Vite.
- Backend dùng cấu hình DB hiện có; cần chạy database và identity-service trước khi thao tác tài khoản. Khi backend chưa chạy, biểu mẫu hiển thị lỗi và cho thử lại.

## Màn hình

| Đường dẫn | Chức năng |
| --- | --- |
| `/` | Trang chủ |
| `/login` | Hộp thoại đăng nhập |
| `/register` | Nhập thông tin, xác thực OTP qua email rồi mới tạo tài khoản và đăng nhập |
| `/forgot-password` | Yêu cầu liên kết khôi phục qua email |
| `/reset-password?token=...` | Đặt lại mật khẩu từ liên kết email |
| `/account` | Xem và sửa họ tên, số điện thoại, địa chỉ nhận hàng mặc định |
| `/account/password` | Đổi mật khẩu; giữ nguyên phiên đăng nhập |
| `/admin/customers` | Danh sách, tìm kiếm, phân trang, khóa/mở khóa tài khoản |

Trang quản trị chỉ hiển thị cho vai trò `ADMIN`; backend kiểm tra quyền cho từng API. Đăng ký công khai tạo vai trò `CUSTOMER`, không tự cấp quyền quản trị. Danh sách API hiện bao gồm cả khách hàng và quản trị viên, có cột vai trò để phân biệt.

Phiên được giữ trong `sessionStorage` của tab, không lưu mật khẩu. Access token hết hạn sẽ tự gia hạn bằng refresh token; phiên không còn hợp lệ sẽ yêu cầu đăng nhập lại. Đăng xuất xóa phiên trên trình duyệt và yêu cầu backend thu hồi refresh token; nếu mất kết nối, giao diện thông báo chưa xác nhận được bước thu hồi.

Địa chỉ nhận hàng là một địa chỉ mặc định cho mỗi tài khoản, tối đa 500 ký tự. Có thể bổ sung hoặc sửa/xóa trong hồ sơ sau khi đăng ký. Các tài khoản đã tồn tại chưa có địa chỉ sẽ hiển thị ô trống. Migration `V2__user_delivery_address.sql` bổ sung cột dữ liệu và giữ nguyên tài khoản hiện có.

## Đăng nhập Google
Xem [hướng dẫn đăng nhập Google](../docs/google-sign-in.md) để cấu hình `GOOGLE_CLIENT_ID`, JavaScript origins và kiểm tra popup. Không cần Client Secret cho luồng hiện tại.

## OTP đăng ký qua email

Xem [cấu hình Gmail SMTP và luồng OTP](../docs/registration-otp.md). Form đăng ký chỉ giữ thông tin tài khoản cơ bản; số điện thoại và địa chỉ được bổ sung trong hồ sơ. Tài khoản chưa được tạo khi mới gửi mã, và chỉ đăng nhập sau khi xác thực OTP thành công.

## Email đặt lại mật khẩu


`identity-service` dùng `PASSWORD_RESET_BASE_URL` (mặc định `http://localhost:5173/reset-password`). Cấu hình trong `.env` gốc khi chạy Compose; URL phải trỏ đúng đến frontend đang chạy. Email đặt lại mật khẩu dùng chung [cấu hình SMTP](../docs/registration-otp.md) với OTP. Khi chưa bật SMTP, liên kết đặt lại mật khẩu vẫn được ghi vào log phục vụ phát triển; OTP đăng ký luôn báo chưa thể gửi và không được ghi vào log.

## Kiểm tra

```powershell
npm.cmd test       # kiểm thử API client, refresh, lỗi mật khẩu và đổi phiên
npm.cmd run build # TypeScript và bản production trong dist/
```

Các test trong `tests/api.test.mjs` dùng transport giả lập để kiểm tra các trường hợp lỗi và race condition. Việc gửi email thật cần cấu hình SMTP và kiểm tra riêng.

Sau đợt chuyển sang Ant Design ngày 06/11/2026, 17 kiểm thử frontend và bản build production đã chạy thành công. Công cụ trình duyệt CUA không khả dụng trong phiên này nên chưa xác minh trực quan các tương tác, bố cục di động và hộp xác nhận quản trị trên trình duyệt; kết quả kiểm thử tự động không thay thế các bước kiểm tra đó.

Kiểm tra HTTP xác nhận frontend và module trả 200, backend báo `UP` và proxy API có phản hồi. Kiểm tra render phía máy chủ xác nhận nhãn, tên/loại trường, thuộc tính validation, nút gửi bị vô hiệu hóa và Alert; các bước này chưa xác minh hành vi trình duyệt. Build sau khi tách trang quản trị còn cảnh báo kích thước chunk của Vite: bundle đầu 665,28 kB (gzip 218,00 kB), chunk CustomersPage 357,53 kB (gzip 113,36 kB).

## Cấu trúc

```text
src/components/  # Trường nhập liệu, thông báo, icon, điều hướng, minh họa
src/context/     # Quản lý phiên đăng nhập
src/pages/       # Biểu mẫu xác thực, hồ sơ, quản trị tài khoản
src/services/    # API client, xử lý lỗi và refresh token
src/types.ts     # Kiểu dữ liệu theo hợp đồng backend
src/theme.ts     # Token Ant Design dùng chung, tông đỏ–trắng
src/index.css    # Giao diện và bố cục responsive
```

Khi triển khai production, phục vụ `dist/` và chuyển tiếp `/api` đến gateway cùng origin. Web server cần trả `index.html` cho các đường dẫn giao diện để tải trực tiếp `/account` hoặc liên kết đặt lại mật khẩu. Proxy trong Vite chỉ dành cho dev. Font Google có font hệ thống dự phòng khi không có mạng.
