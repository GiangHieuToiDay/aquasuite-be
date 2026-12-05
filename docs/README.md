# AquaSuite Backend Documentation Index

> Migration baseline: disposable development history was squashed into `V1__create_aquasuite_baseline.sql` (2026-10-27), followed by forward-only migrations (`V2`–`V55`). It is for new, empty PostgreSQL databases only. See the [current Flyway runbook](migrations/flyway.md).

## Purpose and Document Hierarchy

Tài liệu này là bản đồ chỉ mục cho toàn bộ hệ thống tài liệu phát triển backend của dự án AquaSuite. Để giải quyết các mâu thuẫn thông tin có thể phát sinh trong quá trình phát triển, thứ tự ưu tiên nguồn sự thật (Source of Truth) được quy định như sau:

1. **Mã nguồn đang hoạt động (Running Code)**: Là bằng chứng xác thực nhất về hiện trạng hệ thống (phiên bản runtime, cấu trúc package hiện tại, các exception handler và response format đang vận hành).
2. **Feature Spec và Hợp đồng đã phê duyệt (Approved Specs & Contracts)**: Là mục tiêu nghiệp vụ và tiêu chuẩn kỹ thuật có thẩm quyền cho tính năng đang được triển khai.
3. **Tài liệu Kiến trúc tổng thể (Architecture Documentation)**: Xác lập các quy tắc bất biến, ranh giới module, và định hướng kiến trúc mục tiêu lâu dài.

---

## Documentation Directory Map

Hệ thống tài liệu backend bao gồm các tài liệu chuyên đề sau:

### 1. Architecture and Design
- [`architecture/Architecture-Aquasuite.md`](architecture/Architecture-Aquasuite.md):
  - Kiến trúc 3 tầng phân nhóm theo miền nghiệp vụ (3-Layer Architecture with Domain Subpackages) dưới base package duy nhất `com.aquasuite.ims`.
  - Quy tắc ranh giới tầng và cấm liên kết JPA ORM chéo domain, kiểm định tự động qua `ThreeLayerArchitectureTest` (ArchUnit).
  - Bản đồ các domain hiện có (`iam`, `audit`, `catalog`, `crm`, `sales`, `inventory`, `purchasing`, `fulfillment`, `finance`, `servicedesk`, `dashboard`, `aiadvisor`).
  - Luồng giao tiếp đồng bộ qua Service/Integration và bất đồng bộ tách rời qua Spring Application Events (`event/<domain>` & `listener/<domain>`).
- [`architecture/module-contracts.md`](architecture/module-contracts.md):
  - Quy ước giao tiếp đồng bộ qua Service interface (`com.aquasuite.ims.service.<domain>`) và Domain Events (`com.aquasuite.ims.event.<domain>`).
  - Các trường bắt buộc khi đặc tả hợp đồng liên domain.
  - Hướng dẫn hiện thực `@TransactionalEventListener` trong `com.aquasuite.ims.listener.<domain>` với `Propagation.REQUIRES_NEW` và tính idempotent.
  - Danh sách các luồng event đang hoạt động trong codebase.

### 2. Contracts and Conventions
- [Customer email/password login](contracts/customer-login.md): Use existing email/password login; redundant customer-login removed; registration OTP via email. [Design](specifications/WORK-016-customer-phone-login.md).
- [`contracts/api-conventions.md`](contracts/api-conventions.md):
  - Quy ước cấu trúc phản hồi HTTP chuẩn hóa qua `ApiResponse<T>` và `FieldErrorDetail`.
  - Cơ chế bắt lỗi tập trung trong `GlobalExceptionHandler` (`AppException`, validation, access denied, DB integrity).
  - Danh mục mã lỗi hệ thống chuẩn `CommonErrorCode` (`SYS_001` đến `SYS_005`, `AUTH_001`, `AUTH_002`, `DB_001`).
  - Quy chuẩn đặt tên URI và phương thức HTTP cho các Feature Spec tương lai.

### 3. Specifications and Templates
- [`specifications/FEATURE-UC26-ORDER-MODIFICATION-CANCELLATION.md`](specifications/FEATURE-UC26-ORDER-MODIFICATION-CANCELLATION.md): UC-26 review/execution flow plus approved customer request API for owned pre-dispatch `PROCESSING` and `PENDING_CONFIRMATION` orders.
- [`specifications/FEATURE-UC24-CUSTOMER-SELF-SERVICE-DEBT.md`](specifications/FEATURE-UC24-CUSTOMER-SELF-SERVICE-DEBT.md): phạm vi đã duyệt cho API khách hàng xem công nợ của chính mình; chỉ trả tổng quan và dư nợ đơn/hóa đơn qua DTO riêng.
- [WORK-020: tự giữ sau xác minh cọc](specifications/WORK-020-auto-deposit-reservations.md): luồng UC29 theo quyết định người dùng 07/11/2026; dùng API xác minh UC70 hiện có, hàng đợi phân bổ bền vững và trạng thái cọc/giữ riêng.
- [`specifications/WORK-019-uc70-pending-payment-verifications.md`](specifications/WORK-019-uc70-pending-payment-verifications.md): Dự thảo thiết kế BE UC-70 xác minh chuyển khoản đang chờ; các quyết định về quyền và contract còn mở, Design Review PENDING.
- [UC29 cơ bản trên đơn có sẵn](contracts/uc29-basic.md): chọn phần hàng, kiểm tra khoản thu VERIFIED và giữ PostgreSQL; có giới hạn đối chiếu tồn giữ legacy. Phạm vi mới tại UC29 mục 13, không thay bản demo thành production bằng cách bỏ profile.
- [`specifications/UC-29-project-deposit-reservation.md`](specifications/UC-29-project-deposit-reservation.md) và [`specifications/UC-36-stock-reservation-management.md`](specifications/UC-36-stock-reservation-management.md):
  - Spec nghiệp vụ nháp cho cọc 20% khi khách yêu cầu giữ hàng và quản lý reservation; có tham chiếu chéo tới các UC tiền, hủy/giảm và xuất/giao hiện có.
  - Phần service/quy tắc dùng chung đặt trong UC chủ trì và được tham chiếu hai chiều giữa UC-29 và UC-36, gồm đánh giá code tái sử dụng và quyết định còn mở. Status DRAFT, Design Review PENDING; chưa phải contract/schema được duyệt.
  - [Bản thử UC-29 và hướng dẫn API](contracts/uc29-demo.md): profile `uc29-demo`, tạo/tái sử dụng đơn, chọn dòng giữ và cọc 20%; adapter mô phỏng trong module sở hữu, không ghi tiền/tồn thật và chưa phải implementation production.
- [`specifications/UC-13-product-combos.md`](specifications/UC-13-product-combos.md):
  - Đặc tả mục tiêu UC-13: combo SKU cố định, endpoint/DTO, publication, giá/tồn, thành phần và kiểm chứng.
  - Thay thế spec/code guide SCRUM14 cũ; Design Review PENDING, không chứng nhận implementation hiện tại.
- [`templates/feature-spec.md`](templates/feature-spec.md):
  - Mẫu đặc tả gọn dành cho work item Risk L.
  - Chỉ yêu cầu các phần contract, dữ liệu, concurrency và failure safety thực sự áp dụng.
  - Risk S/M sử dụng trực tiếp Delivery Brief thay vì tạo thêm Feature Spec.

### 4. Guides

- [`guides/WORK-018-sales-payment-overview.md`](guides/WORK-018-sales-payment-overview.md): Tổng quan luồng đơn hàng, thanh toán và công nợ; gồm sơ đồ, ví dụ và API BE hiện tại. Tài liệu phân biệt phần đã viết với UC-63/UC-70 còn dự kiến.

### 5. Development Workflow
- [`workflow/feature-delivery.md`](workflow/feature-delivery.md):
  - AquaSuite Lean Workflow phân loại công việc theo Risk S/M/L.
  - Mỗi work item dùng một Delivery Brief làm nguồn trạng thái duy nhất; Risk L bổ sung Feature Spec và một Design Review.
  - Một review gate hợp nhất verification, code review và final gate; không khóa kế hoạch theo file hoặc SHA-256.
  - Quy tắc an toàn Git: Nghiêm cấm Agent tự ý commit, push, reset hoặc clean mã nguồn.

### 6. Migrations
- [`migrations/spring-boot-3.5.md`](migrations/spring-boot-3.5.md):
  - Ghi nhận chi tiết đợt di chuyển baseline công nghệ từ Spring Boot 4.1.1 sang Spring Boot 3.5.16 (`FEATURE-004`).
  - Danh mục dependency được BOM quản lý, các điều chỉnh tương thích và kết quả kiểm chứng baseline.

---

## Reading Order for Developers and Agents

Khi tiếp cận dự án để nghiên cứu hoặc triển khai công việc mới, hãy đọc theo trình tự:
1. Đọc [`../AGENTS.md`](../AGENTS.md) tại thư mục gốc để nắm các chỉ thị an toàn và nguyên tắc cốt lõi.
2. Đọc [`architecture/Architecture-Aquasuite.md`](architecture/Architecture-Aquasuite.md) để nắm rõ ranh giới module và trạng thái hệ thống.
3. Đọc [`contracts/api-conventions.md`](contracts/api-conventions.md) và [`architecture/module-contracts.md`](architecture/module-contracts.md) trước khi thiết kế bất kỳ API hoặc Event nào.
4. Đọc [`workflow/feature-delivery.md`](workflow/feature-delivery.md) để phân loại rủi ro và áp dụng đúng mức kiểm soát trước khi lập trình.

- [Counter customer and account linking](specifications/CUSTOMER-PHONE-LINK.md): phone-based customer creation at POS and later account linking; V27 migration and accepted ownership policy.
