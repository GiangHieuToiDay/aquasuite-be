# Tạo đơn mua từ danh sách cần nhập

Đường dẫn gốc `/api/v1/purchasing/purchase-orders`. Các ví dụ dùng UUID minh họa. Đọc kết quả từ `ApiResponse.data`. SHOP_OWNER, ACCOUNTANT và SALES_STAFF có thể xem đề xuất và tạo nháp. Chỉ SHOP_OWNER và ACCOUNTANT được xác nhận.

## 1. Chọn hàng và xem trước

Gọi `GET /replenishment-candidates?stockCondition=LOW_STOCK` không truyền supplierId để lấy cả SKU chưa liên kết. Khi suggestedQty bằng 0, để người dùng nhập số lượng nếu vẫn muốn mua. Hàng đang về chỉ gồm phần chưa nhận của PO đã xác nhận hoặc nhận một phần.

Gửi `POST /restock-preview` sau khi chọn từ 1 đến 500 SKU khác nhau.

```json
{"items":[{"variantId":"10000000-0000-4000-8000-000000000001","quantity":12}]}
```

Dữ liệu trả về gồm `groups[]` (supplierId, supplierName, items) và `unassignedItems[]`. Mỗi dòng có `quantity` đã chọn và đối tượng `sku` chứa variantId, productId, sku, suggestedQty, incomingQty, lastSupplyPrice và supplierOptions. priceSource của từng lựa chọn là PURCHASE_ORDER khi có giá mua theo đúng NCC và biến thể trên PO đã xác nhận còn hiệu lực, hoặc SUPPLIER nếu có giá NCC và sản phẩm chỉ có một biến thể. Chủ cửa hàng và kế toán có thể chủ động chọn referenceCost khi thiếu đơn giá. Khi đổi NCC dùng giá của lựa chọn mới, để trống nếu thiếu.

Nếu còn dòng chưa phân bổ, FE hiển thị số SKU được mua và số SKU để lại. Chỉ gửi các nhóm đã phân bổ sau khi người dùng xác nhận. Preview không lưu trạng thái.

## 2. Tạo các PO nháp

Gửi `POST /batch` với header `Idempotency-Key` là UUID mới cho mỗi lần đặt mua. Khi mất kết nối, gửi lại cùng khóa và nội dung, giữ nguyên thứ tự nhóm và dòng.

```json
{
  "groups": [
    {"supplierId":"20000000-0000-4000-8000-000000000001","items":[
      {"variantId":"10000000-0000-4000-8000-000000000001","quantity":12,"unitCost":15000}
    ]},
    {"supplierId":"20000000-0000-4000-8000-000000000002","items":[
      {"variantId":"10000000-0000-4000-8000-000000000002","quantity":4}
    ]}
  ]
}
```

Mỗi nhóm dùng một NCC riêng, có thể thêm expectedDate và note. Kho mặc định WH_MAIN. Tổng tối đa 500 SKU, không chia cùng một SKU cho hai nhóm. Giá có thể trống ở nháp. Trả HTTP 201 với mảng chi tiết PO. Nếu một nhóm lỗi, toàn bộ giao dịch bị hủy.

PO_023 báo nhóm không hợp lệ. PO_024 (409) báo cùng người dùng đã dùng khóa cho nội dung khác. Gửi lại đúng yêu cầu trả tình trạng hiện tại của các PO cũ. Cơ chế chống trùng phụ thuộc việc giữ bản ghi PO_BATCH trong audit_logs. Không xóa bản ghi khi vẫn cần xử lý gửi lại.

## 3. Xác nhận từng đơn

Kiểm tra `items[].linkedToSupplier` khi xem chi tiết PO. Với dòng chưa liên kết, hiển thị cảnh báo và chỉ gửi productId sau khi người dùng đồng ý. Áp dụng cả đơn tạo trực tiếp.

`POST /{id}/confirm`

```json
{"approvedProductIds":["30000000-0000-4000-8000-000000000001"]}
```

Nếu mọi dòng đã liên kết thì có thể bỏ body. PO_025 (409) yêu cầu kiểm tra lại liên kết và xin đồng ý. PO cần có giá để xác nhận. Chỉ xác nhận phiếu nhận hàng mới tăng tồn thực tế.
