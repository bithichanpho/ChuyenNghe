package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.ApplicationStatusHistory;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IApplicationStatusHistoryRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ApplicationStatusHistoryBackfillRunnerTest {

    @Test
    void createsOnlyOneLegacyBaselineAtCurrentStatusAndIsIdempotent() throws Exception {
        IApplicationRepository applications = mock(IApplicationRepository.class);
        IApplicationStatusHistoryRepository histories = mock(IApplicationStatusHistoryRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-10-04T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        Application application = application(12L, ApplicationStatus.OFFER);
        LocalDateTime appliedAt = LocalDateTime.of(2026, 8, 20, 9, 30);
        application.setAppliedAt(appliedAt);
        when(applications.findAll()).thenReturn(List.of(application));
        when(histories.existsByApplicationId(12L)).thenReturn(false, true);
        ApplicationStatusHistoryBackfillRunner runner =
                new ApplicationStatusHistoryBackfillRunner(applications, histories, clock);

        runner.run();
        runner.run();

        ArgumentCaptor<ApplicationStatusHistory> captor = ArgumentCaptor.forClass(ApplicationStatusHistory.class);
        verify(histories, times(1)).save(captor.capture());
        ApplicationStatusHistory baseline = captor.getValue();
        assertNull(baseline.getFromStatus());
        assertEquals(ApplicationStatus.OFFER, baseline.getToStatus());
        assertNull(baseline.getActor());
        assertEquals(LocalDateTime.of(2026, 10, 4, 10, 0), baseline.getEventTime());
        assertEquals(ApplicationStatusHistoryBackfillRunner.LEGACY_BACKFILL_NOTE, baseline.getNote());
    }

    @Test
    void usesInjectedClockWhenLegacyApplicationHasNoAppliedAt() throws Exception {
        IApplicationRepository applications = mock(IApplicationRepository.class);
        IApplicationStatusHistoryRepository histories = mock(IApplicationStatusHistoryRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-10-04T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        Application application = application(13L, ApplicationStatus.SCREENING);
        application.setAppliedAt(null);
        when(applications.findAll()).thenReturn(List.of(application));
        when(histories.existsByApplicationId(13L)).thenReturn(false);
        ApplicationStatusHistoryBackfillRunner runner =
                new ApplicationStatusHistoryBackfillRunner(applications, histories, clock);

        runner.run();

        ArgumentCaptor<ApplicationStatusHistory> captor = ArgumentCaptor.forClass(ApplicationStatusHistory.class);
        verify(histories).save(captor.capture());
        assertEquals(LocalDateTime.of(2026, 10, 4, 10, 0), captor.getValue().getEventTime());
    }

    private Application application(Long id, ApplicationStatus status) {
        Application application = new Application();
        application.setId(id);
        application.setStatus(status);
        return application;
    }
}
