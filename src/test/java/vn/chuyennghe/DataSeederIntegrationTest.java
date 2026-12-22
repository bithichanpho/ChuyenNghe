package vn.chuyennghe;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.chuyennghe.model.entity.Application;
import vn.chuyennghe.model.entity.ApplicationStatus;
import vn.chuyennghe.model.entity.CompanyMemberRole;
import vn.chuyennghe.model.entity.EvaluationRecommendation;
import vn.chuyennghe.model.entity.Interview;
import vn.chuyennghe.model.entity.InterviewStatus;
import vn.chuyennghe.model.entity.Offer;
import vn.chuyennghe.model.entity.OfferStatus;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.IOfferRepository;
import vn.chuyennghe.repository.IUserRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression test cho lỗi H2 UNIQUE(owner_id) khi DataSeeder tạo nhiều công ty chưa có owner.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "chuyennghe.seed.enabled=true")
class DataSeederIntegrationTest {

    @Autowired
    private ICompanyRepository companyRepository;

    @Autowired
    private IUserRepository userRepository;
    @Autowired
    private IApplicationRepository applicationRepository;
    @Autowired
    private IInterviewRepository interviewRepository;
    @Autowired
    private IOfferRepository offerRepository;
    @Autowired
    private ICandidateEvaluationRepository candidateEvaluationRepository;

    @Test
    void seedsAllCompaniesWithOwners() {
        assertEquals(8, companyRepository.count(),
                "DataSeeder phải tạo đủ 8 công ty demo");

        long withoutOwner = companyRepository.findAll().stream()
                .filter(company -> company.getOwner() == null)
                .count();

        assertEquals(0, withoutOwner, "Mỗi công ty demo phải có owner để quản trị tuyển dụng");
        assertEquals(8, companyRepository.findAll().stream()
                        .filter(company -> company.getOwner() != null)
                        .count(),
                "Tám công ty demo phải được gắn owner");
        assertTrue(companyRepository.findAllByOrderByNameAsc().stream()
                        .allMatch(company -> company.getName() != null && !company.getName().isBlank()),
                "Không được tạo công ty không có tên");

        assertEquals(CompanyMemberRole.RECRUITER, userRepository.findByEmail("recruiter@songcai.example.com").orElseThrow().getCompanyMemberRole());
        assertEquals(CompanyMemberRole.INTERVIEWER, userRepository.findByEmail("interviewer@songcai.example.com").orElseThrow().getCompanyMemberRole());

        Application marketingOfferApp = applicationRepository.findAll().stream()
                .filter(app -> app.getCandidate() != null && "minhanh@example.com".equals(app.getCandidate().getEmail()))
                .filter(app -> app.getJob() != null && app.getJob().getTitle() != null && app.getJob().getTitle().contains("Marketing Nội dung"))
                .findFirst().orElseThrow();
        assertEquals(ApplicationStatus.OFFER, marketingOfferApp.getStatus(),
                "Dữ liệu demo phải có Application Marketing ở bước Offer");
        Offer marketingOffer = offerRepository.findByApplication(marketingOfferApp).orElseThrow();
        assertEquals(OfferStatus.PENDING, marketingOffer.getStatus(),
                "Offer demo Marketing phải ở trạng thái chờ ứng viên");
        Interview marketingRound = interviewRepository
                .findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(marketingOfferApp).orElseThrow();
        assertEquals(InterviewStatus.COMPLETED, marketingRound.getStatus(),
                "Offer demo Marketing phải có vòng phỏng vấn đã hoàn thành");
        assertEquals(1, candidateEvaluationRepository.countByInterviewIdAndRecommendation(
                marketingRound.getId(), EvaluationRecommendation.HIRE),
                "Offer demo Marketing phải có scorecard HIRE để nhất quán với nghiệp vụ Offer");
    }
}
