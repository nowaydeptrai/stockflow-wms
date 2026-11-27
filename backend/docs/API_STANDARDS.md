# Chuẩn REST API

Dùng danh từ số nhiều trong đường dẫn tài nguyên, ví dụ mẫu `/api/v1/products/{id}`. Dùng GET để đọc, POST để tạo, PUT để thay thế, PATCH để cập nhật một phần và DELETE để xóa. Trả 201 kèm `Location` khi tạo thành công, 204 cho thao tác thành công không có body, 400 cho request sai định dạng và 404 cho tài nguyên không tồn tại. Dùng 409 cho xung đột trạng thái, 422 cho vi phạm nghiệp vụ và 401 hoặc 403 theo kết quả xác thực hay phân quyền.

Trả DTO theo envelope `ApiResponse<T>` cho các endpoint nghiệp vụ có body. Trường `timestamp` biểu diễn thời điểm UTC theo ISO 8601. `data` chứa DTO hoặc bằng `null` khi lỗi. `GlobalExceptionHandler` dành cho controller trong package ứng dụng, xử lý lỗi nghiệp vụ và các ngoại lệ MVC do Spring hỗ trợ. Spring Boot và Spring Security tiếp tục xử lý lỗi ở tầng hạ tầng theo cơ chế mặc định.

Danh sách dùng `page` bắt đầu từ 0, `size` có giá trị mặc định và giới hạn tối đa theo endpoint, cùng `sort=field,asc` hoặc `sort=field,desc`. Chỉ chấp nhận trường lọc và sắp xếp được công bố. Dùng khóa phụ ổn định khi giá trị sắp xếp trùng. Trả DTO có danh sách và metadata phân trang ổn định thay vì công khai đối tượng phân trang của Spring Data.

Controller kiểm tra request bằng Bean Validation. Thông báo lỗi nghiệp vụ cần an toàn để hiển thị cho client. Ghi chi tiết kỹ thuật ở log phù hợp và tránh đưa stack trace, thông tin kết nối hoặc bí mật vào response.
