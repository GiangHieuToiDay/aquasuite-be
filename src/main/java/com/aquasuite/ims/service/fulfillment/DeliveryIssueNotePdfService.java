package com.aquasuite.ims.service.fulfillment;

import java.util.UUID;

public interface DeliveryIssueNotePdfService {
    byte[] generate(UUID id);
}
