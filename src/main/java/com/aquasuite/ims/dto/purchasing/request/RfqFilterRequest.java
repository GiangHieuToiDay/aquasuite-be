package com.aquasuite.ims.dto.purchasing.request;

import com.aquasuite.ims.enums.purchasing.RfqStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RfqFilterRequest {
    private String search;
    private UUID supplierId;
    private RfqStatus status;
    @Builder.Default
    private int page = 0;
    @Builder.Default
    private int size = 20;
}
