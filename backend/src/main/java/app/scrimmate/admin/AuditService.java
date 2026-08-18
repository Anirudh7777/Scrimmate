package app.scrimmate.admin;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AuditService {

    private final AdminAuditLogRepository repo;

    public AuditService(AdminAuditLogRepository repo) {
        this.repo = repo;
    }

    /**
     * Written in its own transaction: an audit record should survive even if
     * the surrounding business transaction later rolls back, because the fact
     * that an admin *attempted* an action is itself worth keeping.
     */
    /*
     * Takes Map<String, ?> rather than Map<String, Object> so callers can pass
     * Map.of("slug", "football") directly — that literal infers as
     * Map<String, String>, which will not bind to a Map<String, Object>
     * parameter. Copied into a Map<String, Object> for the entity.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long adminUserId, String action, String entityType,
                       Long entityId, String reason, Map<String, ?> metadata) {
        AdminAuditLog entry = new AdminAuditLog();
        entry.setAdminUserId(adminUserId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setReason(reason);
        entry.setMetadata(metadata == null ? null : new LinkedHashMap<>(metadata));
        repo.save(entry);
    }

    @Transactional(readOnly = true)
    public List<AdminAuditLog> recent() {
        return repo.findTop100ByOrderByCreatedAtDesc();
    }
}
