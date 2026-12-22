package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.service.InterviewService;

import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InterviewLifecycleSchedulerTest {

    @Test
    void startupProcessesOnlyReminderCandidatesAndDoesNotInferNoShowFromPastTime() {
        IInterviewRepository repository = mock(IInterviewRepository.class);
        InterviewService service = mock(InterviewService.class);
        when(repository.findIdsByStatusInAndScheduledAtBetween(anyCollection(), any(), any()))
                .thenReturn(List.of(1L, 2L));
        when(repository.findIdsByStatusInAndScheduledAtBefore(anyCollection(), any()))
                .thenReturn(List.of(2L, 3L));
        when(service.processLifecycle(anyLong(), any())).thenReturn(true, false);

        new InterviewLifecycleScheduler(repository, service, java.time.Clock.systemDefaultZone()).onStartup();

        verify(service).processLifecycle(eq(1L), any());
        verify(service).processLifecycle(eq(2L), any());
        verify(repository, never()).findIdsByStatusInAndScheduledAtBefore(anyCollection(), any());
        verify(service, never()).processLifecycle(eq(3L), any());
        verify(service, times(2)).processLifecycle(anyLong(), any());
    }
}
