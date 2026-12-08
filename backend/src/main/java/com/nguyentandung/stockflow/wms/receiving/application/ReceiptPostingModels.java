package com.nguyentandung.stockflow.wms.receiving.application;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class ReceiptPostingModels {
    private ReceiptPostingModels() {}

    public record Request(long version, UUID operationId) {
        private static final String SPACE = "[ \\t\\r\\n]*";
        private static final Pattern BODY = Pattern.compile(SPACE + "\\{" + SPACE + "\"version\"" + SPACE
                + ":" + SPACE + "(0|[1-9][0-9]{0,18})" + SPACE + "\\}" + SPACE);
        private static final Pattern UUID_TEXT = Pattern.compile(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

        public static Request parse(List<String> keys, String body) {
            var match = BODY.matcher(body);
            if (!match.matches()) {
                throw badRequest();
            }
            try {
                return new Request(Long.parseLong(match.group(1)), parseOperationKey(keys));
            } catch (NumberFormatException error) {
                throw badRequest();
            }
        }

        public static UUID parseOperationKey(List<String> keys) {
            if (keys == null || keys.size() != 1 || !UUID_TEXT.matcher(keys.getFirst()).matches()) {
                throw badRequest();
            }
            UUID operation = UUID.fromString(keys.getFirst());
            if (operation.equals(new UUID(0, 0))) {
                throw badRequest();
            }
            return operation;
        }

        private static ResponseStatusException badRequest() {
            return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid posting version or operation UUID");
        }
    }

    public record MovementRef(long receiptLineId, long movementId) {}
    public record Quantity(long purchaseOrderLineId, BigDecimal orderedBaseQuantity,
                           BigDecimal receivedBaseQuantity, BigDecimal outstandingBaseQuantity) {}

    public record Fulfillment(DocumentStatus status, long version, String classification, List<Quantity> lines) {}
    public record Original(List<MovementRef> movements, Fulfillment fulfillment) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PostedLine(long receiptLineId, long purchaseOrderLineId, long movementId, long baseUnitId,
                             BigDecimal postedBaseQuantity, BigDecimal baseUnitCost, BigDecimal appliedValueDelta) {
        @Override
        public String toString() { return "PostedReceiptLine[id=" + receiptLineId + "]"; }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Result(long receiptId, long purchaseOrderId, DocumentStatus receiptStatus, long receiptVersion,
                         UUID operationId, Instant postedAt, List<PostedLine> lines, Fulfillment purchaseOrder,
                         String currency) {
        @Override
        public String toString() { return "PostedGoodsReceipt[id=" + receiptId + "]"; }
    }
}
