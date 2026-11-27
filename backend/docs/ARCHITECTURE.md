# Kiến trúc backend

StockFlow dùng Java 21, Spring Boot 4.0.10, Spring MVC, Spring Data JPA, Flyway và PostgreSQL. Lớp `StockFlowApplication` khởi động ứng dụng và quét component từ package gốc `com.nguyentandung.stockflow.wms`.

## Ba tầng

| Package | Trách nhiệm |
| --- | --- |
| `controller` | Nhận yêu cầu HTTP, kiểm tra request DTO, gọi service và trả response DTO. |
| `service`, `service.impl` | Thực thi quy tắc nghiệp vụ và quản lý transaction. Dùng `service.impl` khi việc tách interface khỏi triển khai có lợi ích cụ thể. |
| `repository` | Truy vấn và lưu dữ liệu qua Spring Data JPA. |

Hướng phụ thuộc là `Controller → Service → Repository → PostgreSQL`. Service độc lập với HTTP. Repository tập trung vào lưu trữ và truy vấn.

| Package hỗ trợ | Trách nhiệm |
| --- | --- |
| `entity` | Mô hình JPA và trạng thái lưu trữ. |
| `dto.request`, `dto.response` | Dữ liệu đầu vào, đầu ra và kiểu phản hồi `ApiResponse<T>`. |
| `mapper` | Chuyển đổi giữa entity và DTO. |
| `exception` | Lỗi ứng dụng và xử lý lỗi HTTP tập trung qua `GlobalExceptionHandler`. |
| `config`, `security` | Cấu hình ứng dụng và tích hợp xác thực, phân quyền khi có yêu cầu. |
| `enums`, `util`, `constant` | Kiểu liệt kê, hàm tiện ích và hằng số có nhiều nơi sử dụng. |

## Vòng đời yêu cầu

Khi bổ sung endpoint nghiệp vụ, Spring MVC chuyển request tới controller và Bean Validation kiểm tra DTO. Controller gọi service. Service áp dụng quy tắc nghiệp vụ, gọi repository trong transaction khi cần và chuyển dữ liệu sang DTO trước khi trả về. Controller chọn mã trạng thái HTTP và dùng `ApiResponse<T>` cho phản hồi nghiệp vụ có body.

Khi service báo lỗi nghiệp vụ hoặc MVC phát hiện request không hợp lệ trong controller ứng dụng, advice chuyển ngoại lệ được hỗ trợ thành phản hồi HTTP. Spring Security xử lý yêu cầu tại tầng filter theo cấu hình hiện hành. Các [chuẩn API](API_STANDARDS.md) mô tả hợp đồng chi tiết.

## Cấu hình môi trường

`application.yml` giữ cấu hình chung. `application-dev.yml` bật log DEBUG cho package ứng dụng. `application-prod.yml` giới hạn thông tin chi tiết trong phản hồi lỗi. Chọn profile bằng `SPRING_PROFILES_ACTIVE`.

Spring Boot đọc `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` và `SPRING_DATASOURCE_PASSWORD` từ môi trường. File `.env.example` liệt kê biến cần cấp khi chạy backend trực tiếp. Hệ thống triển khai cấp giá trị bí mật cho tiến trình backend. Cấu hình Compose hiện phục vụ phát triển cục bộ.

## Phát triển nghiệp vụ WMS

- Triển khai từng use case qua controller, service và repository trong các package theo tầng. Dùng constructor injection và đặt validation nghiệp vụ trong service.
- Thiết kế DTO theo hợp đồng API. Chuyển entity sang DTO trong transaction khi cần truy cập quan hệ lazy. Dùng projection, entity graph hoặc fetch join theo từng truy vấn để xử lý N+1.
- Flyway quản lý schema dưới `src/main/resources/db/migration`. Hibernate dùng `ddl-auto: validate` sau khi Flyway chạy. Xem [thiết kế cơ sở dữ liệu](DATABASE_DESIGN.md) để biết quy ước và thứ tự migration.
- Kiểm thử service bằng unit test, hợp đồng HTTP bằng MVC slice và truy vấn JPA bằng PostgreSQL. Xem [quy ước viết mã](CODING_CONVENTIONS.md).

Các package chưa có triển khai nghiệp vụ dùng `package-info.java` để ghi trách nhiệm. Entity, repository và enum được tổ chức theo miền dưới các tầng hiện có. MapStruct và OpenAPI thuộc phạm vi triển khai API sau này. Xem [cây thư mục](PROJECT_STRUCTURE.md) để tìm mã hiện có.

## Build và kiểm thử

Trong `backend`, chạy `.\mvnw.cmd clean verify` trên Windows hoặc `./mvnw clean verify` trên Linux/macOS với Java 21 và Docker đang chạy. Kiểm thử tích hợp xác nhận Spring khởi động, quét được advice và truy vấn PostgreSQL 16 thông qua Testcontainers. Maven ghi báo cáo vào `target/surefire-reports/`. Xem [README](../README.md) để chạy backend trực tiếp hoặc qua Docker Compose.
