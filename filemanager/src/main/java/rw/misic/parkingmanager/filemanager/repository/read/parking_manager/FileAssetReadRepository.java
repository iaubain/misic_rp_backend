package rw.misic.parkingmanager.filemanager.repository.read.parking_manager;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;
import rw.misic.parkingmanager.utilities.query.FilterableRepository;
import rw.misic.parkingmanager.utilities.repository.ReadOnlyRepository;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Repository
public interface FileAssetReadRepository
        extends ReadOnlyRepository<FileAsset, String>, FilterableRepository<FileAsset> {

    /** Dedup lookup — reuse an existing row's storage_uri when the bytes hash matches. */
    @Query("""
            select f from FileAsset f
             where f.deletedAt is null
               and f.sha256 = :sha256
            """)
    Optional<FileAsset> findFirstLiveBySha256(@Param("sha256") String sha256);

    /** Count of non-deleted rows that still reference the same storage_uri. The GC uses this
     *  to decide whether a hard-deleted row's bytes can actually be removed from disk. */
    @Query("""
            select count(f) from FileAsset f
             where f.deletedAt is null
               and f.storageUri = :storageUri
               and f.id <> :excludeId
            """)
    long countLiveRefsToStorageExcluding(@Param("storageUri") String storageUri,
                                         @Param("excludeId") String excludeId);
}
