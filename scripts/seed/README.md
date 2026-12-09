# Bộ Dữ Liệu Chuẩn Sản Phẩm & Nghiệp Vụ — NPP Thám Vân (Bắc Ninh)

Thư mục này chứa script SQL khởi tạo bộ dữ liệu chuẩn cuối kỳ phục vụ bảo vệ đồ án tốt nghiệp và kiểm thử toàn diện các phân hệ của **AquaSuite**:

- **File SQL**: `npp_tham_van_master_seed.sql`
- **Nguồn danh mục thực tế**: File xuất KiotViet của **NPP Thám Vân** (*Phố Mới Thanh Hoài, Phường Trí Quả, Thuận Thành, Bắc Ninh*) — **5.174 mã SKU thực tế** thuộc **69 nhóm hàng** (+ nhóm `709 - Combo`), chuẩn hóa **63 thương hiệu**, **2.111 ảnh sản phẩm thực tế**, đơn vị tính quy đổi đa cấp (`conversion_rate`) và tồn kho chuẩn tại `WH_MAIN`.
- **An toàn tài khoản (IAM)**: Bảo toàn 100% các tài khoản, phân quyền (`roles`, `permissions`, `user_roles`) và mật khẩu hiện có trong DB (`haonq`, `lanpt`, `namnv`, `hieugt`, `khachhang1`, ...), không lưu bất kỳ mật khẩu hay secret nào trong file SQL.

## Cách nạp lại bộ dữ liệu chuẩn trước buổi thuyết trình

Khi container `aquasuite-postgres` đang chạy, thực thi lệnh sau từ thư mục gốc `aquasuite-be`:

```powershell
docker cp "scripts/seed/npp_tham_van_master_seed.sql" aquasuite-postgres:/tmp/npp_tham_van_master_seed.sql
docker exec aquasuite-postgres psql -v ON_ERROR_STOP=1 -U postgres -d aquasuite -f /tmp/npp_tham_van_master_seed.sql
```

Toàn bộ script chạy trong một transaction nguyên tử (`BEGIN ... COMMIT`): nếu có bất kỳ lỗi ràng buộc nào, hệ thống tự động rollback 100%.
