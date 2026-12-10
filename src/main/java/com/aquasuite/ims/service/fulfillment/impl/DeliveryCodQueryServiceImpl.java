package com.aquasuite.ims.service.fulfillment.impl;

import com.aquasuite.ims.service.fulfillment.DeliveryCodQueryService;

import com.aquasuite.ims.dto.fulfillment.response.DeliveryCodSnapshot;
import com.aquasuite.ims.dto.fulfillment.response.OrderDeliverySnapshot;
import com.aquasuite.ims.entity.fulfillment.Delivery;
import com.aquasuite.ims.repository.fulfillment.DeliveryRepository;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeliveryCodQueryServiceImpl implements DeliveryCodQueryService {
    private final DeliveryRepository deliveries;
    private final EntityManager entityManager;

    /**
     * Đọc dữ liệu đợt giao để đối chiếu khoản thu.
     *
     * @param id mã định danh đợt giao
     * @return dữ liệu đợt giao nếu tìm thấy
     */
    @Transactional(readOnly = true)
    @Override
    public Optional<DeliveryCodSnapshot> find(UUID id) {
        return deliveries.findById(id).map(this::snapshot);
    }

    /**
     * Đọc lại đợt giao dưới khóa. Bên gọi giữ khóa đơn trước và duy trì khóa đợt trong cùng giao dịch.
     *
     * @param id mã định danh đợt giao
     * @return dữ liệu đợt giao đã khóa nếu tìm thấy
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public Optional<DeliveryCodSnapshot> lock(UUID id) {
        return deliveries.lockById(id).map(d -> {
            // A prior find() may have cached the entity before the order lock was acquired.
            entityManager.refresh(d, LockModeType.PESSIMISTIC_WRITE);
            return snapshot(d);
        });
    }

    /**
     * Đọc trạng thái các đợt giao của một đơn.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách thông tin đợt giao
     */
    @Transactional(readOnly = true)
    @Override
    public java.util.List<OrderDeliverySnapshot> findByOrderId(UUID orderId) {
        return deliveries.findByOrderIdOrderByCreatedAtAsc(orderId).stream().map(this::orderSnapshot).toList();
    }

    /**
     * Khóa và đọc các đợt của đơn khi kiểm tra điều kiện sửa hoặc hủy.
     *
     * @param orderId mã định danh đơn hàng
     * @return danh sách thông tin đợt giao đã khóa
     */
    @Transactional(propagation = Propagation.MANDATORY)
    @Override
    public java.util.List<OrderDeliverySnapshot> lockByOrderId(UUID orderId) {
        return deliveries.lockByOrderId(orderId).stream().map(this::orderSnapshot).toList();
    }

    private DeliveryCodSnapshot snapshot(Delivery d) {
        return new DeliveryCodSnapshot(d.getDeliveryId(), d.getOrderId(), d.getShipperId(),
                d.getDeliveryCode(), d.getDeliveryStatus(), Boolean.TRUE.equals(d.getCodRequired()), d.getCodAmount());
    }

    private OrderDeliverySnapshot orderSnapshot(Delivery d) {
        return new OrderDeliverySnapshot(d.getDeliveryId(), d.getOrderId(), d.getSalesInvoiceId(), d.getDeliveryStatus());
    }
}
