package com.aquasuite.ims.dto.purchasing.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MarkRfqSentRequest {
    private String messageText;
    private Integer version;
}
