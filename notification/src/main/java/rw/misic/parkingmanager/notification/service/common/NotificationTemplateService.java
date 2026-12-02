package rw.misic.parkingmanager.notification.service.common;

import rw.misic.parkingmanager.notification.models.common.NotificationTemplateDto;
import rw.misic.parkingmanager.notification.models.database.parking_manager.NotificationTemplate;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface NotificationTemplateService extends CrudService<NotificationTemplate, String, NotificationTemplateDto> {
}
