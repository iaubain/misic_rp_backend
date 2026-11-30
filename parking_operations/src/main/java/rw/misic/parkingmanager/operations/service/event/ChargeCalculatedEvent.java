package rw.misic.parkingmanager.operations.service.event;

import java.math.BigDecimal;

public record ChargeCalculatedEvent(String parkingLogId, int unitsSpent, BigDecimal charges) {
}
