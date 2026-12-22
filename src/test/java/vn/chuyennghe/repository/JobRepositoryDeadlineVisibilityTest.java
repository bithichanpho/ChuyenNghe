package vn.chuyennghe.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.test.context.TestPropertySource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.EmploymentType;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobLevel;
import vn.chuyennghe.model.entity.JobStatus;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Public job queries must enforce deadline at database-query level.
 * This guarantees an overdue ACTIVE job is hidden even before the scheduler runs.
 */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:job_visibility;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=MSSQLServer")
class JobRepositoryDeadlineVisibilityTest {

    @Autowired IJobRepository jobRepository;

    @PersistenceContext EntityManager entityManager;

    private Company company;
    private User employer;

    @BeforeEach
    void setUp() {
        company = new Company();
        company.setName("Company Visibility Test " + System.nanoTime());
        company.setVerified(true);
        entityManager.persist(company);

        employer = new User("employer-visibility-" + System.nanoTime() + "@example.com",
                "hashed", "Employer Test", Role.EMPLOYER);
        employer.setStatus(UserStatus.ACTIVE);
        employer.setEmailVerified(true);
        employer.setCompany(company);
        entityManager.persist(employer);
        entityManager.flush();
    }

    private Job job(String title, LocalDate deadline, boolean featured) {
        Job j = new Job();
        j.setCompany(company);
        j.setCreatedBy(employer);
        j.setTitle(title);
        j.setIndustry("Công nghệ thông tin");
        j.setLocation("TP. Hồ Chí Minh");
        j.setEmploymentType(EmploymentType.FULL_TIME);
        j.setLevel(JobLevel.STAFF);
        j.setNegotiable(false);
        j.setSalaryMin(10);
        j.setSalaryMax(20);
        j.setStatus(JobStatus.ACTIVE);
        j.setFeatured(featured);
        j.setDeadline(deadline);
        j.setDescription("Mô tả");
        j.setRequirements("Yêu cầu");
        j.setBenefits("Quyền lợi");
        j.setPostedAt(LocalDateTime.now());
        j.setQuantity(1);
        j.setViews(0);
        return j;
    }

    @Test
    void publicQueriesExcludeOverdueButKeepTodayAndNoDeadline() {
        LocalDate businessDate = LocalDate.now();
        Job overdue = job("Overdue", businessDate.minusDays(1), true);
        Job today = job("Today", businessDate, true);
        Job noDeadline = job("No deadline", null, true);
        jobRepository.saveAllAndFlush(List.of(overdue, today, noDeadline));

        Page<Job> search = jobRepository.search(
                null, null, null, null, null, null, null, null, businessDate,
                PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "postedAt")));
        List<Job> latest = jobRepository.findLatestVisible(JobStatus.ACTIVE, businessDate, PageRequest.of(0, 20));
        List<Job> featured = jobRepository.findFeaturedVisible(JobStatus.ACTIVE, businessDate, PageRequest.of(0, 20));
        List<Job> companyJobs = jobRepository.findVisibleByCompanyAndStatus(company.getId(), JobStatus.ACTIVE, businessDate);

        assertEquals(List.of("No deadline", "Today"),
                search.getContent().stream().map(Job::getTitle).sorted().toList());
        assertEquals(2, latest.size());
        assertEquals(2, featured.size());
        assertEquals(2, companyJobs.size());
        assertEquals(2, jobRepository.countPublicActive(businessDate));
        assertEquals(2, jobRepository.countVisibleByCompanyIdAndStatus(company.getId(), JobStatus.ACTIVE, businessDate));

        assertTrue(jobRepository.findVisibleByIdAndStatus(overdue.getId(), JobStatus.ACTIVE, businessDate).isEmpty());
        assertTrue(jobRepository.findVisibleByIdAndStatus(today.getId(), JobStatus.ACTIVE, businessDate).isPresent());
        assertTrue(jobRepository.findVisibleByIdAndStatus(noDeadline.getId(), JobStatus.ACTIVE, businessDate).isPresent());
    }

    @Test
    void similarJobsAlsoExcludeOverdue() {
        Job overdue = job("Overdue IT", LocalDate.now().minusDays(1), false);
        Job current = job("Current IT", LocalDate.now().plusDays(3), false);
        jobRepository.saveAllAndFlush(List.of(overdue, current));

        List<Job> similar = jobRepository.findSimilarVisible(
                JobStatus.ACTIVE, "Công nghệ thông tin", overdue.getId(), LocalDate.now(), PageRequest.of(0, 20));

        assertEquals(List.of("Current IT"), similar.stream().map(Job::getTitle).toList());
    }
    @Test
    void richSearchMatchesTagsDescriptionAndRequirements() {
        Job tagged = job("Frontend Specialist", LocalDate.now().plusDays(5), false);
        tagged.setTags("ReactJS, TypeScript");
        tagged.setDescription("Xây dựng giao diện web hiện đại");
        tagged.setRequirements("Biết ReactJS");
        jobRepository.saveAndFlush(tagged);

        Page<Job> result = jobRepository.searchV2("TypeScript", null, null, null, null, null, null, null, true, false, LocalDate.now(), PageRequest.of(0, 20));
        assertTrue(result.getContent().stream().anyMatch(j -> j.getId().equals(tagged.getId())));

        Page<Job> requirements = jobRepository.searchV2("ReactJS", null, null, null, null, null, null, null, true, false, LocalDate.now(), PageRequest.of(0, 20));
        assertTrue(requirements.getContent().stream().anyMatch(j -> j.getId().equals(tagged.getId())));
    }

}
