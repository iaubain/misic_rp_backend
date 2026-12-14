package rw.misic.parkingmanager.filemanager.service.event;

/** Fired after a {@link rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset}
 *  is persisted. The async scanner listener picks it up when enabled. */
public record FileUploadedEvent(String fileId) {
}
