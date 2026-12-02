package rw.misic.parkingmanager.notification.service.common;

import rw.misic.parkingmanager.notification.models.common.NotificationProviderDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationProvider;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface NotificationProviderService extends CrudService<NotificationProvider, String, NotificationProviderDto> {
}
