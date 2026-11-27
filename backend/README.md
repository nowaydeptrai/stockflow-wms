# StockFlow WMS Backend

Backend dùng Java 21, Spring Boot 4.0.10, Maven và PostgreSQL. Docker Desktop hoặc Docker Engine cần hoạt động để chạy Compose và kiểm thử Testcontainers.

## Chạy bằng Docker Compose

Từ thư mục gốc của repository:

```powershell
docker compose up -d postgres
docker compose exec postgres pg_isready
docker compose up -d --build backend
docker compose logs -f backend
```

Backend lắng nghe trên cổng 8080. PostgreSQL dùng volume `pgdata`. Compose hiện tại dùng cấu hình và tài khoản dành cho máy phát triển.

## Chạy backend trực tiếp

Với PostgreSQL cục bộ và tài khoản phát triển mặc định, chạy `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"` trong `backend`. Profile này kết nối đến `localhost:5432/stockflow`. Có thể đổi kết nối qua `DB_URL`, `DB_USERNAME` và `DB_PASSWORD`. JVM do Maven khởi chạy dùng UTC để PostgreSQL nhận mã múi giờ được hỗ trợ.

Chuẩn bị PostgreSQL và cấp biến môi trường cho tiến trình backend theo [mẫu `.env.example`](.env.example). Khi chạy trực tiếp, đặt biến trong shell hoặc cấu hình chạy của IDE. Ví dụ với PowerShell, nhập thông tin của cơ sở dữ liệu đang chạy:

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:SPRING_DATASOURCE_URL = Read-Host 'JDBC URL'
$env:SPRING_DATASOURCE_USERNAME = Read-Host 'Database username'
$env:SPRING_DATASOURCE_PASSWORD = Read-Host 'Database password' -MaskInput
.\mvnw.cmd spring-boot:run
```

`-MaskInput` yêu cầu PowerShell 7.2 trở lên. Có thể cấp các biến ngay trong cấu hình chạy của IDE. Trên Linux/macOS, dùng `./mvnw spring-boot:run`. Profile `dev` bật log DEBUG cho ứng dụng. Khi triển khai, đặt `SPRING_PROFILES_ACTIVE=prod` và cấp thông tin kết nối từ hệ thống quản lý bí mật của môi trường. Dành `JWT_SECRET` cho lúc triển khai JWT.

## Build và kiểm thử

Chạy `.\mvnw.cmd clean verify` trong `backend` hoặc `./mvnw clean verify` trên Linux/macOS. Kiểm thử khởi động Spring, xác nhận quét component và chạy truy vấn trên PostgreSQL 16 qua Testcontainers. Maven chạy JVM kiểm thử ở UTC để PostgreSQL nhận mã múi giờ nhất quán.

- [Kiến trúc](docs/ARCHITECTURE.md)
- [Cấu trúc dự án](docs/PROJECT_STRUCTURE.md)
- [Quy ước viết mã](docs/CODING_CONVENTIONS.md)
- [Chuẩn API](docs/API_STANDARDS.md)
- [Thiết kế cơ sở dữ liệu và danh sách migration](docs/DATABASE_DESIGN.md)
- [Sơ đồ quan hệ](docs/ERD.md)
- [Từ điển dữ liệu](docs/DATA_DICTIONARY.md)
- [Ánh xạ JPA](docs/ENTITY_MAPPING.md)
- [Quy tắc nghiệp vụ](docs/BUSINESS_RULES.md)
