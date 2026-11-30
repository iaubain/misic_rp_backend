package rw.misic.parkingmanager.database.scheduler;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;

/**
 * Hibernate-managed DDL for the ShedLock lock table. ShedLock itself writes and reads
 * the rows via raw JDBC; we just use JPA to materialise the schema in H2 (dev) and will
 * cut over to a Flyway migration when prod MariaDB goes live.
 */
@Entity
@Table(name = "shedlock")
@Getter
@Setter
@NoArgsConstructor
public class ShedLockRecord {

    @Id
    @Column(name = "name", length = 64, nullable = false)
    private String name;

    @Column(name = "lock_until", nullable = false)
    private Date lockUntil;

    @Column(name = "locked_at", nullable = false)
    private Date lockedAt;

    @Column(name = "locked_by", length = 255, nullable = false)
    private String lockedBy;
}
