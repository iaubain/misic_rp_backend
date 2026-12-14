package rw.misic.parkingmanager.filemanager.repository.write.parking_manager;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import rw.misic.parkingmanager.filemanager.models.database.parking_manager.FileAsset;

import java.util.Date;
import java.util.List;

@Repository
public interface FileAssetWriteRepository extends JpaRepository<FileAsset, String> {

    /** Rows that have been soft-deleted long enough for the GC to purge. */
    @Query("""
            select f from FileAsset f
             where f.deletedAt is not null
               and f.deletedAt < :cutoff
            """)
    List<FileAsset> findPurgeable(@Param("cutoff") Date cutoff);
}
