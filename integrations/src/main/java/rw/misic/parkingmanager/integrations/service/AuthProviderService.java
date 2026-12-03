package rw.misic.parkingmanager.integrations.service;

import rw.misic.parkingmanager.integrations.models.common.AuthProviderDto;
import rw.misic.parkingmanager.integrations.models.database.parking_manager.AuthProvider;
import rw.misic.parkingmanager.utilities.service.CrudService;

public interface AuthProviderService extends CrudService<AuthProvider, String, AuthProviderDto> {
}
