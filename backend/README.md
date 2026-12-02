# StockFlow WMS Backend

Backend dùng Java 21, Spring Boot 4.0.10, Maven và PostgreSQL. Docker Desktop hoặc Docker Engine cần hoạt động để chạy Compose và kiểm thử Testcontainers.

## Chạy bằng Docker Compose

Tạo cặp khóa RSA theo [hướng dẫn Phase 3.1](docs/TASK3_IMPLEMENTATION_REPORT.md#development-keys-and-startup). Đặt thư mục chứa khóa qua biến `JWT_KEY_DIRECTORY`. Compose gắn thư mục khóa ở chế độ chỉ đọc.

Từ thư mục gốc của repository:

```powershell
docker compose up -d postgres
docker compose exec postgres pg_isready
docker compose up -d --build backend
docker compose logs -f backend
```

Compose công bố backend trên `127.0.0.1:8080` và PostgreSQL trên `127.0.0.1:5432`. PostgreSQL dùng volume `pgdata`. Cấu hình và tài khoản Compose dành cho máy phát triển.

## Chạy backend trực tiếp

Với PostgreSQL cục bộ và tài khoản phát triển mặc định, chạy `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev" "-Dspring-boot.run.arguments=--server.address=127.0.0.1"` trong `backend`. Profile này kết nối đến `localhost:5432/stockflow`. Có thể đổi kết nối qua `DB_URL`, `DB_USERNAME` và `DB_PASSWORD`. JVM do Maven khởi chạy dùng UTC để PostgreSQL nhận mã múi giờ được hỗ trợ.

Chuẩn bị PostgreSQL và cấp biến môi trường cho tiến trình backend theo [mẫu `.env.example`](.env.example). Khi chạy trực tiếp, đặt biến trong shell hoặc cấu hình chạy của IDE. Ví dụ với PowerShell, nhập thông tin của cơ sở dữ liệu đang chạy:

```powershell
cd backend
# Cấp JWT_PRIVATE_KEY_PATH và JWT_PUBLIC_KEY_PATH trong shell này trước khi chạy.
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:SPRING_DATASOURCE_URL = Read-Host 'JDBC URL'
$env:SPRING_DATASOURCE_USERNAME = Read-Host 'Database username'
$env:SPRING_DATASOURCE_PASSWORD = Read-Host 'Database password' -MaskInput
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

`-MaskInput` yêu cầu PowerShell 7.2 trở lên. Có thể cấp các biến ngay trong cấu hình chạy của IDE. Trên Linux/macOS, dùng `./mvnw spring-boot:run`. Profile `dev` bật log DEBUG cho ứng dụng. Khi triển khai, đặt `SPRING_PROFILES_ACTIVE=prod`, cấp thông tin kết nối và khóa RSA từ hệ thống quản lý bí mật, rồi cấu hình `JWT_ISSUER` và `JWT_AUDIENCE`.

## Build và kiểm thử

Chạy các lệnh xác minh từ thư mục gốc của kho mã. Các tập lệnh xác minh trực tiếp yêu cầu mật khẩu quản trị tại lời nhắc bảo mật.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-task4-live.ps1
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\backend\scripts\verification\verify-task5-live.ps1
python -B backend/scripts/benchmarks/benchmark-task4.py
python -B backend/scripts/benchmarks/benchmark-task5.py
```

Các benchmark dùng PostgreSQL Docker riêng biệt. Kết quả mới và nhật ký xác minh nằm trong `backend/logs/`. Các tập lệnh theo giai đoạn được lưu trong `backend/scripts/archive/task4/` và `backend/scripts/archive/task5/`.

Chạy `.\mvnw.cmd clean verify` trong `backend` hoặc `./mvnw clean verify` trên Linux/macOS. Kiểm thử khởi động Spring, xác nhận quét component và chạy truy vấn trên PostgreSQL 16 qua Testcontainers. Maven chạy JVM kiểm thử ở UTC để PostgreSQL nhận mã múi giờ nhất quán.

- [Kiến trúc](docs/ARCHITECTURE.md)
- [Cấu trúc dự án](docs/PROJECT_STRUCTURE.md)
- [Quy ước viết mã](docs/CODING_CONVENTIONS.md)
- [Chuẩn API](docs/API_STANDARDS.md)
- [Thiết lập xác thực cho môi trường phát triển](docs/DEVELOPMENT_SETUP.md)
- [API xác thực](docs/API_AUTHENTICATION.md)
- [Kết quả nghiệm thu Task 3](docs/TASK3_FINAL_ACCEPTANCE_REPORT.md)
- [Thiết kế cơ sở dữ liệu và danh sách migration](docs/DATABASE_DESIGN.md)
- [Sơ đồ quan hệ](docs/ERD.md)
- [Từ điển dữ liệu](docs/DATA_DICTIONARY.md)
- [Ánh xạ JPA](docs/ENTITY_MAPPING.md)
- [Quy tắc nghiệp vụ](docs/BUSINESS_RULES.md)

For catalog acceptance, see [Task 4 final acceptance](docs/TASK4_FINAL_ACCEPTANCE_REPORT.md) and the [local verification instructions](postman/TASK4_README.md).
