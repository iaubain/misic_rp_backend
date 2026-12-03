package rw.misic.parkingmanager.payment.service.common;

import rw.misic.parkingmanager.payment.models.common.PaymentMethodDto;
import rw.misic.parkingmanager.payment.models.database.parking_manager.PaymentMethod;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface PaymentMethodService extends CrudService<PaymentMethod, String, PaymentMethodDto> {
}
