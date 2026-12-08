package com.aquasuite.ims.dto.purchasing.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SupplierQuotationExcelPreviewResponse {

    private UUID attachmentId;
    private String fileName;
    private List<SheetPreview> sheets;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SheetPreview {
        private String name;
        private List<List<String>> rows;
        private int totalRows;
        private int totalColumns;
        private boolean truncated;
    }
}
