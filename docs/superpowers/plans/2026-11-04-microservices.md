# Kế hoạch chỉnh bộ khung microservice

Mục tiêu: bộ khung chạy độc lập cho các miền nghiệp vụ trong hai tài liệu đề tài.

Giữ Java 21/Spring Boot 4.1.2; Maven quản lý build. Mỗi service có main, JAR, cấu hình, database/user và image riêng. Nginx làm gateway, Docker DNS định vị service.

- [x] Chứng minh lỗi datasource ban đầu bằng Maven test; kiểm tra health trước khi sửa thất bại với HTTP 401 thay vì 200.
- [x] Root POM thành aggregator; tạo identity, catalog, cart, order, payment, chatbot trong services/, không phụ thuộc mã nghiệp vụ của nhau.
- [x] Thêm MySQL riêng, Qdrant, gateway và Compose; bí mật qua môi trường.
- [x] README, ranh giới dữ liệu, giao tiếp, phân công và giới hạn.
- [x] Maven verify: sáu JAR, 24 test qua. Compose base/dev kiểm tra cấu hình thành công.
- [ ] Kiểm thử container và smoke thực tế: Docker Engine chưa chạy.

Kiểm tra trọng tâm: DB/password qua môi trường, test không cần Docker, health công khai, API bị chặn mặc định, gateway chỉ chuyển tiếp health cần thiết, không truy cập DB chéo service. Không tạo nghiệp vụ giả trả thành công.
