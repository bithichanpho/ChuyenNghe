package vn.chuyennghe.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.CompanyMemberRole;
import vn.chuyennghe.model.entity.CompanyMembershipStatus;
import vn.chuyennghe.model.entity.Interview;
import vn.chuyennghe.model.entity.InterviewStatus;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:interview_workspace;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=MSSQLServer")
class InterviewRepositoryWorkspaceTest {

    @Autowired IInterviewRepository interviewRepository;

    @PersistenceContext EntityManager entityManager;

    @Test
    void workspaceQueryReturnsOnlyInterviewsAssignedToCurrentInterviewer() {
        Company company = new Company();
        company.setName("Workspace Company");
        company.setVerified(true);
        entityManager.persist(company);

        User interviewerA = interviewer("interviewer-a@example.com", "Interviewer A", company);
        User interviewerB = interviewer("interviewer-b@example.com", "Interviewer B", company);
        User candidateA = candidate("candidate-a@example.com", "Candidate A");
        User candidateB = candidate("candidate-b@example.com", "Candidate B");
        entityManager.persist(interviewerA);
        entityManager.persist(interviewerB);
        entityManager.persist(candidateA);
        entityManager.persist(candidateB);

        Job job = new Job();
        job.setCompany(company);
        job.setCreatedBy(interviewerA);
        job.setTitle("Backend Engineer");
        entityManager.persist(job);

        Application applicationA = application(job, candidateA);
        Application applicationB = application(job, candidateB);
        entityManager.persist(applicationA);
        entityManager.persist(applicationB);

        Interview interviewA = interview(applicationA, interviewerA, LocalDateTime.now().plusDays(1));
        Interview interviewB = interview(applicationB, interviewerB, LocalDateTime.now().plusDays(2));
        entityManager.persist(interviewA);
        entityManager.persist(interviewB);
        entityManager.flush();
        entityManager.clear();

        List<Interview> workspace = interviewRepository.findWorkspaceByInterviewerUserId(interviewerA.getId());

        assertEquals(List.of(interviewA.getId()), workspace.stream().map(Interview::getId).toList());
        assertEquals("Candidate A", workspace.getFirst().getApplication().getCandidate().getFullName());
        assertEquals("Backend Engineer", workspace.getFirst().getApplication().getJob().getTitle());
    }

    private User interviewer(String email, String name, Company company) {
        User user = new User(email, "hashed", name, Role.EMPLOYER);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setCompany(company);
        user.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        user.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        return user;
    }

    private User candidate(String email, String name) {
        User user = new User(email, "hashed", name, Role.CANDIDATE);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        return user;
    }

    private Application application(Job job, User candidate) {
        Application application = new Application();
        application.setJob(job);
        application.setCandidate(candidate);
        return application;
    }

    private Interview interview(Application application, User interviewer, LocalDateTime scheduledAt) {
        Interview interview = new Interview();
        interview.setApplication(application);
        interview.setInterviewerUser(interviewer);
        interview.setInterviewer(interviewer.getFullName());
        interview.setRoundNumber(1);
        interview.setScheduledAt(scheduledAt);
        interview.setStatus(InterviewStatus.CONFIRMED);
        return interview;
    }
}
