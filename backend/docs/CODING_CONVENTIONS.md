# Quy ước viết mã

- Tổ chức package theo module nghiệp vụ. Đặt tên class và method theo nghiệp vụ, phân chia trách nhiệm theo use case và dùng constructor injection.
- Giữ controller mỏng. Service chịu trách nhiệm về quy tắc nghiệp vụ và transaction. Repository tập trung vào truy vấn và lưu trữ.
- Dùng DTO riêng cho request và response. Dùng Bean Validation cho định dạng dữ liệu và kiểm tra điều kiện nghiệp vụ trong service. Tách mapper khi việc ánh xạ cần tái sử dụng hoặc khó đọc trong service.
- Dùng interface khi có hợp đồng cần tách khỏi cách triển khai hoặc có nhiều triển khai hữu ích.
- Khai báo quan hệ entity rõ ràng, đo số truy vấn khi tải danh sách và phân trang ngay tại repository.
- Đặt cấu hình chung trong `application.yml`, giá trị theo môi trường trong profile tương ứng và cấp bí mật qua biến môi trường.
- Đặt tên test mô tả hành vi và kiểm tra các nhánh lỗi có ảnh hưởng đến hợp đồng.
