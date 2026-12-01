# Quy tắc nghiệp vụ và ranh giới giao dịch

## Tồn kho

Tồn khả dụng bằng `quantity_on_hand - quantity_reserved`. Cả hai giá trị không âm và giữ chỗ không vượt tồn vật lý. Lô bắt buộc khi SKU theo lô, và SKU theo hạn phải theo lô. Chính sách theo hạn cố định sau khi tạo sản phẩm. Khóa ngoại hạn chế đổi chính sách theo lô khi đã có dữ liệu phụ thuộc. Lô của SKU theo hạn cần ngày hết hạn. Dữ liệu hàng hóa trên chứng từ dùng số lượng theo đơn vị cơ sở. Quy đổi, chính sách đơn vị và rounding ở ranh giới nhập liệu cần được thống nhất trước khi làm API.

Khi ghi kho, thực hiện cập nhật tồn, giữ chỗ, chứng từ và sổ biến động trong cùng transaction. Dùng version để phát hiện cập nhật đồng thời, đọc lại và kiểm tra điều kiện khi retry. Khi tạo balance lần đầu, xử lý xung đột unique rồi đọc lại. Cập nhật nhiều balance theo thứ tự định danh ổn định. Tổng reservation ACTIVE phải khớp `quantity_reserved`. Hết hạn theo thời điểm là điều kiện để tiến trình nghiệp vụ chuyển trạng thái và nhả tồn. Lookup ACTIVE phản ánh trạng thái đã lưu.

Sổ kho chỉ thêm. Nhập và chuyển vào dương, xuất và chuyển ra âm, điều chỉnh khác 0. Mỗi lần post có `posting_key` ổn định và khóa duy nhất theo loại chứng từ, đầu chứng từ, dòng và loại biến động. Khi gặp trùng, đọc và đối chiếu payload bằng khóa trong transaction mới hoặc savepoint. Chứng từ điều chỉnh/đảo tạo biến động mới. Service đối chiếu tham chiếu đa hình và thứ tự ghi sổ.

## Định giá

Giá bình quân di động (MWAC) được chọn ở phạm vi SKU trong kho. `average_unit_cost` trên balance lưu snapshot tại vị trí/lô. Service định giá cập nhật các snapshot của cùng SKU–kho nhất quán và cần serialize posting trong phạm vi đó, kể cả lúc chưa có balance. Giá chốt trên sổ và dòng xuất giữ dữ liệu lịch sử. Luồng ghi cần thống nhất tiền tệ chức năng, rounding, số dư 0 và chi phí khi nhập trả hàng. FIFO tương lai cần bảng lớp giá vốn và liên kết tiêu thụ qua migration riêng.

## Chứng từ

Chứng từ mới ở DRAFT. Luồng hợp lệ là DRAFT → PENDING_APPROVAL → CONFIRMED → COMPLETED. Ba trạng thái đầu có thể chuyển sang CANCELLED. Trigger bảo vệ đầu và dòng của chứng từ đã hoàn tất. Sửa sai bằng chứng từ đảo, trả hàng hoặc điều chỉnh. Tính tiến độ nhận/xuất theo tổng dòng đã hoàn tất gắn với từng dòng đặt hàng. Khi chốt, khóa dòng đơn hoặc header thích hợp để chống nhận/xuất vượt số lượng đã đặt. Với nhập hoặc xuất có đơn hàng, service phải xác định khi nào mọi dòng chứng từ bắt buộc tham chiếu dòng đơn. Service cũng bảo đảm chứng từ có dòng, thời điểm hoàn tất hợp lệ và hai vế điều chuyển ghi đồng thời.

Gọi `next_document_number('GOODS_RECEIPT', 2026)` trong transaction gán mã. Hàm dùng [UPSERT nguyên tử](https://www.postgresql.org/docs/16/sql-insert.html) theo loại/năm. Định dạng `PN-2026-000123` do caller tạo từ giá trị trả về. Thống nhất múi giờ xác định năm nghiệp vụ và chính sách gap khi công bố số trước commit.

## Danh tính và hệ thống

Nền tảng hỗ trợ ADMIN, WAREHOUSE_MANAGER, STOREKEEPER, WAREHOUSE_STAFF, ACCOUNTANT và VIEWER. Dịch vụ kiểm tra quyền chức năng và phạm vi kho độc lập. Cơ sở dữ liệu lưu password hash BCrypt và refresh token hash SHA-256. Refresh token được xoay vòng và xử lý thu hồi theo họ. Chính sách người tạo khác người duyệt cho chứng từ giá trị cao thuộc bước nghiệp vụ. Xem [ma trận quyền](AUTHORIZATION_MATRIX.md) và [luồng xác thực](AUTHENTICATION_FLOW.md).

Audit chỉ thêm và chứa JSONB trước/sau có kiểm soát. Loại bỏ bí mật khỏi payload audit. Attachment lưu metadata và khóa object storage. Giải quyết ủy quyền tệp và tham chiếu đa hình ở service. Production cần tách quyền chạy migration khỏi runtime, giới hạn thao tác DDL và TRUNCATE.

Hệ thống có một công ty và nhiều kho. Đa tenant sẽ cần thay đổi khóa duy nhất, FK liên miền, phân quyền, document sequence và chiến lược chuyển dữ liệu hiện có.

Warehouse deactivation gates operational scope without cascading changes to locations or dormant assignments. Stock, active reservations or open documents block the transition. [Warehouse rules](WAREHOUSE_BUSINESS_RULES.md)

Location retirement checks balances, active reservations and open document lines at the actual location. Parent warehouse lifecycle gates operational access and preserves the location's own state. [Location API](API_LOCATION_MANAGEMENT.md)
