# Chuyển giao diện tài khoản sang Ant Design

Ngày: 06/11/2026

Giao diện React dùng Ant Design 6 cho các trường nhập liệu, nút, thông báo, tab xác thực và bảng quản trị kèm phân trang, hộp xác nhận. Theme màu cà phê đặt tại `frontend/src/theme.ts`; `ConfigProvider` dùng locale tiếng Việt. Trang quản trị khách hàng được tải bằng `lazy`.

Quyết định giữ `<form>`, `FormData`, ràng buộc HTML và hợp đồng API hiện có giúp giới hạn thay đổi ở lớp giao diện. `Form.Item` dùng cho nhãn, gợi ý và bố cục; nút Google thật tiếp tục do Google Identity SDK quản lý. Loại bỏ CSS điều khiển cũ và giới hạn selector bảng để tránh xung đột với component Ant Design.

Kiểm chứng được báo cáo trong phiên: 17 kiểm thử frontend và build production thành công. CUA không khả dụng nên chưa kiểm tra trực quan bố cục, tương tác trên trình duyệt hoặc luồng quản trị sau chuyển đổi. Cần kiểm tra các phần này trước khi coi việc xác minh giao diện hoàn tất.

Frontend/module trả HTTP 200, backend báo `UP`, proxy API có phản hồi; kiểm tra render phía máy chủ xác nhận nhãn, tên/loại trường, thuộc tính validation, nút gửi bị vô hiệu hóa và Alert. Sau khi tải trang quản trị bằng `lazy`, bundle đầu là 665,28 kB (gzip 218,00 kB), chunk CustomersPage là 357,53 kB (gzip 113,36 kB). Vite vẫn cảnh báo kích thước chunk, không chặn build.
