package rw.misic.parkingmanager.integrations.service;

import rw.misic.parkingmanager.integrations.models.common.IntegrationTemplateDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.IntegrationTemplate;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface IntegrationTemplateService extends CrudService<IntegrationTemplate, String, IntegrationTemplateDto> {
}
