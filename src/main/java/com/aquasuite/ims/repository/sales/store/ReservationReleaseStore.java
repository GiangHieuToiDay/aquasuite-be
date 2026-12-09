package com.aquasuite.ims.repository.sales.store;

import com.aquasuite.ims.dto.sales.response.ReservationManagementView.ReleaseResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ReservationReleaseStore {
    private static final String PREFIX = "UC36_RELEASE:";
    private final ReservationJpaRepository reservations;
    private final ObjectMapper json;

    public Optional<ReleaseResult> find(UUID decisionId) {
        return reservations.operation(decisionId).map(payload -> {
            if (!payload.startsWith(PREFIX)) {
                throw new IllegalStateException("Reservation operation ID belongs to another operation");
            }
            return decode(payload.substring(PREFIX.length()));
        });
    }

    public void save(ReleaseResult result) {
        try {
            reservations.recordRelease(result.decisionId(), result.orderId(), result.executedBy(),
                    result.executedAt(), PREFIX + json.writeValueAsString(result));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize reservation release result", e);
        }
    }

    private ReleaseResult decode(String value) {
        try { return json.readValue(value, ReleaseResult.class); }
        catch (JsonProcessingException e) { throw new IllegalStateException("Invalid reservation release result", e); }
    }
}
