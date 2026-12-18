package com.aquasuite.ims.exception.sales;

import com.aquasuite.ims.exception.BaseErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

@Getter
@RequiredArgsConstructor
public enum OrderModificationErrorCode implements BaseErrorCode {
    REQUEST_NOT_FOUND("ORDER_MOD_001", "Order modification request was not found.", HttpStatus.NOT_FOUND),
    INVALID_REQUEST_STATE("ORDER_MOD_002", "Order modification request is not in a reviewable state.", HttpStatus.CONFLICT),
    ORDER_NOT_ELIGIBLE("ORDER_MOD_003", "Only pre-dispatch Pending Confirmation or Processing orders can be reviewed for modification or cancellation.", HttpStatus.CONFLICT),
    OWNER_APPROVAL_REQUIRED("ORDER_MOD_004", "This request requires Shop Owner approval.", HttpStatus.FORBIDDEN),
    ADDRESS_REQUIRED("ORDER_MOD_005", "A new delivery address is required for an address-change request.", HttpStatus.BAD_REQUEST),
    RESULT_INVOICE_NOT_FOUND("ORDER_MOD_006", "The tax result invoice was not found.", HttpStatus.NOT_FOUND),
    RESULT_INVOICE_MISMATCH("ORDER_MOD_007", "The tax result invoice does not belong to the original or replacement order.", HttpStatus.CONFLICT),
    APPROVED_SNAPSHOT_MISSING("ORDER_MOD_017", "Yêu cầu cũ chưa lưu giá đã duyệt; cần kiểm tra lại trước khi hoàn tất.", HttpStatus.CONFLICT),
    REFUND_NOT_VERIFIED("ORDER_MOD_016", "Customer refund has not been verified.", HttpStatus.CONFLICT),
    REFUND_NOT_FOUND("ORDER_MOD_008", "The pending customer refund was not found.", HttpStatus.CONFLICT),
    REPLACEMENT_SKU_NOT_FOUND("ORDER_MOD_009", "The requested replacement SKU was not found.", HttpStatus.NOT_FOUND),
    DRAFT_INVOICE_REQUIRED("ORDER_MOD_010", "A store-only item change requires only Draft store invoices.", HttpStatus.CONFLICT),
    INVALID_ITEM_CHANGE("ORDER_MOD_011", "The requested item change no longer matches the current order lines.", HttpStatus.CONFLICT),
    DUPLICATE_ACTIVE_REQUEST("ORDER_MOD_012", "An active modification request already exists for this order.", HttpStatus.CONFLICT),
    ITEMS_REQUIRED_FOR_ITEM_CHANGE("ORDER_MOD_013", "Items are required for an item-change request.", HttpStatus.BAD_REQUEST),
    INVALID_REQUESTED_ITEM("ORDER_MOD_014", "One or more requested item changes are invalid.", HttpStatus.BAD_REQUEST),
    PENDING_CONFIRMATION_ITEM_CHANGE_NOT_SUPPORTED("ORDER_MOD_015",
            "Item changes before order confirmation are available only for unpaid cash orders with no Verified payments.", HttpStatus.CONFLICT);

    private final String code;
    private final String message;
    private final HttpStatusCode status;
}
