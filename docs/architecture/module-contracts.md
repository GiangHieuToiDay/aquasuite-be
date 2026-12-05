# Domain Contracts and Integration Conventions

## Purpose and Scope

Tài liệu này quy định các tiêu chuẩn kỹ thuật khi thiết kế và hiện thực hóa giao tiếp giữa các domain nghiệp vụ trong kiến trúc 3 tầng phân nhóm theo domain của AquaSuite (`com.aquasuite.ims.<layer>.<domain>`). Giao tiếp giữa các domain bao gồm hai hình thức chính: **Synchronous Service Call** (gọi qua Service interface / Integration adapter) và **Domain Events** (giao tiếp tách rời qua Spring Application Events hướng tới tính nhất quán sau cùng - eventual consistency).

---

## Synchronous Contract Specification

### Service Interface & Integration Design Rules

1. **Vị trí và Đóng gói**:
   - Service interface đặt tại `com.aquasuite.ims.service.<domain>` và implementation đặt tại `com.aquasuite.ims.service.<domain>.impl`.
   - Các adapter tích hợp dịch vụ ngoài hoặc đóng gói tương tác chuyên biệt đặt tại `com.aquasuite.ims.integration.<domain>`.
   - DTO dùng làm đầu vào (`Request`) hoặc kết quả trả về (`Response`) đặt tại `com.aquasuite.ims.dto.<domain>`.
   - Mã lỗi nghiệp vụ đặt tại `com.aquasuite.ims.exception.<domain>` kế thừa `com.aquasuite.ims.exception.BaseErrorCode` và ném ra qua `com.aquasuite.ims.exception.AppException`.
   - **Không dùng JPA Entity** làm kiểu trả về ra Controller và tránh truyền Entity xuyên domain khi một DTO hoặc scalar ID là đủ.
2. **Nguyên tắc Thiết kế và Ranh giới Kiến trúc**:
   - Thiết kế phương thức theo nhu cầu nghiệp vụ của Caller, tránh phơi bày chi tiết lưu trữ nội bộ.
   - Không tạo phụ thuộc vòng tròn (circular dependency) giữa hai Service thuộc hai domain khác nhau; khi cần đồng bộ hai chiều, tách một chiều sang Domain Event hoặc service điều phối riêng.
   - **Cấm liên kết JPA ORM chéo domain**: Mọi liên kết dữ liệu giữa hai `@Entity` thuộc hai domain khác nhau chỉ lưu bằng scalar ID (`UUID`, `Long`, `String`).
   - **Kiểm định Kiến trúc qua ArchUnit**: `com.aquasuite.ims.architecture.ThreeLayerArchitectureTest` kiểm tra tự động 7 luật ranh giới tầng, cấm liên kết ORM chéo domain và cấm tham chiếu tới package legacy `com.aquasuite.ims.module..` / `com.aquasuite.ims.share..`.

### Synchronous Service Template

```java
package com.aquasuite.ims.service.sample;

import com.aquasuite.ims.dto.sample.request.SampleQueryRequest;
import com.aquasuite.ims.dto.sample.response.SampleResponse;
import com.aquasuite.ims.exception.AppException;

/**
 * Service Interface mẫu cho domain Sample.
 * Được hiện thực hóa tại com.aquasuite.ims.service.sample.impl.
 */
public interface SampleService {

    /**
     * Tra cứu dữ liệu mẫu phục vụ Caller.
     *
     * @param request Thông tin truy vấn tối thiểu
     * @return DTO kết quả đã được đóng gói
     * @throws AppException khi tài nguyên không tồn tại hoặc dữ liệu không hợp lệ
     */
    SampleResponse getSampleData(SampleQueryRequest request);
}
```

### Required Fields in Synchronous Contract Documentation

Khi lập đặc tả cho một hợp đồng giao tiếp đồng bộ giữa các domain, bản đặc tả cần thể hiện rõ:

| Field Name | Description | Mandatory |
|---|---|---|
| **Contract Name** | Tên Service interface và tên phương thức | Yes |
| **Caller / Consumer** | Domain hoặc thành phần gọi hàm | Yes |
| **Callee / Provider** | Domain sở hữu và thực thi service | Yes |
| **Input Parameters** | DTO đầu vào hoặc scalar ID, ràng buộc validation | Yes |
| **Return Value** | DTO trả về, giá trị nullability | Yes |
| **Error Conditions** | Danh sách lỗi nghiệp vụ (`BaseErrorCode`), HTTP status tương ứng nếu nổi lên controller | Yes |
| **Authorization Context** | Yêu cầu về quyền (`Permission`), ngữ cảnh người dùng hiện tại (`AppUserDetails`) | Yes |
| **Transaction Behavior** | Chế độ transaction (`SUPPORTS`, `REQUIRED`, hay `readOnly = true`) | Yes |
| **Compatibility** | Tác động tương thích khi thay đổi DTO đầu vào/đầu ra | Yes |

---

## Domain Event Specification (Decoupled Communication)

### Event Design Rules

1. **Vị trí và Kiểu dữ liệu**:
   - Domain Events được khai báo dưới `com.aquasuite.ims.event.<domain>` (ưu tiên dùng Java `record`).
   - Tên event nên ở thể quá khứ (Past Tense), ví dụ: `DeliveryCompleted`, `OrderPaymentRecorded`, `SalesInvoiceIssuedEvent`, `LowStockAlertEvent`.
2. **Payload tối thiểu (Minimal Payload)**:
   - Event chỉ chứa các khóa định danh chính (`orderId`, `customerId`, `actorId`), dấu thời gian (`occurredAt`), và dữ liệu tối thiểu cần thiết cho Consumer.
   - Không đưa thông tin nhạy cảm (mật khẩu, token, secret) vào event payload.
3. **Idempotency & Deduplication**:
   - Consumer phải xử lý an toàn khi sự kiện bị phát lại (dựa trên `eventId`, idempotency key, hoặc kiểm tra trạng thái đích trước khi ghi).
4. **Phân biệt Chế độ Luồng và Giai đoạn Transaction**:
   - **Chế độ thực thi luồng**: Mặc định trong Spring Framework, Application Events chạy **đồng bộ trên cùng thread của Publisher**. Khi cần bất đồng bộ, dùng `@Async` theo cấu hình `com.aquasuite.ims.config.AsyncConfig`.
   - **Giai đoạn kích hoạt Transaction**: `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` chỉ bảo đảm listener chạy sau khi transaction nguồn commit thành công; nó **không** biến event thành durable message queue. Với luồng quan trọng (như tự giữ hàng sau xác minh cọc), cần kết hợp trạng thái bền vững trong DB để có thể đối soát hoặc chạy lại.

### Domain Event Template

```java
package com.aquasuite.ims.event.sample;

import java.time.Instant;
import java.util.UUID;

/**
 * Domain Event phát ra khi một sự kiện nghiệp vụ trong domain Sample hoàn tất.
 */
public record SampleBusinessCompletedEvent(
        UUID eventId,
        UUID aggregateId,
        String businessCode,
        Instant occurredAt
) {
    public SampleBusinessCompletedEvent(UUID aggregateId, String businessCode) {
        this(UUID.randomUUID(), aggregateId, businessCode, Instant.now());
    }
}
```

### Required Fields in Event Contract Documentation

Mỗi Domain Event khi được đặc tả cần ghi rõ:

| Field Name | Description | Mandatory |
|---|---|---|
| **Event Name** | Tên đầy đủ của Event record trong `com.aquasuite.ims.event.<domain>` | Yes |
| **Publisher** | Domain phát sự kiện | Yes |
| **Expected Consumers** | Danh sách listener trong `com.aquasuite.ims.listener.<domain>` | Yes |
| **Payload Attributes** | Danh sách các trường dữ liệu, kiểu dữ liệu và ý nghĩa | Yes |
| **Publish Timing** | Thời điểm chính xác sự kiện được bắn ra trong use case của Publisher | Yes |
| **Transaction Phase** | Giai đoạn transaction kích hoạt (mặc định: `TransactionPhase.AFTER_COMMIT`) | Yes |
| **Idempotency Key** | Khóa dùng để chống xử lý trùng lặp | Yes |
| **Retry & Replay Policy** | Chính sách thử lại hoặc đối soát khi Consumer gặp lỗi | Yes |
| **Failure Observability** | Cách thức ghi log cảnh báo hoặc lưu vết lỗi khi listener thất bại | Yes |
| **Pending Business State** | Trạng thái nghiệp vụ của thực thể trong thời gian chờ Consumer xử lý | Yes |

---

## Event Listener Implementation Guidelines

Listener đặt tại `com.aquasuite.ims.listener.<domain>`. Do `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` kích hoạt sau khi transaction nguồn đã kết thúc, thread hiện tại không còn transaction đang hoạt động. Nếu Listener cần ghi dữ liệu vào database, nó bắt buộc phải tạo transaction mới:

```java
package com.aquasuite.ims.listener.sample;

import com.aquasuite.ims.event.sample.SampleBusinessCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class SampleEventListener {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handle(SampleBusinessCompletedEvent event) {
        log.info("Receiving event {} for aggregate {}", event.eventId(), event.aggregateId());

        // 1. Kiểm tra tính Idempotent (Deduplication)
        // 2. Thực hiện cập nhật nghiệp vụ
        // 3. Bắt ngoại lệ và ghi log lỗi vận hành nếu thất bại, tránh làm ảnh hưởng luồng chính
    }
}
```

---

## Active Event Flows in Codebase

Một số luồng event chính đang chạy thực tế trong mã nguồn:

1. **Order Completion (`fulfillment` -> `sales`)**: `DeliveryCompleted` -> `OrderCompletionListener` kiểm tra điều kiện giao đủ và thanh toán đủ để tự động hoàn tất đơn hàng.
2. **Deposit Reservation on Payment (`sales` / `finance` -> `sales`)**: `OrderPaymentRecorded` -> `DepositReservationPaymentListener` kích hoạt hàng đợi phân bổ/giữ hàng cho đơn có yêu cầu cọc giữ hàng.
3. **Electronic Invoice Allocation (`sales` -> `finance`)**: `ElectronicInvoiceLinkedEvent` -> `ElectronicInvoiceAllocationListener` xử lý liên kết phân bổ thanh toán.
4. **Order Modification Notification (`sales` -> `sales`)**: `OrderModificationResultEmailRequestedEvent` -> `OrderModificationResultEmailListener` gửi email kết quả duyệt yêu cầu sửa/hủy đơn.
5. **Inventory Import & Low Stock (`catalog` / `inventory` -> `inventory`)**: `VariantsBulkImportedEvent` -> `InventoryImportEventListener`; `LowStockAlertEvent` -> `LowStockAlertListener`.
6. **Audit Trail (`iam`, `catalog`, `crm`, `finance`, `inventory`, `sales`, `servicedesk` -> `audit`)**: Các `*AuditEvent` / `*ChangedEvent` -> `com.aquasuite.ims.listener.audit.*`.
