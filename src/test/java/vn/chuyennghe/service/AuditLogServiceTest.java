package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.chuyennghe.model.entity.AuditLog;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IAuditLogRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class AuditLogServiceTest {
    @Test
    void recordUsesInjectedBusinessClockInsteadOfJvmDefaultTimezone() {
        IAuditLogRepository repository = mock(IAuditLogRepository.class);
        Clock businessClock = Clock.fixed(Instant.parse("2026-10-01T17:30:00Z"),
                ZoneId.of("Asia/Ho_Chi_Minh"));
        AuditLogService service = new AuditLogService(repository, businessClock);

        service.record(null, "TEST", "USER", 1L, null, null, null);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).save(captor.capture());
        assertEquals(LocalDateTime.of(2026, 10, 2, 0, 30), captor.getValue().getCreatedAt());
    }

    @Test
    void recordForCompanyPersistsImmutableCompanyContext() {
        IAuditLogRepository repository = mock(IAuditLogRepository.class);
        AuditLogService service = new AuditLogService(repository, Clock.systemUTC());
        User actor = new User("owner@test.local", "hash", "Owner", Role.EMPLOYER);

        service.recordForCompany(actor, 77L, "REMOVE_COMPANY_MEMBER", "USER", 9L,
                "ACTIVE", "REMOVED", "Removed by owner");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).save(captor.capture());
        assertEquals(77L, captor.getValue().getCompanyContextId());
    }
}
