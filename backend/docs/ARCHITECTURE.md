# Kiến trúc backend

StockFlow dùng Java 21, Spring Boot 4.0.10, Spring MVC, Spring Data JPA, Flyway và PostgreSQL. Lớp `StockFlowApplication` khởi động ứng dụng và quét component từ package gốc `com.nguyentandung.stockflow.wms`.

## Modular Monolith

Mỗi module sở hữu mô hình JPA trong `domain` và repository trong `infrastructure`. Khi thêm use case, đặt controller và DTO HTTP trong `api` và service trong `application` của module.

| Module | Trách nhiệm | Phụ thuộc trực tiếp vào module nghiệp vụ |
| --- | --- | --- |
| `auth` | Người dùng, vai trò, quyền, refresh token, phân công kho | system qua hợp đồng audit |
| `catalog` | Sản phẩm, đơn vị, danh mục, mã vạch, nhà cung cấp, khách hàng | — |
| `warehouse` | Kho và vị trí | — |
| `inventory` | Lô, số dư, biến động, giữ chỗ | auth, catalog, sales, warehouse |
| `purchasing` | Đơn mua | catalog |
| `receiving` | Phiếu nhập | catalog, inventory, purchasing, warehouse |
| `sales` | Đơn bán | catalog |
| `issuing` | Phiếu xuất | catalog, inventory, sales, warehouse |
| `transfer` | Điều chuyển | catalog, inventory, warehouse |
| `adjustment` | Điều chỉnh tồn kho | catalog, inventory, warehouse |
| `system` | Đánh số, audit, tệp đính kèm | auth |

Controller gọi service. Service quản lý transaction và chỉ truy cập repository của module mình. Khi cần gọi nghiệp vụ liên module, dùng hợp đồng công khai trong tầng application và giữ hướng gọi không có chu trình. Các liên kết JPA hiện hữu được giữ nguyên.

`shared.response` và `shared.exception` chứa thành phần HTTP dùng chung. `shared.persistence` chứa các lớp cơ sở và enum dùng chung. Liên kết audit từ `AuditableEntity` đến `auth.domain.User` tạo phụ thuộc hai chiều giữa hai package này ở lớp persistence vì `User` kế thừa lớp cơ sở dùng chung.

Auth đọc trạng thái kho bằng truy vấn PostgreSQL phục vụ quyết định phạm vi. Auth không gọi repository nội bộ của module warehouse. Module system tham chiếu thực thể người dùng để lưu FK audit và không gọi dịch vụ auth.

ArchUnit hỗ trợ kiểm tra quy tắc phụ thuộc package. Spring Modulith có thể kiểm tra module nhưng cần mô tả các liên kết JPA được phép. Giai đoạn này giữ nguyên dependency Maven và dùng kiểm thử tích hợp hiện có cho Spring và JPA cùng rà soát import.

## Vòng đời yêu cầu

Khi bổ sung endpoint nghiệp vụ, Spring MVC chuyển request tới controller và Bean Validation kiểm tra DTO. Controller gọi service. Service áp dụng quy tắc nghiệp vụ, gọi repository trong transaction khi cần và chuyển dữ liệu sang DTO trước khi trả về. Controller chọn mã trạng thái HTTP và dùng `ApiResponse<T>` cho phản hồi nghiệp vụ có body.

Khi service báo lỗi nghiệp vụ hoặc MVC phát hiện request không hợp lệ trong controller ứng dụng, advice chuyển ngoại lệ được hỗ trợ thành phản hồi HTTP. Spring Security xử lý yêu cầu tại tầng filter theo cấu hình hiện hành. Các [chuẩn API](API_STANDARDS.md) mô tả hợp đồng chi tiết.

## Cấu hình môi trường

`application.yml` giữ cấu hình chung. `application-dev.yml` bật log DEBUG cho package ứng dụng. `application-prod.yml` giới hạn thông tin chi tiết trong phản hồi lỗi. Chọn profile bằng `SPRING_PROFILES_ACTIVE`.

Spring Boot đọc `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` và `SPRING_DATASOURCE_PASSWORD` từ môi trường. File `.env.example` liệt kê biến cần cấp khi chạy backend trực tiếp. Hệ thống triển khai cấp giá trị bí mật cho tiến trình backend. Cấu hình Compose hiện phục vụ phát triển cục bộ.

## Phát triển nghiệp vụ WMS

- Triển khai từng use case qua controller, service và repository trong module sở hữu. Dùng constructor injection và đặt validation nghiệp vụ trong service.
- Thiết kế DTO theo hợp đồng API. Chuyển entity sang DTO trong transaction khi cần truy cập quan hệ lazy. Dùng projection, entity graph hoặc fetch join theo từng truy vấn để xử lý N+1.
- Flyway quản lý schema dưới `src/main/resources/db/migration`. Hibernate dùng `ddl-auto: validate` sau khi Flyway chạy. Xem [thiết kế cơ sở dữ liệu](DATABASE_DESIGN.md) để biết quy ước và thứ tự migration.
- Kiểm thử service bằng unit test, hợp đồng HTTP bằng MVC slice và truy vấn JPA bằng PostgreSQL. Xem [quy ước viết mã](CODING_CONVENTIONS.md).

Chỉ tạo package khi có mã triển khai. Xem [cây thư mục](PROJECT_STRUCTURE.md) để tìm mã hiện có.

## Build và kiểm thử

Trong `backend`, chạy `.\mvnw.cmd clean verify` trên Windows hoặc `./mvnw clean verify` trên Linux/macOS với Java 21 và Docker đang chạy. Kiểm thử tích hợp xác nhận Spring khởi động, quét được advice và truy vấn PostgreSQL 16 thông qua Testcontainers. Maven ghi báo cáo vào `target/surefire-reports/`. Xem [README](../README.md) để chạy backend trực tiếp hoặc qua Docker Compose.
