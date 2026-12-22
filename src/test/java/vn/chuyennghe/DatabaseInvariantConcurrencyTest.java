package vn.chuyennghe;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.*;
import vn.chuyennghe.service.CompanyService;
import vn.chuyennghe.dto.request.ProfileRequest;
import vn.chuyennghe.service.CandidateProfileService;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseInvariantConcurrencyTest {
    @Autowired ICompanyRepository companies;
    @Autowired IUserRepository users;
    @Autowired IJobRepository jobs;
    @Autowired IApplicationRepository applications;
    @Autowired IInterviewRepository interviews;
    @Autowired ICandidateEvaluationRepository evaluations;
    @Autowired ICandidateProfileRepository candidateProfiles;
    @Autowired CompanyService companyService;
    @Autowired CandidateProfileService candidateProfileService;
    @Autowired PlatformTransactionManager transactionManager;

    private Long applicationId;
    private Long interviewId;
    private Long evaluatorId;

    @BeforeEach
    void createScorecardFixture() {
        String suffix = Long.toUnsignedString(System.nanoTime());
        Company company = new Company(); company.setName("Concurrency " + suffix); company.setVerified(true);
        company = companies.saveAndFlush(company);
        User employer = new User("employer-" + suffix + "@example.com", "hash", "Employer", Role.EMPLOYER);
        employer.setEmailVerified(true); employer.setCompany(company); employer.setStatus(UserStatus.ACTIVE);
        employer.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE); employer.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
        employer = users.saveAndFlush(employer);
        User candidate = new User("candidate-" + suffix + "@example.com", "hash", "Candidate", Role.CANDIDATE);
        candidate.setEmailVerified(true); candidate = users.saveAndFlush(candidate);
        Job job = new Job(); job.setCompany(company); job.setCreatedBy(employer); job.setTitle("Java"); job.setStatus(JobStatus.ACTIVE);
        job = jobs.saveAndFlush(job);
        Application application = new Application(); application.setJob(job); application.setCandidate(candidate); application.setStatus(ApplicationStatus.INTERVIEW);
        application = applications.saveAndFlush(application);
        Interview interview = new Interview(); interview.setApplication(application); interview.setRoundNumber(1);
        interview.setScheduledAt(LocalDateTime.now().minusHours(1)); interview.setStatus(InterviewStatus.COMPLETED);
        interview = interviews.saveAndFlush(interview);
        applicationId = application.getId(); interviewId = interview.getId(); evaluatorId = employer.getId();
    }

    @Test
    void concurrentScorecardInsertLeavesExactlyOneEvaluation() throws Exception {
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = pool.submit(() -> insertEvaluation(ready, start));
            Future<Boolean> second = pool.submit(() -> insertEvaluation(ready, start));
            ready.await(); start.countDown();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, successes);
        }
        assertEquals(1, evaluations.countByInterviewId(interviewId));
    }

    @Test
    void concurrentCompanyNamesWithDifferentCasingLeaveExactlyOneCompany() throws Exception {
        String base = "Atomic Company " + Long.toUnsignedString(System.nanoTime());
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = pool.submit(() -> insertCompany(base, ready, start));
            Future<Boolean> second = pool.submit(() -> insertCompany(base.toUpperCase(), ready, start));
            ready.await(); start.countDown();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, successes);
        }
        String normalized = CompanyService.normalizeName(base);
        assertEquals(1, companies.findAll().stream().filter(c -> normalized.equals(c.getNormalizedName())).count());
    }

    @Test
    void concurrentCreatesForSameOwnerLeaveExactlyOneOwnedCompany() throws Exception {
        String suffix = Long.toUnsignedString(System.nanoTime());
        User owner = new User("owner-" + suffix + "@example.com", "hash", "Owner", Role.EMPLOYER);
        owner.setEmailVerified(true); owner.setStatus(UserStatus.ACTIVE);
        owner.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
        owner = users.saveAndFlush(owner);
        Long ownerId = owner.getId();

        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = pool.submit(() -> createOwnedCompany(ownerId, "Owner A " + suffix, ready, start));
            Future<Boolean> second = pool.submit(() -> createOwnedCompany(ownerId, "Owner B " + suffix, ready, start));
            ready.await(); start.countDown();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, successes);
        }
        assertEquals(1, companies.findAll().stream()
                .filter(c -> c.getOwner() != null && ownerId.equals(c.getOwner().getId())).count());
    }

    @Test
    void twoCandidateAccountsMayShareSameNormalizedPhone() {
        String suffix = Long.toUnsignedString(System.nanoTime());
        User first = users.saveAndFlush(new User("phone-a-" + suffix + "@example.com", "hash", "A", Role.CANDIDATE));
        User second = users.saveAndFlush(new User("phone-b-" + suffix + "@example.com", "hash", "B", Role.CANDIDATE));
        ProfileRequest firstForm = new ProfileRequest(); firstForm.setPhone("0912 345 678");
        ProfileRequest secondForm = new ProfileRequest(); secondForm.setPhone("0912-345-678");

        candidateProfileService.updateFromForm(first, firstForm);
        candidateProfileService.updateFromForm(second, secondForm);

        assertEquals(2, candidateProfiles.findAll().stream()
                .filter(p -> "0912345678".equals(p.getPhone())).count());
    }

    @Test
    void concurrentRegistrationIdentityLeavesOneGlobalEmail() throws Exception {
        String email = "same-" + Long.toUnsignedString(System.nanoTime()) + "@example.com";
        CountDownLatch ready = new CountDownLatch(2), start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = pool.submit(() -> insertUser(email, "Candidate", Role.CANDIDATE, ready, start));
            Future<Boolean> second = pool.submit(() -> insertUser(email, "Employer", Role.EMPLOYER, ready, start));
            ready.await(); start.countDown();
            int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            assertEquals(1, successes);
        }
        assertEquals(1, users.findAll().stream().filter(u -> email.equals(u.getEmail())).count());
    }

    private boolean insertEvaluation(CountDownLatch ready, CountDownLatch start) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                CandidateEvaluation evaluation = new CandidateEvaluation();
                evaluation.setApplication(applications.findById(applicationId).orElseThrow());
                evaluation.setInterview(interviews.findById(interviewId).orElseThrow());
                evaluation.setEvaluator(users.findById(evaluatorId).orElseThrow());
                evaluation.setSkillScore(BigDecimal.valueOf(8));
                evaluation.setExperienceScore(BigDecimal.valueOf(8));
                evaluation.setTechnicalScore(BigDecimal.valueOf(8));
                evaluation.setInterviewScore(BigDecimal.valueOf(8));
                evaluation.setCultureFitScore(BigDecimal.valueOf(8));
                evaluation.setRecommendation(EvaluationRecommendation.HIRE);
                await(ready, start);
                evaluations.saveAndFlush(evaluation);
            });
            return true;
        } catch (RuntimeException ex) { return false; }
    }

    private boolean insertCompany(String name, CountDownLatch ready, CountDownLatch start) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                Company company = new Company(); company.setName(name);
                await(ready, start);
                companies.saveAndFlush(company);
            });
            return true;
        } catch (RuntimeException ex) { return false; }
    }

    private boolean createOwnedCompany(Long ownerId, String name, CountDownLatch ready, CountDownLatch start) {
        try {
            ready.countDown(); start.await();
            companyService.createForEmployer(users.findById(ownerId).orElseThrow(), name,
                    "Technology", null, "HCM", null, null);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private boolean insertUser(String email, String name, Role role, CountDownLatch ready, CountDownLatch start) {
        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                User user = new User(email, "hash", name, role);
                await(ready, start);
                users.saveAndFlush(user);
            });
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static void await(CountDownLatch ready, CountDownLatch start) {
        try { ready.countDown(); start.await(); }
        catch (InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException(ex); }
    }
}
