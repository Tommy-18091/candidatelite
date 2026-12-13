package com.candidatelite.dao;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.candidatelite.entity.AuditAction;
import com.candidatelite.entity.AuditOutcome;

/** One row of the Audit view. */
public record AuditEntry(Long id, Instant createdAt, AuditAction action, AuditOutcome outcome,
                         UUID userId, String username, String resourceType, String resourceId,
                         String ipAddress, Map<String, Object> details) {
}
