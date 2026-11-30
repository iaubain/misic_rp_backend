package rw.misic.parkingmanager.utilities.models.database;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.SQLRestriction;
import rw.misic.parkingmanager.utilities.UtilIdGenerator;

import java.util.Date;

@MappedSuperclass
@SQLRestriction("deleted_at is null")
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
public class BaseEntity extends BaseEntityField {

    @Id
    @Column(name = "id", length = 120, nullable = false)
    private String id;

    @PrePersist
    public void onCreate() {
        if (this.id == null) {
            this.id = UtilIdGenerator.generateUUID();
        }
        this.createdDate = new Date();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedDate = new Date();
    }

    @PreRemove
    public void onDelete() {
        this.deletedAt = new Date();
    }
}
