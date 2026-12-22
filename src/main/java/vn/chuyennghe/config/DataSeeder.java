package vn.chuyennghe.config;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.math.BigDecimal;
@Configuration
@Order(100)
@ConditionalOnProperty(name = "chuyennghe.seed.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
@Slf4j
public class DataSeeder implements CommandLineRunner {
    private final IUserRepository userRepository;
    private final ICompanyRepository companyRepository;
    private final IJobRepository jobRepository;
    private final IStoryRepository storyRepository;
    private final IApplicationRepository applicationRepository;
    private final ICandidateProfileRepository profileRepository;
    private final ISavedJobRepository savedJobRepository;
    private final IInterviewRepository interviewRepository;
    private final IOfferRepository offerRepository;
    private final ICandidateEvaluationRepository candidateEvaluationRepository;
    private final ICompanyTalentPoolRepository companyTalentPoolRepository;
    private final IApplicationStatusHistoryRepository statusHistoryRepository;
    /** Bật bằng CHUYENNGHE_SEED_RESET_OFFER_TEST=true: đưa các đơn demo offer về lại bước Phỏng vấn để test lại. */
    @org.springframework.beans.factory.annotation.Value("${chuyennghe.seed.reset-offer-test:false}")
    private boolean resetOfferTest;
    private final PasswordEncoder passwordEncoder;
    private Company songsai;
    private Company may;
    private Company annhien;
    private Company thaomoc;
    private Company binhminh;
    private Company nhaxuan;
    private Company medcare;
    private Company phuongnam;
    private User minhAnh;
    private User employerSongcai;
    private User employerMay;
    private User employerAnNhien;
    private User employerThaoMoc;
    private User employerBinhMinh;
    private User employerNhaXuan;
    private User employerMedCare;
    private User employerPhuongNam;
    private User recruiterSongcai;
    private User interviewerSongcai;
    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            log.info("Database đã có dữ liệu — bỏ qua bước sinh dữ liệu mẫu.");
            // Reset một lần: bật cờ cấu hình HOẶC tạo file trống reset-offer-test.flag cạnh nơi chạy app (file tự bị xóa sau khi reset).
            java.nio.file.Path resetFlag = java.nio.file.Path.of("reset-offer-test.flag").toAbsolutePath();
            boolean resetFlagFile = java.nio.file.Files.exists(resetFlag);
            log.info("Reset dữ liệu test offer: cờ cấu hình={}, file {} tồn tại={}. Muốn reset: tạo file trống đó rồi khởi động lại app.",
                    resetOfferTest, resetFlag, resetFlagFile);
            if (resetOfferTest || resetFlagFile) {
                resetOfferTestScenarios();
                if (resetFlagFile) {
                    try {
                        java.nio.file.Files.deleteIfExists(resetFlag);
                    } catch (java.io.IOException ex) {
                        log.warn("Không xóa được file cờ reset {}: {}", resetFlag, ex.getMessage());
                    }
                }
            }
            repairMinhAnhOfferScenario();
            seedNamOfferScenario();
            seedMaiOfferScenario();
            return;
        }
        log.info("Đang sinh dữ liệu mẫu cho Chuyện Nghề...");
        seedCompanies();
        seedUsers();
        seedJobs();
        seedStories();
        seedApplications();
        seedInterviewsAndOffers();
        seedAtsCandidateFeatures();
        seedNamOfferScenario();
        seedMaiOfferScenario();
        savedJobRepository.save(new SavedJob(minhAnh, jobByContains("Thiết kế UI/UX")));
        savedJobRepository.save(new SavedJob(minhAnh, jobByContains("Marketing Nội dung")));
        log.info("Xong! Đăng nhập thử: minhanh@example.com / 12345678 (ứng viên), hr@songcai.example.com / 12345678 (NTD), admin@chuyennghe.vn / Admin@12345 (quản trị).");
    }
    private void seedCompanies() {
        songsai = companyRepository.save(company("Sông Cái Digital", "SC", "Công nghệ thông tin",
                "45 nhân sự", "TP. Hồ Chí Minh", "2017",
                "Công ty phát triển phần mềm theo đơn đặt hàng cho thị trường Nhật Bản và Việt Nam. Quy trình rõ ràng, review chéo, thời gian làm việc linh hoạt theo tuần.",
                "Chất lượng trước tiến độ\nLinh hoạt giờ làm\nHọc liên tục qua dự án thật",
                "office-1.jpg", "culture-1.jpg", true));
        may = companyRepository.save(company("Mây Studio", "Mây", "Thiết kế & Sáng tạo",
                "12 nhân sự", "TP. Hồ Chí Minh", "2019",
                "Studio thiết kế thương hiệu và sản phẩm số cho các doanh nghiệp vừa và nhỏ. Làm việc theo nhóm nhỏ, mỗi dự án một đội, không có tầng quản lý trung gian.",
                "Thiết kế để dùng được, không chỉ để đẹp\nNói thẳng, viết ngắn\nMỗi người một chuyên môn sâu",
                "story-3.jpg", "office-1.jpg", true));
        annhien = companyRepository.save(company("An Nhiên Coffee", "AN", "Du lịch & Nhà hàng",
                "30 nhân sự", "Đà Nẵng", "2020",
                "Chuỗi cà phê đặc sản ba chi nhánh tại Đà Nẵng, rang xay tại chỗ, tập trung vào trải nghiệm chậm.",
                "Tử tế với khách và với nhau\nHọc nghề barista bài bản\nCa làm việc tôn trọng sức khỏe",
                "story-2.jpg", "commute-1.jpg", true));
        thaomoc = companyRepository.save(company("Thảo Mộc Việt", "TM", "Sản xuất & Kiểm soát chất lượng",
                "120 nhân sự", "Bình Dương", "2015",
                "Nhà máy sản xuất thực phẩm khô và gia vị, cung ứng cho hệ thống bán lẻ trong nước.",
                "An toàn thực phẩm là số 1\nĐào tạo nội bộ định kỳ\nỔn định, lâu dài",
                "office-1.jpg", "culture-1.jpg", true));
        binhminh = companyRepository.save(company("Bình Minh Capital", "BM", "Tài chính & Kế toán",
                "60 nhân sự", "Hà Nội", "2018",
                "Công ty quản lý tài sản và tư vấn đầu tư cá nhân. Văn hóa đề cao sự chính xác và minh bạch.",
                "Minh bạch số liệu\nKhách hàng hiểu mới đầu tư\nKỷ luật nhưng không cứng nhắc",
                "office-1.jpg", "interview-1.jpg", false));
        nhaxuan = companyRepository.save(company("Nhà Xuân Edu", "NX", "Giáo dục & Đào tạo",
                "25 nhân sự", "Hà Nội", "2021",
                "Trung tâm tiếng Anh học thuật cho học sinh cấp 2–3, lớp nhỏ dưới 10 học viên.",
                "Dạy ít, dạy sâu\nPhản hồi hai chiều với phụ huynh\nGiáo viên được đào tạo liên tục",
                "culture-1.jpg", "story-1.jpg", true));
        medcare = companyRepository.save(company("MedCare Sài Gòn", "MC", "Y tế & Sức khỏe",
                "80 nhân sự", "TP. Hồ Chí Minh", "2016",
                "Phòng khám đa khoa và trung tâm xét nghiệm, phục vụ khách hàng cá nhân và doanh nghiệp.",
                "Lấy người bệnh làm trung tâm\nQuy trình chuẩn hóa\nChăm sóc cả nhân viên",
                "office-1.jpg", "interview-1.jpg", true));
        phuongnam = companyRepository.save(company("Phương Nam Logistics", "PN", "Logistics & Vận tải",
                "150 nhân sự", "TP. Hồ Chí Minh", "2012",
                "Công ty vận tải và kho bãi khu vực phía Nam, mạng lưới đối tác tại 12 tỉnh thành.",
                "Đúng giờ, đúng hàng\nAn toàn lao động\nCông nghệ hóa vận hành",
                "commute-1.jpg", "office-1.jpg", true));
    }
    private Company company(String name, String mark, String sector, String size, String location,
                            String founded, String about, String values, String g1, String g2, boolean verified) {
        Company c = new Company();
        c.setName(name);
        c.setMark(mark);
        c.setSector(sector);
        c.setSizeLabel(size);
        c.setLocation(location);
        c.setFoundedYear(founded);
        c.setAbout(about);
        c.setValuesText(values);
        c.setGallery1(g1);
        c.setGallery2(g2);
        c.setVerified(verified);
        return c;
    }
    private void seedUsers() {
        userRepository.save(user("admin@chuyennghe.vn", "Admin@12345", "Quản trị viên Chuyện Nghề",
                Role.ADMIN, UserStatus.ACTIVE, null));
        employerSongcai = userRepository.save(user("hr@songcai.example.com", "12345678", "Nguyễn Thu Hà",
                Role.EMPLOYER, UserStatus.ACTIVE, songsai));
        employerMay = userRepository.save(user("tuyendung@may.example.com", "12345678", "Trần Quốc Bảo",
                Role.EMPLOYER, UserStatus.ACTIVE, may));
        employerAnNhien = userRepository.save(user("hr@annhien.example.com", "12345678", "Lê Ngọc Diệp",
                Role.EMPLOYER, UserStatus.ACTIVE, annhien));
        employerThaoMoc = userRepository.save(user("hr@thaomoc.example.com", "12345678", "Nguyễn Thảo Vy",
                Role.EMPLOYER, UserStatus.ACTIVE, thaomoc));
        employerBinhMinh = userRepository.save(user("tuyendung@binhminh.example.com", "12345678", "Phạm Hoàng Sơn",
                Role.EMPLOYER, UserStatus.PENDING_VERIFICATION, binhminh));
        employerNhaXuan = userRepository.save(user("tuyendung@nhaxuan.example.com", "12345678", "Đỗ Thu Hà",
                Role.EMPLOYER, UserStatus.ACTIVE, nhaxuan));
        employerMedCare = userRepository.save(user("hr@medcare.example.com", "12345678", "Nguyễn Minh Tâm",
                Role.EMPLOYER, UserStatus.ACTIVE, medcare));
        employerPhuongNam = userRepository.save(user("hr@phuongnam.example.com", "12345678", "Vũ Thành Nam",
                Role.EMPLOYER, UserStatus.ACTIVE, phuongnam));
        recruiterSongcai = userRepository.save(user("recruiter@songcai.example.com", "12345678", "Phạm Ngọc Linh",
                Role.EMPLOYER, UserStatus.ACTIVE, songsai));
        recruiterSongcai.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        recruiterSongcai.setCompanyMemberRole(CompanyMemberRole.RECRUITER);
        userRepository.save(recruiterSongcai);
        interviewerSongcai = userRepository.save(user("interviewer@songcai.example.com", "12345678", "Lê Minh Khang",
                Role.EMPLOYER, UserStatus.ACTIVE, songsai));
        interviewerSongcai.setCompanyMembershipStatus(CompanyMembershipStatus.ACTIVE);
        interviewerSongcai.setCompanyMemberRole(CompanyMemberRole.INTERVIEWER);
        userRepository.save(interviewerSongcai);
        assignOwner(employerSongcai, songsai);
        assignOwner(employerMay, may);
        assignOwner(employerAnNhien, annhien);
        assignOwner(employerThaoMoc, thaomoc);
        assignOwner(employerBinhMinh, binhminh);
        assignOwner(employerNhaXuan, nhaxuan);
        assignOwner(employerMedCare, medcare);
        assignOwner(employerPhuongNam, phuongnam);
        minhAnh = userRepository.save(user("minhanh@example.com", "12345678", "Trần Minh Anh",
                Role.CANDIDATE, UserStatus.ACTIVE, null));
        User long_ = userRepository.save(user("hoanglong@example.com", "12345678", "Nguyễn Hoàng Long",
                Role.CANDIDATE, UserStatus.ACTIVE, null));
        User mai = userRepository.save(user("ngocmai@example.com", "12345678", "Võ Ngọc Mai",
                Role.CANDIDATE, UserStatus.ACTIVE, null));
        User nam = userRepository.save(user("nhatnam@example.com", "12345678", "Hoàng Nhật Nam",
                Role.CANDIDATE, UserStatus.ACTIVE, null));
        userRepository.save(user("quocbao@example.com", "12345678", "Đặng Quốc Bảo",
                Role.CANDIDATE, UserStatus.LOCKED, null));
        profileRepository.save(profile(minhAnh, "Lập trình viên Front-end", "09xx xxx 123",
                "Lập trình viên Front-end 3 năm kinh nghiệm với ReactJS/TypeScript, thích làm sản phẩm nhỏ nhưng chỉn chu.",
                "2023 – nay · Lập trình viên Front-end tại một công ty product nhỏ\n- Xây dựng giao diện bằng ReactJS và TypeScript\n- Phối hợp với design team hoàn thiện design system",
                "2019 – 2023 · Đại học Công nghệ thông tin\nChuyên ngành Kỹ thuật phần mềm",
                "ReactJS, TypeScript, Figma, Git"));
        profileRepository.findByUser(minhAnh).ifPresent(p -> p.setExperienceYears(3));
        profileRepository.save(profile(long_, "Lập trình viên Back-end", "09xx xxx 456",
                "Back-end developer 4 năm kinh nghiệm với Node.js/NestJS và PostgreSQL.",
                "2021 – nay · Back-end Developer\n- Thiết kế API cho hệ thống logistics\n- Tối ưu truy vấn, viết test tự động",
                "2015 – 2019 · Đại học Bách khoa",
                "Node.js, NestJS, PostgreSQL, Docker"));
        profileRepository.findByUser(long_).ifPresent(p -> p.setExperienceYears(4));
        profileRepository.save(profile(mai, "Thực tập sinh Phân tích dữ liệu", "09xx xxx 789",
                "Sinh viên năm 4 ngành Khoa học dữ liệu, tìm vị trí thực tập 6 tháng.",
                "2025 · Thành viên CLB phân tích dữ liệu trường\n- Làm sạch và trực quan hóa dữ liệu cuộc thi",
                "2022 – nay · Đại học Khoa học Tự nhiên",
                "SQL, Python, Power BI"));
        profileRepository.findByUser(mai).ifPresent(p -> p.setExperienceYears(1));
        profileRepository.save(profile(nam, "Kỹ sư DevOps", "09xx xxx 321",
                "3 năm kinh nghiệm vận hành hệ thống, quen Docker/Kubernetes và CI/CD.",
                "2022 – nay · DevOps Engineer\n- Vận hành CI/CD cho 20+ service\n- On-call và xử lý sự cố",
                "2018 – 2022 · Đại học FPT",
                "Docker, Kubernetes, GitHub Actions"));
        profileRepository.findByUser(nam).ifPresent(p -> p.setExperienceYears(3));
    }
    private User user(String email, String rawPassword, String fullName, Role role, UserStatus status, Company company) {
        User u = new User(email.toLowerCase(), passwordEncoder.encode(rawPassword), fullName, role);
        u.setStatus(status);
        u.setCompany(company);
        u.setEmailVerified(true);
        u.setEmailVerifiedAt(LocalDateTime.now());
        u.setCompanyMembershipStatus(company == null ? CompanyMembershipStatus.NONE : CompanyMembershipStatus.OWNER);
        u.setCompanyMemberRole(company == null ? null : CompanyMemberRole.OWNER);
        return u;
    }
    private void assignOwner(User user, Company company) {
        user.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        company.setOwner(user);
        companyRepository.save(company);
        userRepository.save(user);
    }
    private CandidateProfile profile(User user, String title, String phone, String summary,
                                     String experience, String education, String skills) {
        CandidateProfile p = new CandidateProfile(user);
        p.setTitle(title);
        p.setPhone(phone);
        p.setSummary(summary);
        p.setExperience(experience);
        p.setEducation(education);
        p.setSkills(skills);
        p.setOnboardingCompleted(true);
        return p;
    }
    private void seedJobs() {
        jobRepository.save(job(songsai, "Lập trình viên Front-end (ReactJS)", "Công nghệ thông tin",
                "TP. Hồ Chí Minh", EmploymentType.FULL_TIME, JobLevel.STAFF, 18, 28, true, 2,
                LocalDate.now().plusDays(12), "ReactJS, TypeScript, Hybrid", JobStatus.ACTIVE,
                lines("- Xây dựng giao diện cho các sản phẩm web của khách hàng Nhật Bản và Việt Nam.",
                        "- Phối hợp với designer để chuyển thiết kế từ Figma thành giao diện chạy được.",
                        "- Tham gia review code chéo cùng nhóm 6 người."),
                lines("- 1+ năm kinh nghiệm với ReactJS, hiểu rõ JavaScript ES6+.",
                        "- Biết dùng Git trong công việc hằng ngày.",
                        "- Đọc hiểu tài liệu tiếng Anh kỹ thuật."),
                lines("- Làm hybrid 2 ngày/tuần tại văn phòng.", "- Ngân sách học tập 5 triệu/năm.",
                        "- Bảo hiểm sức khỏe cho nhân viên chính thức.")));
        jobRepository.save(job(may, "Chuyên viên Thiết kế UI/UX", "Thiết kế & Sáng tạo",
                "TP. Hồ Chí Minh", EmploymentType.HYBRID, JobLevel.SPECIALIST, 15, 22, true, 1,
                LocalDate.now().plusDays(17), "Figma, Design System, UI/UX", JobStatus.ACTIVE,
                lines("- Thiết kế giao diện web và app cho dự án của khách hàng trong nhiều ngành.",
                        "- Xây dựng và duy trì design system dùng chung của studio.",
                        "- Trình bày phương án với khách hàng trong các buổi review."),
                lines("- Portfolio thể hiện ít nhất 3 dự án thực tế.", "- Thành thạo Figma, biết Auto Layout và Component.",
                        "- Có quan điểm về typography và accessibility."),
                lines("- Mỗi năm tham gia 1 workshop chuyên môn có trả phí.", "- Thiết bị làm việc: màn hình màu chuẩn.",
                        "- 12 ngày phép + nghỉ sinh nhật.")));
        jobRepository.save(job(annhien, "Barista (Ca sáng)", "Du lịch & Nhà hàng",
                "Đà Nẵng", EmploymentType.FULL_TIME, JobLevel.STAFF, 7, 9, false, 3,
                LocalDate.now().plusDays(27), "Ca sáng 6h–14h, Đào tạo tại chỗ", JobStatus.ACTIVE,
                lines("- Pha chế cà phê máy và pour-over theo công thức của quán.", "- Chuẩn bị quầy và nguyên liệu cho ca sáng.",
                        "- Trò chuyện với khách quen — đây là một phần của công việc."),
                lines("- Ưu tiên có 6 tháng kinh nghiệm, chưa có sẽ được đào tạo 2 tuần.", "- Sức khỏe tốt, đi làm đúng ca.",
                        "- Yêu thích cà phê đặc sản thật sự."),
                lines("- Ca sáng kết thúc 14h — còn nguyên buổi chiều.", "- Hai buổi đào tạo cảm quan cà phê mỗi năm.",
                        "- Ăn trưa tại quán miễn phí.")));
        jobRepository.save(job(thaomoc, "Kế toán tổng hợp", "Tài chính & Kế toán",
                "Bình Dương", EmploymentType.FULL_TIME, JobLevel.STAFF, 12, 16, false, 7,
                LocalDate.now().plusDays(15), "Có xe đưa đón từ HCM", JobStatus.ACTIVE,
                lines("- Thực hiện công tác kế toán tổng hợp tại nhà máy.", "- Lập báo cáo thuế và báo cáo nội bộ định kỳ.",
                        "- Phối hợp với kiểm toán trong các kỳ kiểm tra."),
                lines("- Tốt nghiệp Kế toán/Kiểm toán, 2+ năm kinh nghiệm.", "- Sử dụng thành thạo phần mềm kế toán MISA.",
                        "- Ưu tiên ứng viên chuyển từ HCM (có xe đưa đón)."),
                lines("- Xe đưa đón từ TP. Hồ Chí Minh.", "- Thưởng KPI 2 lần/năm.", "- Bữa trưa tại nhà máy.")));
        jobRepository.save(job(nhaxuan, "Giáo viên Tiếng Anh (IELTS)", "Giáo dục & Đào tạo",
                "Hà Nội", EmploymentType.FULL_TIME, JobLevel.SPECIALIST, 15, 25, true, 4,
                LocalDate.now().plusDays(25), "IELTS 6.5+, Lớp nhỏ", JobStatus.ACTIVE,
                lines("- Giảng dạy lớp IELTS 5.0–7.0, sĩ số tối đa 10 học viên.", "- Biên soạn tài liệu bổ trợ theo giáo trình của trung tâm.",
                        "- Họp phụ huynh định kỳ 2 tháng/lần."),
                lines("- IELTS 7.0+ (hoặc tương đương), có chứng chỉ giảng dạy là lợi thế.", "- Có 1+ năm kinh nghiệm giảng dạy.",
                        "- Yêu thích làm việc với học sinh cấp 2–3."),
                lines("- Trợ giảng cho mỗi lớp.", "- Ngân sách nâng band cá nhân mỗi năm.", "- Nghỉ hè 3 tuần có lương.")));
        jobRepository.save(job(medcare, "Điều dưỡng viên", "Y tế & Sức khỏe",
                "TP. Hồ Chí Minh", EmploymentType.FULL_TIME, JobLevel.STAFF, 10, 14, false, 6,
                LocalDate.now().plusDays(19), "Có ca đêm luân phiên", JobStatus.ACTIVE,
                lines("- Chăm sóc người bệnh theo phân công của bác sĩ.", "- Thực hiện kỹ thuật điều dưỡng cơ bản tại khoa khám.",
                        "- Ghi chép và bàn giao ca đầy đủ."),
                lines("- Tốt nghiệp Cao đẳng/Đại học Điều dưỡng.", "- Có chứng chỉ hành nghề hoặc đang hoàn thiện.",
                        "- Trung thực, cẩn thận, chịu được áp lực ca trực."),
                lines("- Phụ cấp ca đêm và làm thêm.", "- Khám sức khỏe định kỳ miễn phí cho nhân viên.",
                        "- Đồng phục và bữa ăn ca.")));
        jobRepository.save(job(may, "Chuyên viên Marketing Nội dung", "Marketing & Truyền thông",
                "TP. Hồ Chí Minh", EmploymentType.HYBRID, JobLevel.SPECIALIST, 12, 18, true, 2,
                LocalDate.now().plusDays(9), "Viết là chính, Hybrid 3 ngày", JobStatus.ACTIVE,
                lines("- Viết bài cho chuyên mục nghề nghiệp và case study dự án của studio.",
                        "- Lên kế hoạch nội dung tháng cùng nhóm 3 người.", "- Phỏng vấn nhân vật cho các bài câu chuyện nghề."),
                lines("- Có portfolio bài viết — gửi kèm khi ứng tuyển.", "- Viết tiếng Việt tốt, phân biệt được giọng kể và giọng quảng cáo.",
                        "- Tò mò với nhiều ngành nghề khác nhau."),
                lines("- Hybrid 3 ngày làm xa, 2 ngày tại studio.", "- Tham gia trực tiếp các buổi phỏng vấn nhân vật.",
                        "- Sách và khóa học được duyệt theo quý.")));
        jobRepository.save(job(phuongnam, "Nhân viên Điều phối Vận tải", "Logistics & Vận tải",
                "TP. Hồ Chí Minh", EmploymentType.FULL_TIME, JobLevel.STAFF, 10, 13, false, 9,
                LocalDate.now().plusDays(13), "Làm theo ca, Có kinh nghiệm là lợi thế", JobStatus.ACTIVE,
                lines("- Điều phối xe và đơn hàng trên hệ thống vận tải nội bộ.", "- Theo dõi tiến độ giao hàng, xử lý tình huống phát sinh.",
                        "- Trao đổi với tài xế và khách hàng qua điện thoại/hệ thống."),
                lines("- Tốt nghiệp THPT trở lên; ưu tiên ngành Logistics.", "- Thành thạo Excel cơ bản.",
                        "- Điềm tĩnh, chịu được áp lực giờ cao điểm."),
                lines("- Phụ cấp ca và cơm trưa.", "- Học phí các chứng chỉ logistics được hỗ trợ 50%.",
                        "- Lộ trình lên điều phối cấp cao trong 2 năm.")));
        jobRepository.save(job(songsai, "Thực tập sinh Phân tích Dữ liệu", "Công nghệ thông tin",
                "TP. Hồ Chí Minh", EmploymentType.INTERNSHIP, JobLevel.INTERN, 4, 6, false, 1,
                LocalDate.now().plusDays(7), "6 tháng, Có mentor", JobStatus.ACTIVE,
                lines("- Hỗ trợ nhóm dữ liệu làm sạch và trực quan hóa dữ liệu dự án.", "- Viết truy vấn SQL theo yêu cầu phân tích.",
                        "- Tổng hợp báo cáo tuần cho quản lý dự án."),
                lines("- Sinh viên năm 3–4 hoặc mới tốt nghiệp CNTT/Kinh tế lượng.", "- Biết SQL cơ bản; Python là lợi thế.",
                        "- Cam kết tối thiểu 4 ngày/tuần trong 6 tháng."),
                lines("- Mentor 1-1 hằng tuần.", "- Trợ cấp 4–6 triệu/tháng.", "- Cơ hội nhận offer chính thức sau kỳ thực tập.")));
        jobRepository.save(job(annhien, "Quản lý Cửa hàng", "Du lịch & Nhà hàng",
                "Đà Nẵng", EmploymentType.FULL_TIME, JobLevel.LEAD, 14, 18, false, 12,
                LocalDate.now().plusDays(17), "Quản lý 1 chi nhánh, Thưởng doanh số", JobStatus.ACTIVE,
                lines("- Quản lý vận hành một chi nhánh: nhân sự, chất lượng, tồn kho.", "- Lập lịch ca cho 8–10 nhân viên.",
                        "- Đề xuất cải tiến trải nghiệm khách hàng."),
                lines("- 2+ năm kinh nghiệm F&B, từng quản lý nhóm 5+ người.", "- Hiểu về kiểm soát chi phí và tồn kho.",
                        "- Sẵn sàng làm cuối tuần."),
                lines("- Thưởng theo doanh số chi nhánh.", "- Khóa học quản lý F&B do công ty tài trợ.",
                        "- Được đề xuất mở chi nhánh mới.")));
        jobRepository.save(job(thaomoc, "Chuyên viên Tuyển dụng (HR)", "Nhân sự & Hành chính",
                "Bình Dương", EmploymentType.FULL_TIME, JobLevel.SPECIALIST, 11, 15, false, 8,
                LocalDate.now().plusDays(21), "Tuyển dụng khối nhà máy", JobStatus.ACTIVE,
                lines("- Tuyển dụng các vị trí vận hành nhà máy và văn phòng.", "- Tổ chức buổi giới thiệu nghề cho sinh viên địa phương.",
                        "- Quản lý dữ liệu ứng viên trên hệ thống."),
                lines("- 1+ năm kinh nghiệm tuyển dụng, ưu tiên tuyển khối sản xuất.", "- Giao tiếp tốt, kiên nhẫn.",
                        "- Đi lại giữa HCM và nhà máy Bình Dương theo lịch."),
                lines("- Xe đưa đón hằng ngày.", "- Thưởng tuyển dụng theo tháng.", "- Lộ trình lên Trưởng nhóm trong 2 năm.")));
        jobRepository.save(job(songsai, "Lập trình viên Back-end (Node.js)", "Công nghệ thông tin",
                "Remote", EmploymentType.REMOTE, JobLevel.SPECIALIST, 20, 32, true, 3,
                LocalDate.now().plusDays(15), "Remote 100%, Node.js", JobStatus.PENDING_APPROVAL,
                lines("- Thiết kế API và dịch vụ back-end cho hệ thống logistics của khách hàng.", "- Tối ưu truy vấn khi hệ thống tăng tải.",
                        "- Viết tài liệu API và tham gia on-call luân phiên."),
                lines("- 2+ năm với Node.js/NestJS và PostgreSQL.", "- Hiểu về Docker và CI/CD.", "- Có kinh nghiệm viết test."),
                lines("- Làm việc từ xa hoàn toàn.", "- Ngân sách thiết bị 25 triệu khi nhận việc.", "- Bảo hiểm sức khỏe cho cả gia đình.")));
        jobRepository.save(job(may, "Thiết kế Đồ họa (Junior)", "Thiết kế & Sáng tạo",
                "TP. Hồ Chí Minh", EmploymentType.FULL_TIME, JobLevel.FRESHER, 9, 12, false, 5,
                LocalDate.now().plusDays(27), "Nhận mới tốt nghiệp", JobStatus.ACTIVE,
                lines("- Thiết kế ấn phẩm mạng xã hội và bộ nhận diện nhỏ cho khách hàng.", "- Chỉnh sửa ảnh và dựng layout theo hướng dẫn art director.",
                        "- Học cọ sát bản in tại xưởng in đối tác."),
                lines("- Tốt nghiệp ngành thiết kế hoặc tự học có portfolio.", "- Thành thạo Illustrator, Photoshop.",
                        "- Cầu tiến, nhận feedback tốt."),
                lines("- Được kèm cặp trực tiếp bởi art director 6 tháng đầu.", "- Tham gia quy trình in thực tế.",
                        "- Xem xét tăng lương sau 6 tháng.")));
        jobRepository.save(job(thaomoc, "Chuyên viên Kiểm soát Chất lượng (QA/QC)", "Sản xuất & Kiểm soát chất lượng",
                "Bình Dương", EmploymentType.FULL_TIME, JobLevel.STAFF, 11, 15, false, 10,
                LocalDate.now().plusDays(23), "Nhà máy, Tiêu chuẩn HACCP", JobStatus.ACTIVE,
                lines("- Kiểm tra nguyên liệu đầu vào và thành phẩm theo tiêu chuẩn HACCP.", "- Ghi chép nhật ký chất lượng và xử lý hàng không đạt.",
                        "- Tham gia đánh giá nhà cung cấp định kỳ."),
                lines("- Tốt nghiệp Công nghệ thực phẩm hoặc tương đương.", "- Hiểu biết HACCP/ISO 22000.",
                        "- Cẩn thận, trung thực, quen môi trường nhà máy."),
                lines("- Xe đưa đón từ TP.HCM.", "- Đào tạo chứng nhận nội bộ về HACCP.", "- Thưởng chuyên cần và sáng kiến.")));
    }
    private Job job(Company company, String title, String industry, String location,
                    EmploymentType type, JobLevel level, Integer salaryMin, Integer salaryMax,
                    boolean featured, int daysAgo, LocalDate deadline, String tags, JobStatus status,
                    String description, String requirements, String benefits) {
        Job j = new Job();
        j.setCompany(company);
        j.setTitle(title);
        j.setIndustry(industry);
        j.setLocation(location);
        j.setEmploymentType(type);
        j.setLevel(level);
        j.setSalaryMin(salaryMin);
        j.setSalaryMax(salaryMax);
        j.setFeatured(featured);
        j.setDeadline(deadline);
        j.setTags(tags);
        j.setStatus(status);
        j.setDescription(description);
        j.setRequirements(requirements);
        j.setBenefits(benefits);
        j.setPostedAt(LocalDateTime.now().minusDays(daysAgo));
        User owner = ownerOf(company);
        if (company == null || !company.isVerified() || owner == null || owner.getStatus() != UserStatus.ACTIVE
                || !owner.isEmailVerified() || owner.getCompanyMembershipStatus() != CompanyMembershipStatus.OWNER
                || owner.getEffectiveCompanyMemberRole() != CompanyMemberRole.OWNER) {
            throw new IllegalStateException("Seed job không hợp lệ: công ty/người tạo chưa đủ điều kiện: " + (company == null ? "null" : company.getName()));
        }
        j.setCreatedBy(owner);
        return j;
    }
    private User ownerOf(Company company) {
        if (company == songsai) {
            return employerSongcai;
        }
        if (company == may) {
            return employerMay;
        }
        if (company == annhien) {
            return employerAnNhien;
        }
        if (company == thaomoc) {
            return employerThaoMoc;
        }
        if (company == binhminh) {
            return employerBinhMinh;
        }
        if (company == nhaxuan) {
            return employerNhaXuan;
        }
        if (company == medcare) {
            return employerMedCare;
        }
        if (company == phuongnam) {
            return employerPhuongNam;
        }
        return null;
    }
    private void seedStories() {
        storyRepository.save(story("story-1.jpg", "Câu chuyện nghề · Lập trình",
                "Minh Quân và buổi sáng không có deadline",
                "Từ bỏ nhịp sống gấp gáp ở công ty outsourcing, Quân chuyển sang một nhóm product nhỏ. Điều thay đổi lớn nhất không phải lương, mà là cách cậu bắt đầu một ngày.",
                LocalDate.of(2026, 9, 24), 7, true,
                para("Quân đặt laptop xuống trước, rồi mới rót cà phê. Mất khoảng bảy phút đầu tiên của buổi sáng để đọc lại những gì mình đã viết hôm trước — một thói quen cậu mang từ hồi còn làm outsourcing và không bỏ được.",
                        "Hai năm trước, ngày của Quân bắt đầu bằng standup 9 giờ, kết thúc bằng mẩu ticket cuối cùng lúc 8 giờ tối. Cậu nói mình học được nhiều, nhưng không nhớ nổi buổi sáng nào căng thẳng ấy đã tạo ra sản phẩm gì.",
                        "Ở nhóm mới, mỗi người được giữ một phần việc từ đầu đến cuối. Nghe thì nhỏ, nhưng đó là lý do đã giữ chân cậu: được nhìn thấy thứ mình làm chạy trong tay người dùng.",
                        "Tất nhiên không phải mọi thứ đều êm. Lương khởi điểm thấp hơn mức cũ gần 20%. Cậu bù lại bằng cách dành buổi chiều thứ sáu cho mã nguồn mở, và tự thấy mình viết code sạch hơn sau mỗi tháng.")));
        storyRepository.save(story("story-2.jpg", "Câu chuyện nghề · Kinh doanh",
                "Hợp đồng thuê mặt bằng và giấc mơ 30 mét vuông",
                "Chị Hạnh mở quán cà phê nhỏ nhất trong chuỗi của mình vào năm 28 tuổi. Bài học đầu tiên không đến từ máy pha, mà từ trang thứ ba của hợp đồng thuê nhà.",
                LocalDate.of(2026, 9, 18), 9, false,
                para("Quán đầu tiên của chị Hạnh rộng 30 mét vuông, nằm trong con hẻm gần cầu Rồng. Ngày khai trương, chị mời đúng mười lăm người — vừa đủ để đứng mà không chen.",
                        "Chị kể, sai lầm tốn kém nhất là không đọc kỹ điều khoản tăng giá thuê. Năm thứ ba, giá thuê tăng 30% theo phụ lục, trong khi doanh thu chỉ tăng 12%. Chị mất đúng nửa năm để đàm phán lại.",
                        "Nhưng bài học giắt túi: mọi con số trong hợp đồng đều phải quy về chi phí mỗi ly cà phê. Khi đọc như vậy, chị nhận ra mình đã bán 1.500 ly mỗi tháng chỉ để trả tiền nhà.",
                        "Giờ chuỗi của chị có ba chi nhánh. Chị vẫn là người đứng quầy vào sáng chủ nhật, vì chị nói: người chủ phải nghe được khách nói gì.")));
        storyRepository.save(story("story-3.jpg", "Câu chuyện nghề · Thiết kế",
                "Làm thiết kế 5 năm, tôi học lại cách nhìn",
                "Thu Trang từng nghĩ mình đã biết đủ về lưới và chữ. Cho đến khi khách hàng nói: \"Cái này đẹp, nhưng người mua không hiểu nó là gì.\"",
                LocalDate.of(2026, 9, 11), 6, false,
                para("Ngày đầu làm nghề, Trang đoán cô sẽ sống bằng cảm hứng. Năm thứ tư, cô học được rằng nghề này sống bằng việc giải thích: vì sao logo đặt ở đây, vì sao chữ nghiêng 2 độ lại bán được hàng.",
                        "Cô làm ở studio nhỏ, mỗi dự án là một đội ba người. Có những tuần cô in tới bảy bản proof chỉ để kiểm tra màu xanh thủy tinh trên giấy kraft.",
                        "Thứ cô giữ lại sau tất cả là một cuốn sổ nhỏ ghi lại những câu phản hồi của khách — kể cả những câu khó nghe. \"Nó giống bản đồ lỗi của mình vậy,\" cô nói.")));
        storyRepository.save(story("interview-1.jpg", "Cẩm nang · Phỏng vấn",
                "Đi phỏng vấn như một cuộc trò chuyện, không phải kỳ thi",
                "Ba nhà tuyển dụng nói cùng một điều: họ nhớ ứng viên đặt câu hỏi ngược lại hơn ứng viên trả lời hoàn hảo.",
                LocalDate.of(2026, 9, 5), 5, false,
                para("Buổi phỏng vấn dở nhất thường bắt đầu bằng câu xin lỗi. Ứng viên nói mình hồi hộp, và người phỏng vấn cũng hồi hộp thay — vì cả hai đều biết mình đang đóng vai.",
                        "Theo ba quản lý đã phỏng vấn hơn 200 ứng viên cho Chuyện Nghề, điều làm họ nhớ nhất không phải bộ kỹ năng rực rỡ, mà là một câu hỏi ngược: \"Điều gì ở vị trí này làm anh/chị thấy khó nhất?\"",
                        "Câu hỏi đó đổi không khí căn phòng. Ứng viên không còn phải trả lời đúng — họ bắt đầu trò chuyện thật. Và người ra quyết định thường nhớ cái đó lâu hơn mọi con điểm.")));
        storyRepository.save(story("commute-1.jpg", "Phóng sự ảnh · Thành phố",
                "Sáu giờ sáng ở Sài Gòn, người đi làm bắt đầu ngày thế nào",
                "Một tuần đứng ở ba ngã tư quen thuộc, chúng tôi thử đếm xem một thành phố 9 triệu người bắt đầu guồng máy của nó bằng gì.",
                LocalDate.of(2026, 8, 29), 8, false,
                para("Ít ai nói chuyện ở ngã tư lúc 6 giờ. Ai cũng hướng về phía trước, nghe tai nghe, giữ khoảng cách vừa đủ. Đây là giờ cao điểm yên tĩnh nhất trong ngày.",
                        "Chúng tôi dừng ở ngã tư gần chợ Bến Thành, bắt chuyện với những người đến sớm 40 phút. Ba người, ba hoàn cảnh, cùng một câu trả lời khi được hỏi vì sao đi sớm: để giữ buổi sáng cho riêng mình.",
                        "Câu chuyện không nằm ở việc họ đi đâu. Nó nằm ở khoảng lặng trước khi ngày mở cửa.")));
        storyRepository.save(story("office-1.jpg", "Cẩm nang · Văn phòng",
                "Văn phòng tốt bắt đầu bằng những khoảng im lặng vừa đủ",
                "Không phải bàn bóng bàn, không phải bể cá. Những văn phòng khiến người ta muốn quay lại mỗi sáng thường có ba thứ rất nhỏ.",
                LocalDate.of(2026, 8, 21), 6, false,
                para("Thứ nhất là chỗ để xe không ngập — nghe buồn cười, nhưng đúng với riêng Sài Gòn. Thứ hai là một góc khuất đủ để nói một cuộc điện thoại riêng. Thứ ba là một người nhớ tên mọi người.",
                        "Mười hai buổi đi thăm văn phòng của các công ty đang tuyển gần đây, chúng tôi nhận ra: ngân sách ít hay nhiều không tương quan với mức độ được lòng nhân viên. Cách sắp xếp không gian mới là thứ nói nhiều nhất.")));
    }
    private Story story(String image, String kicker, String title, String excerpt,
                        LocalDate publishedAt, int minutes, boolean featured, String body) {
        Story s = new Story();
        s.setImage(image);
        s.setKicker(kicker);
        s.setTitle(title);
        s.setExcerpt(excerpt);
        s.setAuthor("Ban Biên tập");
        s.setPublishedAt(publishedAt);
        s.setMinutes(minutes);
        s.setFeatured(featured);
        s.setBody(body);
        return s;
    }
    private String para(String... paragraphs) {
        return String.join("\n\n", paragraphs);
    }
    private void seedApplications() {
        Job job01 = jobByContains("Front-end (ReactJS)");
        Job job02 = jobByContains("Thiết kế UI/UX");
        Job job08 = jobByContains("Marketing Nội dung");
        Job job10 = jobByContains("Thực tập sinh Phân tích Dữ liệu");
        Job designJunior = jobByContains("Thiết kế Đồ họa (Junior)");
        application(minhAnh, job01, ApplicationStatus.INTERVIEW, 4, "Em rất muốn tham gia nhóm sản phẩm của anh/chị.");
        application(minhAnh, job02, ApplicationStatus.SCREENING, 3, "Gửi kèm portfolio trong hồ sơ ạ.");
        application(minhAnh, designJunior, ApplicationStatus.SUBMITTED, 1, "Em gửi kèm portfolio UI và các sản phẩm thiết kế cá nhân.");
        application(minhAnh, job10, ApplicationStatus.REJECTED, 17, "");
        application(minhAnh, job08, ApplicationStatus.OFFER, 21, "Em có thể bắt đầu từ đầu tháng sau.");
        application(userRepository.findByEmail("hoanglong@example.com").orElseThrow(), job01,
                ApplicationStatus.SCREENING, 2, "Có kinh nghiệm NestJS, muốn chuyển sang sản phẩm front-end.");
        application(userRepository.findByEmail("ngocmai@example.com").orElseThrow(), job10,
                ApplicationStatus.SCREENING, 3, "Em cam kết được 5 ngày/tuần trong 6 tháng.");
        application(userRepository.findByEmail("nhatnam@example.com").orElseThrow(), job10,
                ApplicationStatus.SUBMITTED, 1, "");
        application(userRepository.findByEmail("nhatnam@example.com").orElseThrow(), job01,
                ApplicationStatus.REJECTED, 14, "");
    }
    private Application application(User candidate, Job job, ApplicationStatus status,
                                    int daysAgo, String note) {
        Application app = new Application();
        app.setJob(job);
        app.setCandidate(candidate);
        app.setStatus(status);
        app.setCoverNote(note);
        app.setSnapshotName(candidate.getFullName());
        profileRepository.findByUser(candidate).ifPresent(p -> {
            app.setSnapshotTitle(p.getTitle());
            app.setSnapshotEmail(candidate.getEmail());
            app.setSnapshotPhone(p.getPhone());
            app.setSnapshotSkills(p.getSkills());
            app.setSnapshotExperience(p.getExperience());
            app.setSnapshotExperienceYears(p.getExperienceYears());
            app.setSnapshotSummary(p.getSummary());
            app.setSnapshotEducation(p.getEducation());
            app.setSnapshotCvOriginalName(p.getCvOriginalName());
        });
        LocalDateTime t0 = LocalDateTime.now().minusDays(daysAgo);
        app.setAppliedAt(t0);
        app.setUpdatedAt(t0);
        ApplicationEvent e0 = new ApplicationEvent(ApplicationEvent.CODE_SUBMITTED, "Đã nộp đơn ứng tuyển", ApplicationEvent.EventState.CURRENT, t0);
        ApplicationEvent e1 = new ApplicationEvent(ApplicationEvent.CODE_SCREENING, "Nhà tuyển dụng xem hồ sơ", ApplicationEvent.EventState.NONE, null);
        ApplicationEvent e2 = new ApplicationEvent(ApplicationEvent.CODE_INTERVIEW, "Phỏng vấn", ApplicationEvent.EventState.NONE, null);
        ApplicationEvent e3 = new ApplicationEvent(ApplicationEvent.CODE_RESULT, "Kết quả cuối cùng", ApplicationEvent.EventState.NONE, null);
        app.addEvent(e0);
        app.addEvent(e1);
        app.addEvent(e2);
        app.addEvent(e3);
        switch (status) {
            case SCREENING -> {
                e0.setState(ApplicationEvent.EventState.DONE);
                e1.setState(ApplicationEvent.EventState.CURRENT);
                e1.setEventTime(t0.plusDays(1));
            }
            case INTERVIEW -> {
                e0.setState(ApplicationEvent.EventState.DONE);
                e1.setState(ApplicationEvent.EventState.DONE);
                e1.setEventTime(t0.plusDays(1));
                e2.setState(ApplicationEvent.EventState.CURRENT);
                e2.setEventTime(t0.plusDays(3));
            }
            case OFFER -> {
                e0.setState(ApplicationEvent.EventState.DONE);
                e1.setState(ApplicationEvent.EventState.DONE);
                e1.setEventTime(t0.plusDays(1));
                e2.setState(ApplicationEvent.EventState.DONE);
                e2.setEventTime(t0.plusDays(6));
                e3.setState(ApplicationEvent.EventState.CURRENT);
                e3.setEventTime(t0.plusDays(8));
                e3.setNote("Đề nghị làm việc");
            }
            case REJECTED -> {
                e0.setState(ApplicationEvent.EventState.DONE);
                e1.setState(ApplicationEvent.EventState.DONE);
                e1.setEventTime(t0.plusDays(1));
                e3.setState(ApplicationEvent.EventState.CURRENT);
                e3.setEventTime(t0.plusDays(5));
                e3.setNote("Chưa phù hợp — nhà tuyển dụng đã phản hồi");
            }
            default -> { }
        }
        return applicationRepository.save(app);
    }
    private void seedInterviewsAndOffers() {
        Job job01 = jobByContains("Front-end (ReactJS)");
        Job job08 = jobByContains("Marketing Nội dung");
        Application interviewApp = applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job01.getId(), minhAnh.getId()).orElse(null);
        if (interviewApp != null && interviewApp.getStatus() == ApplicationStatus.INTERVIEW && interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(interviewApp).isEmpty()) {
            Interview round1 = new Interview();
            round1.setApplication(interviewApp);
            round1.setRoundNumber(1);
            round1.setRoundTitle("Vòng HR / Screening");
            round1.setScheduledAt(LocalDateTime.now().minusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0));
            round1.setDurationMinutes(60);
            round1.setLocation("Văn phòng Sông Cái Digital — TP. Hồ Chí Minh");
            round1.setInterviewerUser(employerSongcai);
            round1.setInterviewer(employerSongcai.getFullName());
            round1.setNote("Trao đổi tổng quan kinh nghiệm và định hướng.");
            round1.setStatus(InterviewStatus.COMPLETED);
            round1.setResult("Đạt vòng HR.");
            interviewRepository.save(round1);
            Interview round2 = new Interview();
            round2.setApplication(interviewApp);
            round2.setRoundNumber(2);
            round2.setRoundTitle("Vòng kỹ thuật ReactJS");
            round2.setScheduledAt(LocalDateTime.now().minusDays(1).withHour(14).withMinute(0).withSecond(0).withNano(0));
            round2.setDurationMinutes(60);
            round2.setLocation("Văn phòng Sông Cái Digital — TP. Hồ Chí Minh");
            round2.setInterviewerUser(interviewerSongcai);
            round2.setInterviewer(interviewerSongcai.getFullName());
            round2.setNote("Chuẩn bị portfolio và trao đổi về kiến trúc ReactJS.");
            round2.setStatus(InterviewStatus.COMPLETED);
            round2.setResult("Đạt vòng kỹ thuật ReactJS.");
            interviewRepository.save(round2);
        }
        Application offerApp = applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job08.getId(), minhAnh.getId()).orElse(null);
        if (offerApp != null && offerApp.getStatus() == ApplicationStatus.OFFER) {
            if (interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(offerApp).isEmpty()) {
                Interview offerRound = new Interview();
                offerRound.setApplication(offerApp);
                offerRound.setRoundNumber(1);
                offerRound.setRoundTitle("Vòng phỏng vấn Marketing");
                offerRound.setScheduledAt(LocalDateTime.now().minusDays(5).withHour(14).withMinute(0).withSecond(0).withNano(0));
                offerRound.setDurationMinutes(60);
                offerRound.setLocation("Văn phòng Mây Studio — TP. Hồ Chí Minh");
                offerRound.setInterviewerUser(employerMay);
                offerRound.setInterviewer(employerMay.getFullName());
                offerRound.setNote("Trao đổi về portfolio nội dung và cách xây dựng kế hoạch marketing.");
                offerRound.setStatus(InterviewStatus.COMPLETED);
                offerRound.setResult("Đạt vòng phỏng vấn, đủ điều kiện nhận offer.");
                interviewRepository.save(offerRound);
            }
            Interview latestRound = interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(offerApp).orElse(null);
            if (latestRound != null && candidateEvaluationRepository.findByInterviewIdAndEvaluatorId(latestRound.getId(), employerMay.getId()).isEmpty()) {
                CandidateEvaluation evaluation = new CandidateEvaluation();
                evaluation.setApplication(offerApp);
                evaluation.setInterview(latestRound);
                evaluation.setEvaluator(employerMay);
                evaluation.setSkillScore(BigDecimal.valueOf(9));
                evaluation.setExperienceScore(BigDecimal.valueOf(9));
                evaluation.setTechnicalScore(BigDecimal.valueOf(8));
                evaluation.setInterviewScore(BigDecimal.valueOf(9));
                evaluation.setCultureFitScore(BigDecimal.valueOf(9));
                evaluation.setRecommendation(EvaluationRecommendation.HIRE);
                evaluation.setComments("Đạt vòng phỏng vấn Marketing và phù hợp để nhận offer.");
                candidateEvaluationRepository.save(evaluation);
            }
            if (offerRepository.findByApplication(offerApp).isEmpty()) {
                Offer offer = new Offer();
                offer.setApplication(offerApp);
                offer.setSalary(24);
                offer.setStartDate(LocalDate.now().plusDays(14));
                offer.setExpiresAt(LocalDateTime.now().plusDays(7));
                offer.setBenefits("Bảo hiểm sức khỏe, 12 ngày phép, ngân sách học tập 5 triệu/năm.");
                offer.setContractType("Full-time · thử việc 2 tháng");
                offer.setNote("Có thể bắt đầu từ đầu tháng sau.");
                offer.setStatus(OfferStatus.PENDING);
                offerRepository.save(offer);
            }
        }
    }
    private void seedAtsCandidateFeatures() {
        Job frontEnd = jobByContains("Front-end (ReactJS)");
        Application minhApp = applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(frontEnd.getId(), minhAnh.getId()).orElse(null);
        Application longApp = applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(frontEnd.getId(),
                userRepository.findByEmail("hoanglong@example.com").orElseThrow().getId()).orElse(null);
        if (minhApp != null) {
            minhApp.setShortlisted(true);
            minhApp.setFavorite(true);
        }
        if (longApp != null) {
            longApp.setShortlisted(true);
        }
        if (minhApp != null) {
            java.util.List<Interview> minhRounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(minhApp);
            if (!minhRounds.isEmpty() && candidateEvaluationRepository.findByInterviewIdAndEvaluatorId(minhRounds.get(0).getId(), employerSongcai.getId()).isEmpty()) {
                CandidateEvaluation evaluation = new CandidateEvaluation();
                evaluation.setApplication(minhApp);
                evaluation.setInterview(minhRounds.get(0));
                evaluation.setEvaluator(employerSongcai);
                evaluation.setSkillScore(BigDecimal.valueOf(9));
                evaluation.setExperienceScore(BigDecimal.valueOf(8));
                evaluation.setTechnicalScore(BigDecimal.valueOf(9));
                evaluation.setInterviewScore(BigDecimal.valueOf(8));
                evaluation.setCultureFitScore(BigDecimal.valueOf(9));
                evaluation.setRecommendation(EvaluationRecommendation.HIRE);
                evaluation.setComments("Vòng HR: nắm chắc nền tảng, phù hợp để đi tiếp.");
                candidateEvaluationRepository.save(evaluation);
            }
            if (minhRounds.size() > 1) {
                Interview round2 = minhRounds.get(1);
                saveHireEvaluationIfMissing(minhApp, round2, interviewerSongcai,
                        "Vòng kỹ thuật: nắm vững ReactJS, tư duy giải quyết vấn đề tốt, đề xuất nhận.");
                saveHireEvaluationIfMissing(minhApp, round2, employerSongcai,
                        "Đồng ý với đánh giá của interviewer, phù hợp để gửi offer.");
            }
        }
        if (minhApp != null && companyTalentPoolRepository.findByCompanyIdAndCandidateId(songsai.getId(), minhAnh.getId()).isEmpty()) {
            CompanyTalentPoolEntry entry = new CompanyTalentPoolEntry();
            entry.setCompany(songsai);
            entry.setCandidate(minhAnh);
            entry.setNote("Tiềm năng cho các vị trí Front-end/Product trong tương lai.");
            companyTalentPoolRepository.save(entry);
        }
    }
    private void saveHireEvaluationIfMissing(Application app, Interview interview, User evaluator, String comments) {
        if (app == null || interview == null || evaluator == null) return;
        if (candidateEvaluationRepository.findByInterviewIdAndEvaluatorId(interview.getId(), evaluator.getId()).isPresent()) return;
        CandidateEvaluation evaluation = new CandidateEvaluation();
        evaluation.setApplication(app);
        evaluation.setInterview(interview);
        evaluation.setEvaluator(evaluator);
        evaluation.setSkillScore(BigDecimal.valueOf(9));
        evaluation.setExperienceScore(BigDecimal.valueOf(8));
        evaluation.setTechnicalScore(BigDecimal.valueOf(9));
        evaluation.setInterviewScore(BigDecimal.valueOf(8));
        evaluation.setCultureFitScore(BigDecimal.valueOf(9));
        evaluation.setRecommendation(EvaluationRecommendation.HIRE);
        evaluation.setComments(comments);
        candidateEvaluationRepository.save(evaluation);
    }

    /**
     * Vá dữ liệu demo của minhanh@example.com (Front-end ReactJS) trên DB đã tồn tại để test được luồng Offer:
     * hai vòng phỏng vấn COMPLETED, mỗi vòng có scorecard HIRE của HR và của interviewer được phân công.
     * Chỉ chạy khi vòng 2 là vòng mới nhất và chưa COMPLETED, nên không đè lên dữ liệu bạn tự tạo khi test
     * (vd. vòng 3), và chạy lại nhiều lần cũng không thay đổi gì.
     */
    private void repairMinhAnhOfferScenario() {
        User minh = userRepository.findByEmail("minhanh@example.com").orElse(null);
        User hr = userRepository.findByEmail("hr@songcai.example.com").orElse(null);
        User interviewer = userRepository.findByEmail("interviewer@songcai.example.com").orElse(null);
        Job job01 = jobRepository.findAll().stream()
                .filter(j -> j.getTitle() != null && j.getTitle().contains("Front-end (ReactJS)"))
                .findFirst().orElse(null);
        if (minh == null || hr == null || interviewer == null || job01 == null) return;
        Application app = applicationRepository.findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job01.getId(), minh.getId()).orElse(null);
        if (app == null || app.getStatus() != ApplicationStatus.INTERVIEW) return;

        java.util.List<Interview> rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app);
        if (rounds.size() != 2) return;
        Interview round1 = rounds.get(0);
        Interview round2 = rounds.get(1);
        if (round1.getRoundNumber() != 1 || round2.getRoundNumber() != 2) return;
        if (round2.getStatus() == InterviewStatus.COMPLETED) return;

        LocalDateTime now = LocalDateTime.now();
        completeDemoRound(round1, now.minusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0),
                "Đạt vòng HR.", hr);
        completeDemoRound(round2, now.minusDays(1).withHour(14).withMinute(0).withSecond(0).withNano(0),
                "Đạt vòng kỹ thuật ReactJS.", interviewer);

        saveHireEvaluationIfMissing(app, round1, hr, "Vòng HR: nắm chắc nền tảng, phù hợp để đi tiếp.");
        User round2Interviewer = round2.getInterviewerUser();
        saveHireEvaluationIfMissing(app, round2, round2Interviewer, "Vòng kỹ thuật: nắm vững ReactJS, đề xuất nhận.");
        saveHireEvaluationIfMissing(app, round2, hr, "Đồng ý với đánh giá của interviewer, phù hợp để gửi offer.");
        log.info("Đã vá dữ liệu demo: minhanh@example.com hoàn thành 2 vòng phỏng vấn và đủ scorecard HIRE, sẵn sàng gửi offer.");
    }

    private void completeDemoRound(Interview round, LocalDateTime scheduledAt, String result, User defaultInterviewer) {
        LocalDateTime now = LocalDateTime.now();
        if (round.getScheduledAt() == null || round.getScheduledAt().isAfter(now.minusHours(3))) {
            round.setScheduledAt(scheduledAt);
        }
        if (round.getInterviewerUser() == null) {
            round.setInterviewerUser(defaultInterviewer);
            round.setInterviewer(defaultInterviewer.getFullName());
        }
        round.setStatus(InterviewStatus.COMPLETED);
        round.setResult(result);
        round.setCandidateRespondedAt(round.getScheduledAt().minusDays(1));
        round.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        round.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");
        round.setRescheduleRequestedAt(null);
        round.setRequestedScheduledAt(null);
        round.setRescheduleReason(null);
        round.setUpdatedAt(now);
        interviewRepository.save(round);
    }
    /**
     * Đưa dữ liệu demo test offer về trạng thái ban đầu mà KHÔNG phải xóa database:
     * - Minh Anh (Front-end ReactJS), Hoàng Hữu Nam và Võ Ngọc Mai (Thực tập sinh Phân tích Dữ liệu):
     *   xóa Offer, đưa đơn về bước INTERVIEW (2 vòng đã hoàn thành + scorecard HIRE được bổ sung lại ở bước seed sau);
     * - hai tin tương ứng đang CLOSED (do đủ headcount) được mở lại ACTIVE.
     * Chỉ chạm vào đúng 3 đơn trên; các đơn/ứng viên khác giữ nguyên.
     * Nhớ tắt cờ sau khi dùng, nếu không mỗi lần khởi động app sẽ reset lại.
     */
    private void resetOfferTestScenarios() {
        User hr = userRepository.findByEmail("hr@songcai.example.com").orElse(null);
        if (hr == null) return;
        String[][] targets = {
                {"minhanh@example.com", "Front-end (ReactJS)"},
                {"belobi1415@flakeian.com", "Thực tập sinh Phân tích Dữ liệu"},
                {"ngocmai@example.com", "Thực tập sinh Phân tích Dữ liệu"}
        };
        java.util.Set<Long> reopened = new java.util.HashSet<>();
        for (String[] t : targets) {
            User candidate = userRepository.findByEmail(t[0]).orElse(null);
            Job job = jobRepository.findAll().stream()
                    .filter(j -> j.getTitle() != null && j.getTitle().contains(t[1]))
                    .findFirst().orElse(null);
            if (candidate == null || job == null) {
                log.warn("Reset bỏ qua {}: không tìm thấy {}.", t[0], candidate == null ? "tài khoản" : "tin '" + t[1] + "'");
                continue;
            }
            if (reopened.add(job.getId())) {
                if (job.getStatus() == JobStatus.CLOSED) job.setStatus(JobStatus.ACTIVE);
                if (job.getDeadline() != null && job.getDeadline().isBefore(LocalDate.now())) {
                    job.setDeadline(LocalDate.now().plusDays(30));
                }
                jobRepository.save(job);
            }
            Application app = applicationRepository
                    .findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job.getId(), candidate.getId()).orElse(null);
            if (app == null) {
                log.warn("Reset bỏ qua {}: chưa có đơn ứng tuyển vào tin '{}'.", t[0], t[1]);
                continue;
            }
            // Chỉ reset khi đơn đã đi qua bước Offer; đơn chưa tới đó (vd. còn SCREENING) để các hàm seed xử lý.
            ApplicationStatus from = app.getStatus();
            boolean pastInterview = from == ApplicationStatus.OFFER || from == ApplicationStatus.ACCEPTED
                    || from == ApplicationStatus.REJECTED || from == ApplicationStatus.WITHDRAWN;
            Offer offer = app.getOffer();
            if (!pastInterview && offer == null) {
                log.info("Reset bỏ qua đơn #{} của {}: đang ở {} và chưa có offer, không cần reset.", app.getId(), t[0], from);
                continue;
            }
            if (offer != null) {
                app.setOffer(null);
                offerRepository.delete(offer);
            }
            LocalDateTime now = LocalDateTime.now();
            app.setStatus(ApplicationStatus.INTERVIEW);
            app.setRejectionReason(null);
            app.setUpdatedAt(now);
            for (ApplicationEvent e : app.getEvents()) {
                String code = e.getMilestoneCode();
                if (ApplicationEvent.CODE_SUBMITTED.equals(code) || ApplicationEvent.CODE_SCREENING.equals(code)) {
                    e.setState(ApplicationEvent.EventState.DONE);
                } else if (ApplicationEvent.CODE_INTERVIEW.equals(code)) {
                    e.setState(ApplicationEvent.EventState.CURRENT);
                    e.setEventTime(now);
                } else if (ApplicationEvent.CODE_RESULT.equals(code)) {
                    e.setState(ApplicationEvent.EventState.NONE);
                    e.setEventTime(null);
                    e.setNote(null);
                }
            }
            applicationRepository.save(app);
            if (from != ApplicationStatus.INTERVIEW) {
                statusHistoryRepository.save(new ApplicationStatusHistory(app, from, ApplicationStatus.INTERVIEW, hr, now,
                        "Demo reset: đưa đơn về bước Phỏng vấn để test lại offer"));
            }
            log.info("Đã reset đơn #{} của {} về bước Phỏng vấn (trước đó: {}).", app.getId(), t[0], from);
        }
    }

    /** Hoàng Hữu Nam (belobi1415@flakeian.com): tự đăng ký qua giao diện hoặc được tạo mới nếu chưa có. */
    private void seedNamOfferScenario() {
        seedInterviewPassedScenario("belobi1415@flakeian.com", "Hoàng Hữu Nam", "Thực tập sinh Phân tích Dữ liệu",
                "Em cam kết được 5 ngày/tuần trong 6 tháng.",
                "Thực tập sinh Phân tích dữ liệu", "09xx xxx 654",
                "Sinh viên năm cuối ngành Khoa học dữ liệu, đã qua phỏng vấn và chờ nhận offer thực tập.",
                "2025 · Dự án phân tích dữ liệu bán lẻ\n- Làm sạch dữ liệu bằng Python, trực quan hóa bằng Power BI",
                "2022 – nay · Đại học Khoa học Tự nhiên\nKhoa học dữ liệu", "SQL, Python, Power BI", 1);
    }

    /** Võ Ngọc Mai (ngocmai@example.com): ứng viên seed sẵn, đơn Thực tập sinh Phân tích Dữ liệu đang ở bước Xem hồ sơ. */
    private void seedMaiOfferScenario() {
        seedInterviewPassedScenario("ngocmai@example.com", "Võ Ngọc Mai", "Thực tập sinh Phân tích Dữ liệu",
                "Em cam kết được 5 ngày/tuần trong 6 tháng.",
                "Thực tập sinh Phân tích dữ liệu", "09xx xxx 789",
                "Sinh viên năm 4 ngành Khoa học dữ liệu, tìm vị trí thực tập 6 tháng.",
                "2025 · Thành viên CLB phân tích dữ liệu trường\n- Làm sạch và trực quan hóa dữ liệu cuộc thi",
                "2022 – nay · Đại học Khoa học Tự nhiên", "SQL, Python, Power BI", 1);
    }

    /**
     * Đưa một ứng viên tới trạng thái "đã phỏng vấn xong, chưa có Offer": đơn ở bước INTERVIEW, 2 vòng COMPLETED,
     * scorecard HIRE của HR và của interviewer được phân công. Recruiter tự gửi offer qua giao diện để test.
     * Chạy được cả trên DB mới lẫn DB đã có dữ liệu; chạy lại nhiều lần không ghi đè dữ liệu bạn đã tạo khi test.
     * Không đụng tới đơn đã sang OFFER hoặc trạng thái kết thúc.
     */
    private void seedInterviewPassedScenario(String email, String fullName, String jobKeyword, String coverNote,
                                             String title, String phone, String summary, String experience,
                                             String education, String skills, int experienceYears) {
        User hr = userRepository.findByEmail("hr@songcai.example.com").orElse(null);
        User interviewer = userRepository.findByEmail("interviewer@songcai.example.com").orElse(null);
        Job job = jobRepository.findAll().stream()
                .filter(j -> j.getTitle() != null && j.getTitle().contains(jobKeyword))
                .findFirst().orElse(null);
        if (hr == null || interviewer == null || job == null) {
            log.warn("Không thể seed {}: thiếu hr@songcai.example.com, interviewer@songcai.example.com hoặc tin '{}'.", email, jobKeyword);
            return;
        }
        // Dùng lại tài khoản đã có (seed sẵn hoặc tự đăng ký), không đổi mật khẩu.
        User candidate = userRepository.findByEmail(email).orElseGet(() -> userRepository.save(
                user(email, "12345678", fullName, Role.CANDIDATE, UserStatus.ACTIVE, null)));
        if (profileRepository.findByUser(candidate).isEmpty()) {
            CandidateProfile p = profile(candidate, title, phone, summary, experience, education, skills);
            p.setExperienceYears(experienceYears);
            profileRepository.save(p);
        }
        Application app = applicationRepository
                .findFirstByJobIdAndCandidateIdOrderByAppliedAtDesc(job.getId(), candidate.getId()).orElse(null);
        if (app == null) {
            app = application(candidate, job, ApplicationStatus.INTERVIEW, 5, coverNote);
        }
        // Đơn đang ở SUBMITTED/SCREENING (vd. tự nộp qua giao diện): đưa lên bước Phỏng vấn kèm lịch sử và mốc timeline.
        if (app.getStatus() == ApplicationStatus.SUBMITTED || app.getStatus() == ApplicationStatus.SCREENING) {
            advanceToInterview(app, hr);
            app = applicationRepository.findById(app.getId()).orElse(app);
        }
        // Đã gửi offer / có kết quả rồi thì giữ nguyên, không kéo ngược trạng thái.
        if (app.getStatus() != ApplicationStatus.INTERVIEW) return;

        LocalDateTime now = LocalDateTime.now();
        java.util.List<Interview> rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app);
        Interview latest;
        if (rounds.isEmpty()) {
            Interview round1 = demoCompletedRound(app, 1, "Vòng HR / Screening",
                    now.minusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0), hr,
                    "Trao đổi tổng quan kinh nghiệm và định hướng.", "Đạt vòng HR.");
            latest = demoCompletedRound(app, 2, "Vòng kỹ thuật SQL & Python",
                    now.minusDays(1).withHour(14).withMinute(0).withSecond(0).withNano(0), interviewer,
                    "Trao đổi về SQL, làm sạch dữ liệu và trực quan hóa.", "Đạt vòng kỹ thuật.");
            saveHireEvaluationIfMissing(app, round1, hr, "Vòng HR: giao tiếp tốt, phù hợp để đi tiếp.");
        } else {
            // Đã có lịch phỏng vấn tự tạo: chỉ hoàn thành vòng gần nhất nếu nó còn đang chờ, rồi bổ sung scorecard.
            latest = rounds.get(rounds.size() - 1);
            if (latest.getStatus() == InterviewStatus.SCHEDULED || latest.getStatus() == InterviewStatus.CONFIRMED) {
                completeDemoRound(latest, now.minusHours(4), "Đạt vòng phỏng vấn.", interviewer);
            }
        }
        if (latest.getStatus() != InterviewStatus.COMPLETED) {
            log.warn("Vòng phỏng vấn gần nhất của {} đang ở trạng thái {} nên chưa seed scorecard; hãy hoàn thành vòng này rồi chạy lại.",
                    email, latest.getStatus());
            return;
        }
        // Offer chỉ được gửi khi interviewer được phân công của vòng gần nhất tự đề xuất HIRE và HIRE chiếm đa số.
        User assigned = latest.getInterviewerUser() != null ? latest.getInterviewerUser() : interviewer;
        saveHireEvaluationIfMissing(app, latest, assigned, "Nắm vững kiến thức nền tảng, đề xuất nhận.");
        saveHireEvaluationIfMissing(app, latest, hr, "Đồng ý với interviewer, phù hợp để gửi offer.");
        log.info("Đã seed {} ({}): đơn #{} sẵn sàng để Recruiter gửi offer.", fullName, email, app.getId());
    }

    private void advanceToInterview(Application app, User actor) {
        ApplicationStatus from = app.getStatus();
        LocalDateTime now = LocalDateTime.now();
        app.setStatus(ApplicationStatus.INTERVIEW);
        app.setUpdatedAt(now);
        for (ApplicationEvent e : app.getEvents()) {
            String code = e.getMilestoneCode();
            if (ApplicationEvent.CODE_SUBMITTED.equals(code) || ApplicationEvent.CODE_SCREENING.equals(code)) {
                e.setState(ApplicationEvent.EventState.DONE);
                if (e.getEventTime() == null) e.setEventTime(now.minusDays(1));
            } else if (ApplicationEvent.CODE_INTERVIEW.equals(code)) {
                e.setState(ApplicationEvent.EventState.CURRENT);
                e.setEventTime(now);
            }
        }
        applicationRepository.save(app);
        statusHistoryRepository.save(new ApplicationStatusHistory(app, from, ApplicationStatus.INTERVIEW, actor, now,
                "Demo: đã phỏng vấn xong, chờ gửi offer"));
    }

    private Interview demoCompletedRound(Application app, int roundNumber, String title, LocalDateTime scheduledAt,
                                         User interviewerUser, String note, String result) {
        Interview round = new Interview();
        round.setApplication(app);
        round.setRoundNumber(roundNumber);
        round.setRoundTitle(title);
        round.setScheduledAt(scheduledAt);
        round.setDurationMinutes(60);
        round.setLocation("Văn phòng Sông Cái Digital — TP. Hồ Chí Minh");
        round.setInterviewerUser(interviewerUser);
        round.setInterviewer(interviewerUser.getFullName());
        round.setNote(note);
        round.setStatus(InterviewStatus.COMPLETED);
        round.setResult(result);
        round.setCandidateRespondedAt(scheduledAt.minusDays(1));
        round.setCandidateResponseType(CandidateInterviewResponse.CONFIRMED);
        round.setCandidateResponseNote("Ứng viên đã xác nhận lịch.");
        round.setUpdatedAt(scheduledAt.plusMinutes(65));
        return interviewRepository.save(round);
    }
    private Job jobByContains(String keyword) {
        return jobRepository.findAll().stream()
                .filter(j -> j.getTitle().contains(keyword))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy tin chứa: " + keyword));
    }
    private String lines(String... xs) {
        return String.join("\n", xs);
    }
}
