package com.aquasuite.ims.service.fulfillment;

import com.aquasuite.ims.dto.fulfillment.request.DeliveryRequests;
import com.aquasuite.ims.dto.fulfillment.response.DeliveryView;
import com.aquasuite.ims.integration.fulfillment.DeliveryPhotoStorage;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

public interface DeliveryService {
    Page<DeliveryView.Summary> search(String status, UUID shipperId, UUID orderId, String deliveryCode,
            LocalDate from, LocalDate to, Pageable pageable);

    Page<DeliveryView.Summary> mine(String status, LocalDate from, LocalDate to, Pageable pageable);

    Page<DeliveryView.Summary> byOrder(UUID orderId, Pageable pageable);

    DeliveryView.Detail detail(UUID id);

    List<DeliveryView.Summary> assign(DeliveryRequests.Assign request);

    DeliveryView.Summary unassign(UUID id);

    DeliveryView.Summary start(UUID id);

    DeliveryView.Summary reschedule(UUID id, DeliveryRequests.Reschedule request);

    DeliveryView.Summary fail(UUID id, DeliveryRequests.Fail request);

    DeliveryView.Summary complete(UUID id, List<MultipartFile> photos);

    DeliveryPhotoStorage.Content readPhoto(UUID id, UUID photoId);

    List<DeliveryView.CustomerTracking> myCustomerDeliveries();

    DeliveryPhotoStorage.Content readCustomerPhoto(UUID id, UUID photoId);
}
