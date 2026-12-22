package vn.chuyennghe.model;

import org.junit.jupiter.api.Test;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.JobStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static vn.chuyennghe.model.entity.ApplicationStatus.*;

/** Kiểm tra máy trạng thái của đơn ứng tuyển và của tin tuyển dụng. */
class ApplicationStatusTest {

    @Test
    void happyPathIsSequential() {
        assertTrue(SUBMITTED.canTransitionTo(SCREENING));
        assertTrue(SCREENING.canTransitionTo(INTERVIEW));
        assertTrue(INTERVIEW.canTransitionTo(OFFER));
        assertTrue(OFFER.canTransitionTo(ACCEPTED));
    }

    @Test
    void cannotSkipSteps() {
        assertFalse(SUBMITTED.canTransitionTo(INTERVIEW));
        assertFalse(SUBMITTED.canTransitionTo(OFFER));
        assertFalse(SCREENING.canTransitionTo(OFFER));
        assertFalse(INTERVIEW.canTransitionTo(ACCEPTED));
    }

    @Test
    void cannotGoBackwards() {
        assertFalse(INTERVIEW.canTransitionTo(SCREENING));
        assertFalse(OFFER.canTransitionTo(SUBMITTED));
        assertFalse(SCREENING.canTransitionTo(SUBMITTED));
    }

    @Test
    void terminalStatesAreFinal() {
        for (ApplicationStatus s : List.of(ACCEPTED, REJECTED, WITHDRAWN)) {
            assertTrue(s.isTerminal(), s + " phải là trạng thái cuối");
            for (ApplicationStatus other : ApplicationStatus.values()) {
                assertFalse(s.canTransitionTo(other), s + " → " + other + " phải bị chặn");
            }
        }
    }

    @Test
    void anyOpenStatusCanBeRejectedOrWithdrawn() {
        for (ApplicationStatus s : List.of(SUBMITTED, SCREENING, INTERVIEW, OFFER)) {
            assertTrue(s.canTransitionTo(REJECTED), s + " → REJECTED");
            assertTrue(s.canTransitionTo(WITHDRAWN), s + " → WITHDRAWN");
        }
    }

    @Test
    void employerCannotPickCandidateOnlyStatuses() {
        for (ApplicationStatus s : ApplicationStatus.values()) {
            assertFalse(s.getEmployerTargets().contains(ACCEPTED));
            assertFalse(s.getEmployerTargets().contains(WITHDRAWN));
        }
        assertEquals(List.of(OFFER, REJECTED), INTERVIEW.getEmployerTargets());
        assertEquals(List.of(REJECTED), OFFER.getEmployerTargets());
        assertTrue(ACCEPTED.getEmployerTargets().isEmpty());
    }

    @Test
    void nullTargetIsRejected() {
        assertFalse(SUBMITTED.canTransitionTo(null));
    }

    @Test
    void jobLifecycle() {
        assertTrue(JobStatus.PENDING_APPROVAL.canTransitionTo(JobStatus.ACTIVE));
        assertTrue(JobStatus.PENDING_APPROVAL.canTransitionTo(JobStatus.REJECTED));
        assertTrue(JobStatus.PENDING_APPROVAL.canTransitionTo(JobStatus.EXPIRED));
        assertTrue(JobStatus.ACTIVE.canTransitionTo(JobStatus.EXPIRED));
        assertTrue(JobStatus.REJECTED.canTransitionTo(JobStatus.PENDING_APPROVAL));
        assertTrue(JobStatus.CLOSED.canTransitionTo(JobStatus.PENDING_APPROVAL));
        // không được "nhảy" thẳng lên ACTIVE mà bỏ qua bước duyệt
        assertFalse(JobStatus.REJECTED.canTransitionTo(JobStatus.ACTIVE));
        assertFalse(JobStatus.CLOSED.canTransitionTo(JobStatus.ACTIVE));
        assertFalse(JobStatus.EXPIRED.canTransitionTo(JobStatus.ACTIVE));
        assertTrue(JobStatus.ACTIVE.isOpen());
        assertTrue(JobStatus.PENDING_APPROVAL.isOpen());
        assertFalse(JobStatus.CLOSED.isOpen());
    }
}
