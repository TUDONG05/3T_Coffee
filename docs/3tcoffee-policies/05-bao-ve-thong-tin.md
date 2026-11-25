# 3TCoffee — Chính sách bảo vệ thông tin khách hàng

Tài liệu mô phỏng cho chatbot demo. Phiên bản 1.0, ngày 25/11/2026. Nội dung mô tả quy trình giả định, cần rà soát trước khi vận hành thật.

## Thu thập và sử dụng

Quán thu thập thông tin cần thiết như họ tên, email, số điện thoại, địa chỉ giao nhận, lịch sử đơn và phản ánh để quản lý tài khoản, thực hiện đơn, đối soát và hỗ trợ. Thông tin quảng cáo chỉ gửi khi khách đồng ý; khách có thể yêu cầu ngừng nhận.

Không yêu cầu mật khẩu ngân hàng, OTP hoặc số thẻ đầy đủ trong hội thoại. Không công khai thông tin tài khoản, địa chỉ hoặc lịch sử mua của khách.

## Phạm vi chia sẻ

Nhân viên chỉ tiếp cận thông tin trong phạm vi nhiệm vụ. Đơn vị giao nhận được cung cấp tên, điện thoại và địa chỉ cần giao. Nhà cung cấp thanh toán nhận dữ liệu cần thiết để xử lý giao dịch. Không bán danh sách khách hàng.

Chatbot demo sử dụng Gemini để tạo câu trả lời và Qdrant để truy xuất tài liệu tri thức. Nội dung câu hỏi và ngữ cảnh liên quan có thể được gửi tới nhà cung cấp AI. Khách không nên gửi dữ liệu nhạy cảm; tài liệu nội bộ chứa dữ liệu cá nhân không được đưa vào kho RAG công khai.

## Thời hạn lưu giữ đề xuất

Thông tin hồ sơ được giữ khi tài khoản còn hoạt động. Dữ liệu hỗ trợ được giữ tối đa 12 tháng sau khi đóng yêu cầu. Với đơn hàng và giao dịch, việc lưu giữ tuân theo nhu cầu đối soát và các nghĩa vụ áp dụng; không tự hứa xóa hồ sơ giao dịch ngay khi xóa tài khoản.

Chatbot demo không cung cấp chức năng tra cứu lịch sử hội thoại lâu dài. Điều này không đồng nghĩa nhà cung cấp AI hoặc hạ tầng không lưu nhật ký; thời hạn của các bên đó phải được kiểm tra theo cấu hình và điều khoản thực tế.

## Yêu cầu của khách

Khách cập nhật hồ sơ qua chức năng tài khoản hoặc gửi yêu cầu xem, sửa, xóa dữ liệu tới kênh hỗ trợ. Quán xác nhận tiếp nhận trong 2 ngày làm việc, kiểm tra danh tính và dự kiến trả lời hướng xử lý trong 7 ngày làm việc. Trường hợp cần thêm thời gian phải thông báo lý do.

Kênh liên hệ mô phỏng: hotro@3tcoffee.example; hotline minh họa 024 0000 0303. Đây không phải kênh hoạt động thực tế. Với bản demo, gửi yêu cầu qua người vận hành trình diễn.