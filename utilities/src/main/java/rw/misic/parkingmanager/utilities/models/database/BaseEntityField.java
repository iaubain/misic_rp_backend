package rw.misic.parkingmanager.utilities.models.database;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.io.Serializable;
import java.util.Date;

@MappedSuperclass
@Getter
@Setter
public class BaseEntityField implements Serializable {

    @Column(name = "created_date", nullable = false, updatable = false, insertable = true)
    @CreationTimestamp
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+2")
    protected Date createdDate;

    @Column(name = "updated_date")
    @UpdateTimestamp
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+2")
    protected Date updatedDate;

    // createdBy / updatedBy hold the user id of the actor that wrote the row. We treat user ids
    // as internal identifiers — write-only on the API surface so a parked log / payment row
    // never leaks an operator's user id to a peer. Admin tooling that needs them queries the DB
    // directly.
    @Column(name = "created_by", length = 60)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    protected String createdBy;

    @Column(name = "updated_by", length = 60)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    protected String updatedBy;

    @Column(name = "deleted_at")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+2")
    protected Date deletedAt;
}
