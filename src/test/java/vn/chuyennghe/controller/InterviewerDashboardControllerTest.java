package vn.chuyennghe.controller;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.service.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class InterviewerDashboardControllerTest {

    @Test
    void interviewerDashboardUsesOnlyPersonalInterviewWorkspace() {
        UserService users = mock(UserService.class);
        JobService jobs = mock(JobService.class);
        ApplicationService applications = mock(ApplicationService.class);
        InterviewService interviews = mock(InterviewService.class);
        User interviewer = interviewer();
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(interviewer.getEmail());
        when(users.findByEmail(interviewer.getEmail())).thenReturn(interviewer);

        Interview today = assignedInterview(11L, interviewer, LocalDateTime.of(2026, 10, 4, 10, 0));
        Interview pending = assignedInterview(12L, interviewer, LocalDateTime.of(2026, 10, 3, 10, 0));
        Interview startedToday = assignedInterview(13L, interviewer, LocalDateTime.of(2026, 10, 4, 8, 0));
        startedToday.setStatus(InterviewStatus.CONFIRMED);
        when(interviews.myInterviews(interviewer)).thenReturn(new InterviewService.MyInterviews(
                List.of(today), List.of(pending), List.of(), List.of(startedToday)));
        EmployerController controller = new EmployerController(users, jobs, applications, mock(CompanyService.class),
                interviews, mock(OfferService.class), mock(FileStorageService.class),
                mock(CandidateEvaluationService.class), mock(CandidatePoolService.class),
                mock(RecruitmentAnalyticsService.class),
                Clock.fixed(Instant.parse("2026-10-04T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));
        ExtendedModelMap model = new ExtendedModelMap();

        assertEquals("employer/dashboard", controller.dashboard(auth, model, new RedirectAttributesModelMap()));
        assertEquals(true, model.get("interviewerDashboard"));
        assertEquals(2L, model.get("todayInterviewCount"));
        assertEquals(1, model.get("pendingEvaluationCount"));
        assertEquals(2L, model.get("assignedCandidateCount"));
        verifyNoInteractions(jobs, applications);
        verify(interviews).myInterviews(interviewer);
    }

    private User interviewer() {
        Company company = new Company();
        company.setId(1L);
        company.setName("Công ty");
        company.setVerified(true);
        User user = new User("interviewer@example.com", "hash", "Interviewer", Role.EMPLOYER);
        user.setId(20L);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setCompany(company);
        user.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        user.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        return user;
    }

    private Interview assignedInterview(Long id, User interviewer, LocalDateTime time) {
        User candidate = new User("candidate" + id + "@example.com", "hash", "Candidate " + id, Role.CANDIDATE);
        candidate.setId(100L + id);
        Application application = new Application();
        application.setId(200L + id);
        application.setCandidate(candidate);
        Interview interview = new Interview();
        interview.setId(id);
        interview.setApplication(application);
        interview.setInterviewerUser(interviewer);
        interview.setScheduledAt(time);
        interview.setStatus(id == 11L ? InterviewStatus.CONFIRMED : InterviewStatus.COMPLETED);
        return interview;
    }
}
