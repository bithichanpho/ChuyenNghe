package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobStatus;

import static org.junit.jupiter.api.Assertions.*;

class JobStateMachineTest {

    @Test
    void allowsPendingApprovalToExpireWhenDeadlinePasses() {
        Job job = new Job();
        job.setStatus(JobStatus.PENDING_APPROVAL);

        JobStateMachine.transition(job, JobStatus.EXPIRED);

        assertEquals(JobStatus.EXPIRED, job.getStatus());
    }

    @Test
    void allowsEveryRuntimeTransitionUsedByBusinessServices() {
        assertTransition(JobStatus.PENDING_APPROVAL, JobStatus.ACTIVE);
        assertTransition(JobStatus.PENDING_APPROVAL, JobStatus.REJECTED);
        assertTransition(JobStatus.PENDING_APPROVAL, JobStatus.CLOSED);
        assertTransition(JobStatus.ACTIVE, JobStatus.PENDING_APPROVAL);
        assertTransition(JobStatus.ACTIVE, JobStatus.EXPIRED);
        assertTransition(JobStatus.ACTIVE, JobStatus.CLOSED);
        assertTransition(JobStatus.REJECTED, JobStatus.PENDING_APPROVAL);
        assertTransition(JobStatus.REJECTED, JobStatus.CLOSED);
        assertTransition(JobStatus.EXPIRED, JobStatus.PENDING_APPROVAL);
        assertTransition(JobStatus.EXPIRED, JobStatus.CLOSED);
        assertTransition(JobStatus.CLOSED, JobStatus.PENDING_APPROVAL);
    }

    @Test
    void rejectsIllegalTransitionInsteadOfAllowingDirectSetStatusStyleBypass() {
        Job job = new Job();
        job.setStatus(JobStatus.REJECTED);

        assertThrows(BadRequestException.class,
                () -> JobStateMachine.transition(job, JobStatus.ACTIVE));
        assertEquals(JobStatus.REJECTED, job.getStatus());
    }

    @Test
    void sameStatusIsIdempotent() {
        Job job = new Job();
        job.setStatus(JobStatus.ACTIVE);

        assertEquals(JobStatus.ACTIVE, JobStateMachine.transition(job, JobStatus.ACTIVE));
        assertEquals(JobStatus.ACTIVE, job.getStatus());
    }

    private static void assertTransition(JobStatus from, JobStatus to) {
        Job job = new Job();
        job.setStatus(from);
        JobStateMachine.transition(job, to);
        assertEquals(to, job.getStatus());
    }
}
