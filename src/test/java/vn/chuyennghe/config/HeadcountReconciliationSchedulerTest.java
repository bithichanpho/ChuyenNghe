package vn.chuyennghe.config;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.service.ApplicationService;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HeadcountReconciliationSchedulerTest {

    private final IJobRepository jobRepository = mock(IJobRepository.class);
    private final ApplicationService applicationService = mock(ApplicationService.class);
    private final HeadcountReconciliationScheduler scheduler =
            new HeadcountReconciliationScheduler(jobRepository, applicationService);

    @Test
    void reconcilesEveryJobThatNeedsIt() {
        when(jobRepository.findIdsNeedingHeadcountReconciliation()).thenReturn(List.of(10L, 20L));

        assertEquals(2, scheduler.runNow());

        verify(applicationService).reconcileHeadcountByJobId(10L);
        verify(applicationService).reconcileHeadcountByJobId(20L);
    }

    @Test
    void doesNothingWhenEveryJobIsConsistent() {
        when(jobRepository.findIdsNeedingHeadcountReconciliation()).thenReturn(List.of());

        assertEquals(0, scheduler.runNow());

        verifyNoInteractions(applicationService);
    }

    @Test
    void oneFailingJobDoesNotStopTheOthers() {
        when(jobRepository.findIdsNeedingHeadcountReconciliation()).thenReturn(List.of(10L, 20L, 30L));
        doThrow(new IllegalStateException("boom")).when(applicationService).reconcileHeadcountByJobId(20L);

        assertEquals(2, scheduler.runNow());

        verify(applicationService).reconcileHeadcountByJobId(10L);
        verify(applicationService).reconcileHeadcountByJobId(20L);
        verify(applicationService).reconcileHeadcountByJobId(30L);
    }

    @Test
    void failingScanDoesNotBreakStartup() {
        when(jobRepository.findIdsNeedingHeadcountReconciliation()).thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(scheduler::onStartup);
        assertDoesNotThrow(scheduler::hourly);
        verifyNoInteractions(applicationService);
    }

    @Test
    void runsHourly() throws Exception {
        Scheduled scheduled = HeadcountReconciliationScheduler.class.getMethod("hourly").getAnnotation(Scheduled.class);
        assertEquals("0 15 * * * *", scheduled.cron());
    }
}
