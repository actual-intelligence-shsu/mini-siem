package edu.shsu.minisiem.administration.repository;

import edu.shsu.minisiem.administration.model.AuditEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

/** Audit IDs are PostgreSQL BIGINT identity values, not UUIDs. */
@Repository
public interface AuditRepository extends JpaRepository<AuditEntry, Long>, JpaSpecificationExecutor<AuditEntry> { }
