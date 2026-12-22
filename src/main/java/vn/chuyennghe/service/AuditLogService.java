package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import vn.chuyennghe.model.entity.AuditLog;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IAuditLogRepository;

import java.util.List;
import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final IAuditLogRepository repository;
    private final Clock clock;

    @Transactional
    public AuditLog record(User actor, String action, String entityType, Long entityId,
                           String oldValue, String newValue, String reason) {
        return record(actor, action, entityType, entityId, oldValue, newValue, reason, null);
    }

    @Transactional
    public AuditLog recordForCompany(User actor, Long companyId, String action, String entityType, Long entityId,
                                     String oldValue, String newValue, String reason) {
        return record(actor, action, entityType, entityId, oldValue, newValue, reason, companyId);
    }

    private AuditLog record(User actor, String action, String entityType, Long entityId,
                            String oldValue, String newValue, String reason, Long companyId) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        if (actor != null) {
            log.setActorEmail(actor.getEmail());
            log.setActorName(actor.getFullName());
        }
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setCompanyContextId(companyId);
        log.setOldValue(limit(oldValue, 2000));
        log.setNewValue(limit(newValue, 2000));
        log.setReason(limit(reason, 1000));
        log.setCreatedAt(LocalDateTime.now(clock));
        return repository.save(log);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> latest() {
        return repository.findTop100ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> page(Pageable pageable) {
        return repository.findAllByOrderByCreatedAtDesc(pageable);
    }

    private String limit(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
