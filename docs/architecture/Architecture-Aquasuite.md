# Backend Architecture - AquaSuite Layered Monolith

## System State and Architecture Overview

Tài liệu này mô tả chuẩn kiến trúc backend đang vận hành của hệ thống AquaSuite, phản ánh đúng cấu trúc package thực tế trong `src/main/java/com/aquasuite/ims` và các quy tắc kiểm định kiến trúc tự động qua ArchUnit.

### Current System Baseline

- **Runtime & Framework**: Java 21, Spring Boot 3.5.16 (quản lý qua `pom.xml`, BOM quản lý Spring Framework 6.2.x và Spring Security 6.5.x).
- **Base Package**: Toàn bộ mã nguồn nằm dưới gói `com.aquasuite.ims`.
- **Database Baseline**: PostgreSQL là hệ quản trị cơ sở dữ liệu chuẩn duy nhất, quản lý schema qua Flyway (`src/main/resources/db/migration/V1__create_aquasuite_baseline.sql` và các migration tiến tiếp `V2`–`V55`) kết hợp Hibernate `ddl-auto=validate`.
- **Core Shared Components**:
  - `com.aquasuite.ims.AquasuiteBeApplication`: Main class khởi chạy ứng dụng.
  - `com.aquasuite.ims.common.ApiResponse<T>`: Cấu trúc response chuẩn cho HTTP API (`success`, `code`, `message`, `data`, `errors`, `timestamp`).
  - `com.aquasuite.ims.common.FieldErrorDetail`: Chi tiết lỗi validation từng trường (`field`, `message`).
  - `com.aquasuite.ims.common.PageQuery` & `com.aquasuite.ims.common.PageResponse<T>`: Hạ tầng phân trang dùng chung.
  - `com.aquasuite.ims.util.PageableUtils`: Tiện ích làm sạch `Pageable`, giới hạn `size <= 100` và whitelist trường sắp xếp.
  - `com.aquasuite.ims.exception.GlobalExceptionHandler`: Bộ xử lý lỗi tập trung qua `@RestControllerAdvice`.
  - `com.aquasuite.ims.exception.AppException`: Ngoại lệ nghiệp vụ kế thừa `RuntimeException`, mang theo `BaseErrorCode`.
  - `com.aquasuite.ims.exception.CommonErrorCode`: Enum mã lỗi hệ thống (`SYS_001` đến `SYS_005`, `AUTH_001`, `AUTH_002`, `DB_001`).
  - `com.aquasuite.ims.security.*`: Hạ tầng Spring Security + JWT (`AuthSecurityConfig`, `JwtTokenService`, `JwtDecoderConfig`, `AccessAuthenticationConverter`, `AppUserDetails`, `UserDetailsServiceImpl`, `AuthSecurityErrorHandlers`).
- **Architectural Evolution Note**: Hệ thống trước đây từng thử nghiệm cấu trúc Modular Monolith với `com.aquasuite.ims.module.<name>/{api,internal}` và `com.aquasuite.ims.share`. Hiện tại toàn bộ codebase đã chuyển sang **kiến trúc 3 tầng phân nhóm theo miền nghiệp vụ (3-Layer Architecture with Domain Subpackages)**; hai package cũ `com.aquasuite.ims.module..` và `com.aquasuite.ims.share..` đã ngừng sử dụng và bị cấm import bởi `ThreeLayerArchitectureTest`.

### Package Structure

Kiến trúc chuẩn hóa đặt trực tiếp dưới base package `com.aquasuite.ims`, phân tầng theo trách nhiệm kỹ thuật và phân nhóm con theo domain nghiệp vụ:

```text
com.aquasuite.ims
├── AquasuiteBeApplication.java
├── common/                       # DTO hạ tầng dùng chung (ApiResponse, FieldErrorDetail, PageQuery, PageResponse)
├── config/                       # Cấu hình Spring chung (Async, Flyway, Mail, Redis, PayOS) + <domain>/ (kể cả dev/ seeders)
├── controller/
│   └── <domain>/                 # REST Controllers (HTTP boundary, validation, @PreAuthorize)
├── service/
│   └── <domain>/                 # Business Logic Interfaces
│       ├── impl/                 # Service Implementations
│       └── helper/               # Domain helpers (khi cần tách logic phụ trợ)
├── repository/
│   └── <domain>/                 # Spring Data JPA Repositories
├── entity/
│   └── <domain>/                 # JPA Entities (không tạo ORM relation chéo domain)
├── dto/
│   └── <domain>/                 # Request / Response DTOs
├── enums/
│   └── <domain>/                 # Domain Enums độc lập với các tầng khác
├── event/
│   └── <domain>/                 # Domain Events (Java records)
├── listener/
│   └── <domain>/                 # Spring Event Listeners (@TransactionalEventListener)
├── exception/                    # AppException, BaseErrorCode, CommonErrorCode, GlobalExceptionHandler
│   └── <domain>/                 # Domain-specific ErrorCode enums & translators
├── mapper/
│   └── <domain>/                 # MapStruct mappers
├── integration/
│   └── <domain>/                 # Adapter tích hợp bên ngoài / dịch vụ lưu trữ / payment / thông báo
├── security/                     # Spring Security filter chain, JWT decoder/issuer, UserDetails
├── validation/
│   └── <domain>/                 # Custom Bean Validation annotations & validators
├── excel/                        # Hạ tầng import/export Excel dùng chung (dto, exporter, importer, storage, tracker)
└── util/                         # Tiện ích thuần (PageableUtils)
```

Đây là cây package theo vai trò thực tế, không bắt buộc mọi domain phải có đầy đủ tất cả các subpackage (ví dụ: chỉ tạo `mapper/<domain>`, `validation/<domain>`, `integration/<domain>` hoặc `listener/<domain>` khi domain có nhu cầu thực tế).

---

## Layer Boundaries and ArchUnit Rules

Các ranh giới kiến trúc được kiểm định tự động tại `src/test/java/com/aquasuite/ims/architecture/ThreeLayerArchitectureTest.java` (sử dụng `archunit-junit5`):

1. **Rule 1 — Service không phụ thuộc Controller**: Các class trong `com.aquasuite.ims.service..` không được import hay phụ thuộc vào `com.aquasuite.ims.controller..`.
2. **Rule 2 — Entity độc lập với tầng trên**: Các class trong `com.aquasuite.ims.entity..` không được phụ thuộc vào `controller..`, `service..`, hoặc `repository..`.
3. **Rule 3 — Repository không phụ thuộc Service/Controller**: Các class trong `com.aquasuite.ims.repository..` (ngoại trừ subpackage `..store..`) không được phụ thuộc vào `controller..` hoặc `service..`.
4. **Rule 4 — DTO độc lập với Controller và Repository**: Các class trong `com.aquasuite.ims.dto..` không được phụ thuộc vào `controller..` hoặc `repository..`.
5. **Rule 5 — Enum hoàn toàn độc lập**: Các class trong `com.aquasuite.ims.enums..` không được phụ thuộc vào `controller..`, `service..`, `repository..`, hoặc `entity..`.
6. **Rule 6 — Cấm phụ thuộc package legacy**: Không một class nào được phụ thuộc vào `com.aquasuite.ims.module..` hoặc `com.aquasuite.ims.share..`.
7. **Rule 7 — Cấm liên kết JPA ORM chéo domain**: Các `@Entity` trong `com.aquasuite.ims.entity.<domain_a>` tuyệt đối không sử dụng `@ManyToOne`, `@OneToMany`, `@ManyToMany`, hoặc `@OneToOne` trỏ trực tiếp sang `@Entity` thuộc `com.aquasuite.ims.entity.<domain_b>`.
   - Quan hệ chéo domain trong Java model chỉ lưu bằng scalar ID (`UUID`, `Long`, `String`).
   - Việc cấm JPA ORM relationship chéo domain **không** cấm Foreign Key ở mức cơ sở dữ liệu PostgreSQL; ràng buộc khóa ngoại vật lý vẫn được thiết kế trong Flyway migration để đảm bảo toàn vẹn dữ liệu.

### DTO and Entity Boundary

- Không expose JPA Entity trực tiếp ra response của Controller; luôn chuyển đổi sang DTO trong `com.aquasuite.ims.dto.<domain>`.
- Mọi phản hồi REST được đóng gói trong `com.aquasuite.ims.common.ApiResponse<T>` (và `PageResponse<T>` cho danh sách phân trang).

### Mapper Convention

- Mapper nằm trong `com.aquasuite.ims.mapper.<domain>`, sử dụng MapStruct (`componentModel = "spring"`).
- Service inject mapper interface qua constructor; không gọi `Mappers.getMapper` trong production code.
- Generated mapper implementations thuộc `target/` (build output), không được Git track. Version MapStruct được quản lý trong `pom.xml`.
- Ưu tiên `ReportingPolicy.ERROR` để phát hiện target field chưa được map tại compile time.
- Mapper chỉ thực hiện structural transformation; không gọi repository, service, mở transaction, kiểm tra phân quyền hoặc chứa business decision.

---

## Domain and Feature Mapping

Hệ thống hiện tổ chức mã nguồn theo các domain nghiệp vụ sau:

| Domain Package | Requirement Scope | Owned Data & Responsibilities | Implementation State |
|---|---|---|---|
| `iam` | Account & Access Control (FE-01) | Tài khoản nhân viên/khách hàng (`User`), `Role`, `Permission`, đăng nhập/refresh JWT, đăng ký OTP email, quản lý tài khoản & mật khẩu. | Active (controller, service, repository, entity, dto, mapper, event, exception, validation, integration) |
| `audit` | Audit Trail & Activity History (FE-02) | Nhật ký thao tác nhạy cảm (`AuditLog`), lắng nghe sự kiện audit từ các domain khác. | Active (controller, service, repository, entity, dto, mapper, listener) |
| `catalog` | Product, Category, Brand, SKU Variants & Combos (FE-03) | SPU (`Product`), `ProductVariant` (SKU), `Category`, `Brand`, `BundleConfiguration` (Combo), import/export Excel. | Active (controller, service, repository, entity, dto, mapper, event, exception) |
| `crm` | Customer Profile, Addresses & Credit Profiles (FE-10) | Hồ sơ khách hàng (`Customer`), sổ địa chỉ giao hàng, yêu cầu hạn mức tín dụng (`CustomerCreditProfileRequest`). | Active (controller, service, repository, entity, dto, mapper, event, exception, integration) |
| `sales` | Online Shopping, Quotations, POS/Online Orders & Reservations (FE-05, FE-06) | Giỏ hàng (`CartItem`), Báo giá (`Quotation`, milestones, combos), Đơn hàng (`SalesOrder`), Hóa đơn (`SalesInvoice`), yêu cầu sửa/hủy đơn (UC-26), giữ hàng cọc (UC-29/UC-36), thanh toán PayOS online. | Active (controller, service, repository, entity, dto, mapper, event, listener, exception, validation, integration) |
| `inventory` | Inventory & Stock Reservations (FE-07) | Tồn kho SKU (`physicalQty`, `reservedQty`, ngưỡng an toàn), thẻ kho, giữ/giải phóng/xuất tồn kho, cảnh báo tồn thấp. | Active (controller, service, repository, entity, dto, event, listener, exception) |
| `purchasing` | Purchasing, Suppliers & Goods Receipt (FE-07) | Nhà cung cấp (`Supplier`), Đơn nhập hàng (`PurchaseOrder`), Phiếu nhập kho (`GoodsReceipt`), quy trình thanh toán PO. | Active (controller, service, repository, entity, dto, exception) |
| `fulfillment` | Stock Outbound & Multi-Phase Delivery (FE-08) | Phiếu xuất kho (`IssueNote`), Đợt giao hàng (`Delivery`), phân công shipper, ảnh giao hàng, đối chiếu COD. | Active (controller, service, repository, entity, dto, event, exception, integration) |
| `finance` | Payments, Receivables, COD & Verification (FE-14) | Phiếu thu/thanh toán, đối soát chuyển khoản (UC-70), phân bổ thanh toán vào hóa đơn, công nợ khách hàng (UC-24), thu hộ COD (UC-30), hoàn tiền. | Active (controller, service, repository, entity, dto, mapper, event, listener, exception, integration) |
| `servicedesk` | Warranty Policies, Records & Tickets (FE-09) | Chính sách bảo hành (`WarrantyPolicy`), Sổ bảo hành điện tử (`WarrantyRecord`), Phiếu yêu cầu bảo hành (`WarrantyTicket`). *(Lưu ý: `technical_jobs` đã được gỡ bỏ ở migration V54 và role `TECHNICAL_STAFF` gỡ bỏ ở V53.)* | Active (controller, service, repository, entity, dto, mapper, event, exception, integration) |
| `dashboard` | Operational Dashboard & Reports (FE-11, FE-12) | Tổng hợp số liệu tổng quan kinh doanh (chỉ đọc). | Active (controller, service, repository, dto) |
| `aiadvisor` | AI Product Consultation (FE-04) | Hiện mới có lớp `entity.aiadvisor`; chưa triển khai controller/service/repository. | Entity only |

---

## Inter-Domain Communication

### Synchronous Communication

Giao tiếp đồng bộ giữa các domain được thực hiện thông qua các Service interface trong `com.aquasuite.ims.service.<domain>` (hoặc adapter trong `com.aquasuite.ims.integration.<domain>`), trao đổi dữ liệu qua DTO/scalar ID và tránh tạo phụ thuộc vòng tròn giữa các service.

### Decoupled Communication via Domain Events

Các tác vụ hệ quả (audit logging, gửi email thông báo, cập nhật trạng thái đơn sau thanh toán/giao hàng, phân bổ hóa đơn, giữ hàng tự động sau xác minh cọc, cảnh báo tồn kho thấp) được tách rời qua Spring Application Events:

- **Events**: Đặt tại `com.aquasuite.ims.event.<domain>` (ưu tiên Java `record`), ví dụ:
  - `fulfillment.DeliveryCompleted` -> `listener.sales.OrderCompletionListener`
  - `sales.OrderPaymentRecorded` -> `listener.sales.DepositReservationPaymentListener`
  - `sales.ElectronicInvoiceLinkedEvent` -> `listener.finance.ElectronicInvoiceAllocationListener`
  - `sales.OrderModificationResultEmailRequestedEvent` -> `listener.sales.OrderModificationResultEmailListener`
  - `inventory.LowStockAlertEvent` -> `listener.inventory.LowStockAlertListener`
  - `catalog.VariantsBulkImportedEvent` -> `listener.inventory.InventoryImportEventListener`
  - Các sự kiện audit (`iam.*`, `catalog.*`, `crm.*`, `finance.*`, `inventory.*`, `sales.*`, `servicedesk.*`) -> `listener.audit.*`

> [!WARNING]
> Cần phân biệt rõ giữa **chế độ thực thi luồng** và **giai đoạn kích hoạt transaction**:
> 1. **Chế độ thực thi luồng**: Mặc định trong Spring Framework, Application Events chạy **đồng bộ trên cùng thread của Publisher**. Chạy bất đồng bộ đa luồng yêu cầu `@Async` cùng cấu hình `AsyncConfig`.
> 2. **Giai đoạn Transaction**: `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` chỉ bảo đảm listener chạy sau khi transaction nguồn commit thành công; nó **không** biến event thành durable message queue. Khi listener cần ghi database, phải mở transaction mới (`@Transactional(propagation = Propagation.REQUIRES_NEW)`) và đảm bảo tính idempotent.

---

## Coding Guardrails and Invariants

1. **Guardrail 1 — Tuân thủ 7 luật ArchUnit (`ThreeLayerArchitectureTest`)**: Giữ đúng chiều phụ thuộc 3 tầng (`controller -> service -> repository -> entity`), không tạo ORM relationship chéo domain, không dùng package legacy `module..` hoặc `share..`.
2. **Guardrail 2 — Transaction Boundaries & Event Handling**: Khi listener ghi dữ liệu sau `AFTER_COMMIT`, luôn mở transaction mới (`Propagation.REQUIRES_NEW`) và bắt lỗi vận hành hợp lý để không ảnh hưởng luồng chính.
3. **Guardrail 3 — Idempotency & Concurrency**: Các luồng thanh toán, nhập kho, phân bổ công nợ và giữ hàng phải kiểm tra idempotency key / khóa lạc quan (`@Version`) hoặc khóa bi quan phù hợp.
4. **Guardrail 4 — Audit Trail Invariant**: Các thao tác nhạy cảm (đổi giá/biến thể, chỉnh ngưỡng tồn kho, duyệt hạn mức tín dụng, sửa/hủy đơn, công nợ, tài khoản IAM, bảo hành) phải phát sự kiện audit để `listener.audit.*` ghi nhận đầy đủ `beforeValue`/`afterValue`.
