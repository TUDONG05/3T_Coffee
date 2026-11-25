# Ràng buộc gợi ý món chatbot

## Phạm vi đã được người dùng chấp thuận

Thực hiện mục 1–2 của đề xuất sau benchmark: ràng buộc số lượng, ngân sách, loại món tại backend và đồng bộ lời trả lời với thẻ. Không thay UI nguồn, schema API, model hay hành động đặt hàng.

## Bối cảnh

Java 21/Spring Boot chatbot-service. ChatCatalogClient lấy catalog và xếp hạng tối đa 16 món. ChatService đưa ứng viên cho Gemini và chỉ kiểm tra ID, tối đa 3 thẻ. ChatFallback có parser ngân sách/số lượng riêng. Gemini có thể trả lời nhiều món hơn khách yêu cầu. Product hiện không lưu danh mục; cần metadata nội bộ mà không đổi payload công khai.

## Thiết kế

1. Một parser/selector cho yêu cầu tư vấn: phát hiện intent, số lượng số/chữ, giá VND/k/nghìn, so sánh nghiêm ngặt, ngân sách mỗi món/tổng và danh mục từ catalog. Kế thừa ràng buộc từ các lượt user gần đây nhưng ưu tiên yêu cầu mới. Không coi câu hỏi chính sách/đơn hàng là yêu cầu mua món. Nếu không hiểu rõ yêu cầu quan trọng thì hỏi lại thay vì gợi ý tùy tiện.
2. Lọc trước khi chọn top ứng viên để giá/category không bị loại vì xếp hạng. Với tổng ngân sách, chọn tập tối đa 3 món trong tổng cho phép. Không hứa đủ món nếu catalog không đủ; không tự thêm món vượt điều kiện.
3. Cho Gemini chọn ứng viên nhưng backend duyệt lại. Với intent gợi ý món thông thường, dựng phần danh sách tên/giá bằng dữ liệu canonical và tập đã kiểm tra; không giữ đoạn AI bịa thêm món/giá. Yêu cầu dị ứng/chế độ ăn chưa đủ dữ liệu cần trả lời thận trọng, không gợi ý món được bảo đảm an toàn. Câu hỏi thông tin/chính sách và giá tiếp nối tiếp tục dùng Gemini bình thường.
4. Fallback dùng chung constraints/selection, không bỏ qua ràng buộc khi provider lỗi. Không thay chữ ký request/response, chỉ có thể thêm phương thức nội bộ.

## Tiêu chí chấp nhận

- “1 đồ uống không quá 15k”: đúng 1 món, đúng đồ uống, giá <=15k ở cả văn bản và thẻ.
- “2 món cà phê dưới 40.000đ mỗi món”: đủ 2 nếu có, từng món <40k, đúng danh mục cà phê.
- “2 món tổng dưới 40k”: tổng <40k, không hiểu thành giá mỗi món.
- “2 món tổng không quá 40k”: tổng <=40k; thiếu món phù hợp thì báo rõ.
- Ngân sách không có món: không có thẻ, không bịa sản phẩm; nguồn catalog lỗi không được nói chắc không có món.
- Không lấy món khác loại để lấp đủ số lượng. Không lấy số phút/ngày từ chính sách làm số món/ngân sách.
- Bộ lọc và output vẫn hoạt động khi Gemini trả ID trùng/ngoài danh sách/giá giả hoặc lỗi provider.
- Không làm hỏng truy vấn chính sách, hỏi giá, liệt kê, dị ứng hoặc hội thoại tiếp nối.

## Kiểm chứng

Viết regression tests parser/selector và tích hợp ChatService, chạy toàn bộ chatbot-service tests. Chạy benchmark thật các ca giới hạn số lượng, tổng tiền, thiếu ứng viên và các ca chính sách/hội thoại; ghi riêng so với benchmark gốc.

## Tiến độ

- [x] Review thiết kế
- [x] Triển khai và kiểm thử hồi quy
- [ ] Review mã, chạy benchmark thật, cập nhật tài liệu
