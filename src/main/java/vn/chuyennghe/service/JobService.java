package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.dto.request.JobRequest;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IJobRepository;
import vn.chuyennghe.repository.ISavedJobRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.time.Clock;

/** Nghiệp vụ tin tuyển dụng: tìm kiếm, tạo/sửa/đóng/xoá, duyệt và hết hạn. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JobService {

    public static final int PAGE_SIZE = 8;

    private final IJobRepository jobRepository;
    private final IApplicationRepository applicationRepository;
    private final ISavedJobRepository savedJobRepository;
    private final ApplicationService applicationService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final UserService userService;
    private final Clock clock;

    public boolean isPubliclyAvailable(Job job) {
        if (job == null || job.getStatus() != JobStatus.ACTIVE || job.getCompany() == null
                || !job.getCompany().isVerified() || job.getCreatedBy() == null
                || job.getCreatedBy().getStatus() != UserStatus.ACTIVE || !job.getCreatedBy().isEmailVerified()
                || job.getCreatedBy().getCompany() == null
                || !job.getCompany().getId().equals(job.getCreatedBy().getCompany().getId())) return false;
        return job.getDeadline() == null || !job.getDeadline().isBefore(LocalDate.now(clock));
    }

    public String publicAvailabilityLabel(Job job) {
        return job != null && job.getDeadline() != null && job.getDeadline().isBefore(LocalDate.now(clock))
                ? "Đã hết hạn" : "Không còn tuyển";
    }

    public Page<Job> search(String q, String industry, String location,
                            EmploymentType type, JobLevel level,
                            String salaryBand, String sort, int page) {
        return search(q, industry, location, type, level, salaryBand, sort, null, page);
    }

    /** Tìm kiếm công khai có relevance, lọc ngày đăng và luôn tôn trọng deadline visibility. */
    public Page<Job> search(String q, String industry, String location,
                            EmploymentType type, JobLevel level,
                            String salaryBand, String sort, String datePosted, int page) {
        validateTaxonomy(industry, location);
        String normalizedQ = blankToNull(q);
        String normalizedIndustry = blankToNull(industry);
        String normalizedLocation = blankToNull(location);
        if (sort != null && !sort.isBlank() && !List.of("new", "salary", "relevance").contains(sort.trim().toLowerCase(java.util.Locale.ROOT))) {
            throw new BadRequestException("Cách sắp xếp không hợp lệ.");
        }
        java.time.LocalDateTime postedAfter = null;
        if (datePosted != null && !datePosted.isBlank()) {
            int days = switch (datePosted.trim().toLowerCase(java.util.Locale.ROOT)) {
                case "24h" -> 1;
                case "7d" -> 7;
                case "30d" -> 30;
                default -> throw new BadRequestException("Bộ lọc ngày đăng không hợp lệ.");
            };
            postedAfter = java.time.LocalDateTime.now(clock).minusDays(days);
        }
        Integer[] band = parseSalaryBand(salaryBand);
        String normalizedSort = sort == null || sort.isBlank() ? "new" : sort.trim().toLowerCase(java.util.Locale.ROOT);
        boolean relevance = "relevance".equals(normalizedSort) && normalizedQ != null;
        Sort sortBy = "salary".equals(normalizedSort)
                ? Sort.by(Sort.Order.asc("negotiable"),
                           Sort.Order.desc("salaryMax").nullsLast(),
                           Sort.Order.desc("salaryMin").nullsLast(),
                           Sort.Order.desc("postedAt"), Sort.Order.desc("id"))
                : Sort.by(Sort.Order.desc("postedAt"), Sort.Order.desc("id"));
        Pageable pageable = PageRequest.of(Math.max(page, 0), PAGE_SIZE, sortBy);
        if (relevance || postedAfter != null) {
            return jobRepository.searchV2(normalizedQ, normalizedIndustry, normalizedLocation, type, level, postedAfter, band[0], band[1], relevance, "salary".equals(normalizedSort), LocalDate.now(clock), pageable);
        }
        return jobRepository.search(normalizedQ, normalizedIndustry, normalizedLocation, type, level, null, band[0], band[1], LocalDate.now(clock), pageable);
    }

    private void validateTaxonomy(String industry, String location) {
        if (industry != null && !industry.isBlank() && !vn.chuyennghe.config.GlobalModelAdvice.INDUSTRIES.contains(industry.trim())) {
            throw new BadRequestException("Ngành nghề không tồn tại trong danh mục.");
        }
        if (location != null && !location.isBlank() && !vn.chuyennghe.config.GlobalModelAdvice.LOCATIONS.contains(location.trim())) {
            throw new BadRequestException("Địa điểm không tồn tại trong danh mục.");
        }
    }

    private Integer[] parseSalaryBand(String band) {
        if (band == null || band.isBlank() || "any".equals(band)) {
            return new Integer[]{null, null};
        }
        return switch (band) {
            case "lt10" -> new Integer[]{0, 9};
            case "10-20" -> new Integer[]{10, 20};
            case "gt20" -> new Integer[]{21, 99999};
            default -> new Integer[]{null, null};
        };
    }

    public Job openJob(Long id) {
        return jobRepository.findVisibleByIdAndStatus(id, JobStatus.ACTIVE, LocalDate.now(clock))
                .filter(this::isPubliclyAvailable)
                .orElseThrow(() -> new ResourceNotFoundException("Tin tuyển dụng không tồn tại hoặc đã hết hạn/đóng."));
    }

    @Transactional
    public void countView(Long jobId) {
        jobRepository.incrementViews(jobId);
    }

    public List<Job> latestJobs() {
        return jobRepository.findLatestVisible(JobStatus.ACTIVE, LocalDate.now(clock), PageRequest.of(0, 6));
    }

    public List<Job> featuredJobs() {
        return jobRepository.findFeaturedVisible(JobStatus.ACTIVE, LocalDate.now(clock), PageRequest.of(0, 3));
    }

    public List<Job> similarJobs(Job job) {
        List<Job> result = new ArrayList<>(
                jobRepository.findSimilarVisible(JobStatus.ACTIVE, job.getIndustry(), job.getId(), LocalDate.now(clock), PageRequest.of(0, 3)));
        if (result.size() < 3) {
            for (Job extra : jobRepository.findFeaturedVisible(JobStatus.ACTIVE, LocalDate.now(clock), PageRequest.of(0, 3))) {
                if (result.size() >= 3) break;
                if (!Objects.equals(extra.getId(), job.getId())
                        && result.stream().noneMatch(j -> Objects.equals(j.getId(), extra.getId()))) {
                    result.add(extra);
                }
            }
        }
        return result;
    }

    public List<Job> jobsOfCompany(Long companyId) {
        return jobRepository.findVisibleByCompanyAndStatus(companyId, JobStatus.ACTIVE, LocalDate.now(clock));
    }

    public java.util.Map<Long, Long> publicJobCountsByCompany() {
        java.util.Map<Long, Long> result = new java.util.HashMap<>();
        for (Object[] row : jobRepository.countVisibleGroupedByCompany(LocalDate.now(clock))) {
            result.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return result;
    }

    /* ================= Nhà tuyển dụng ================= */

    public List<Job> allJobsOfCompany(Long companyId) {
        return jobRepository.findByCompanyIdOrderByPostedAtDesc(companyId);
    }

    public Page<Job> pageJobsOfCompany(Long companyId, Pageable pageable) {
        return jobRepository.findByCompanyIdOrderByPostedAtDesc(companyId, pageable);
    }

    public long countJobsOfCompany(Long companyId) {
        return jobRepository.countByCompanyId(companyId);
    }

    public long countActiveJobsOfCompany(Long companyId) {
        return jobRepository.countVisibleByCompanyIdAndStatus(companyId, JobStatus.ACTIVE, LocalDate.now(clock));
    }

    public long totalViewsOfCompany(Long companyId) {
        return jobRepository.sumViewsByCompanyId(companyId);
    }

    public List<Job> focusJobsOfCompany(Long companyId) {
        return jobRepository.findTop3ByCompanyIdOrderByPostedAtDesc(companyId);
    }

    public long countJobsOfCompanyByStatus(Long companyId, JobStatus status) {
        return jobRepository.countByCompanyIdAndStatus(companyId, status);
    }

    public Job findJobOfCompany(Long jobId, Long companyId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
        if (job.getCompany() == null || !job.getCompany().getId().equals(companyId)) {
            throw new BadRequestException("Bạn không có quyền thao tác tin này.");
        }
        return job;
    }

    public void assertCanPost(User employer) {
        userService.assertCanManageCompany(employer);
        if (employer.getCompany() == null || !employer.getCompany().isVerified()) {
            throw new BadRequestException("Công ty chưa được xác minh nên chưa thể đăng tin tuyển dụng.");
        }
    }

    @Transactional
    public Job createFromForm(JobRequest form, User employer) {
        assertCanPost(employer);
        validateForm(form);
        Job job = new Job();
        applyForm(job, form);
        job.setCompany(employer.getCompany());
        job.setCreatedBy(employer);
        // Job khởi tạo đã có trạng thái PENDING_APPROVAL mặc định trong entity;
        // mọi chuyển trạng thái runtime đều phải đi qua JobStateMachine.
        job.setPostedAt(LocalDateTime.now(clock));
        Job saved = jobRepository.save(job);
        auditLogService.record(employer, "CREATE_JOB", "JOB", saved.getId(), null,
                JobStatus.PENDING_APPROVAL.name(), saved.getTitle());
        return saved;
    }

    /**
     * ACTIVE + material change → PENDING_APPROVAL; minor edit → vẫn ACTIVE.
     * REJECTED/EXPIRED/CLOSED sửa xong đều phải gửi duyệt lại.
     */
    @Transactional
    public Job updateFromForm(Job job, JobRequest form, User employer) {
        return updateFromForm(job, form, employer, null);
    }

    @Transactional
    public Job updateFromForm(Job job, JobRequest form, User employer, Long expectedVersion) {
        assertCanPost(employer);
        if (job == null || job.getId() == null) {
            throw new BadRequestException("Tin tuyển dụng không hợp lệ.");
        }
        Job lockedJob = jobRepository.findByIdForUpdate(job.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + job.getId()));
        if (expectedVersion == null || expectedVersion.longValue() != lockedJob.getVersion()) {
            throw new ConflictException("Tin tuyển dụng đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
        if (lockedJob.getCompany() == null || employer.getCompany() == null
                || !lockedJob.getCompany().getId().equals(employer.getCompany().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác tin này.");
        }
        if (!isEditable(lockedJob)) {
            throw new BadRequestException("Tin ở trạng thái «" + lockedJob.getStatus().getLabel() + "» không thể chỉnh sửa.");
        }
        validateForm(form);
        long accepted = applicationRepository.countByJobIdAndStatus(lockedJob.getId(), ApplicationStatus.ACCEPTED);
        if (form.getQuantity() != null && form.getQuantity() < accepted) {
            throw new BadRequestException("Số lượng cần tuyển không được thấp hơn số người đã nhận việc (" + accepted + ").");
        }
        boolean keepActive = lockedJob.getStatus() == JobStatus.ACTIVE && !isMaterialChange(lockedJob, form);
        applyForm(lockedJob, form);
        if (!keepActive) {
            if (lockedJob.getStatus() != JobStatus.PENDING_APPROVAL) {
                JobStateMachine.transition(lockedJob, JobStatus.PENDING_APPROVAL);
            }
            lockedJob.setRejectionReason(null);
        }
        // Nếu quantity bị giảm xuống đúng bằng headcount đã nhận, reconcile sẽ đóng
        // tin và xử lý các hồ sơ còn lại trong cùng transaction có khóa Job.
        applicationService.reconcileHeadcount(lockedJob);
        auditLogService.record(employer, "UPDATE_JOB", "JOB", lockedJob.getId(), null,
                lockedJob.getStatus().name(), keepActive ? "Minor edit" : "Resubmitted for moderation");
        return lockedJob;
    }

    /** Những trạng thái này cho phép employer sửa để gửi duyệt lại khi cần. */
    public boolean isEditable(Job job) {
        return job != null && (job.getStatus() == JobStatus.PENDING_APPROVAL
                || job.getStatus() == JobStatus.ACTIVE
                || job.getStatus() == JobStatus.REJECTED
                || job.getStatus() == JobStatus.EXPIRED
                || job.getStatus() == JobStatus.CLOSED);
    }

    private boolean isMaterialChange(Job job, JobRequest form) {
        Integer min = form.isNegotiable() ? null : form.getSalaryMin();
        Integer max = form.isNegotiable() ? null : form.getSalaryMax();
        // Chuẩn hoá (trim, rỗng -> null) trước khi so sánh để tránh duyệt lại không cần thiết.
        // Hạn nộp hồ sơ không tính là thay đổi trọng yếu; địa điểm/loại hình/cấp bậc thì có.
        return !(Objects.equals(norm(job.getTitle()), norm(form.getTitle()))
                && Objects.equals(norm(job.getIndustry()), norm(form.getIndustry()))
                && Objects.equals(norm(job.getLocation()), norm(form.getLocation()))
                && job.getEmploymentType() == form.getEmploymentType()
                && job.getLevel() == form.getLevel()
                && Objects.equals(norm(job.getDescription()), norm(form.getDescription()))
                && Objects.equals(norm(job.getRequirements()), norm(form.getRequirements()))
                && Objects.equals(norm(job.getBenefits()), norm(form.getBenefits()))
                && job.isNegotiable() == form.isNegotiable()
                && Objects.equals(job.getSalaryMin(), min)
                && Objects.equals(job.getSalaryMax(), max)
                && job.getQuantity() == (form.getQuantity() == null ? 1 : form.getQuantity()));
    }

    private static String norm(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public void validateForm(JobRequest form) {
        if (form == null) {
            throw new BadRequestException("Dữ liệu tin tuyển dụng không hợp lệ.");
        }
        if (!form.isNegotiable() && form.getSalaryMin() != null && form.getSalaryMax() != null
                && form.getSalaryMin() > form.getSalaryMax()) {
            throw new BadRequestException("Lương tối thiểu không được lớn hơn lương tối đa.");
        }
        if (form.getDeadline() != null && form.getDeadline().isBefore(LocalDate.now(clock))) {
            throw new BadRequestException("Hạn nhận hồ sơ phải từ hôm nay trở đi.");
        }
        // Bộ lọc tìm kiếm dùng so sánh bằng với danh sách cố định nên chỉ nhận giá trị thuộc danh sách này.
        if (form.getIndustry() != null && !form.getIndustry().isBlank()
                && !vn.chuyennghe.config.GlobalModelAdvice.INDUSTRIES.contains(form.getIndustry().trim())) {
            throw new BadRequestException("Ngành nghề không hợp lệ. Vui lòng chọn trong danh sách.");
        }
        if (form.getLocation() != null && !form.getLocation().isBlank()
                && !vn.chuyennghe.config.GlobalModelAdvice.LOCATIONS.contains(form.getLocation().trim())) {
            throw new BadRequestException("Địa điểm không hợp lệ. Vui lòng chọn trong danh sách.");
        }
        if (form.getQuantity() == null || form.getQuantity() < 1) {
            throw new BadRequestException("Số lượng cần tuyển phải ít nhất 1 người.");
        }
    }

    private void applyForm(Job job, JobRequest form) {
        job.setTitle(trim(form.getTitle()));
        job.setIndustry(blankToNull(form.getIndustry()));
        job.setLocation(blankToNull(form.getLocation()));
        job.setEmploymentType(form.getEmploymentType());
        job.setLevel(form.getLevel());
        job.setNegotiable(form.isNegotiable());
        if (form.isNegotiable()) {
            job.setSalaryMin(null);
            job.setSalaryMax(null);
        } else {
            job.setSalaryMin(form.getSalaryMin());
            job.setSalaryMax(form.getSalaryMax());
        }
        job.setTags(blankToNull(form.getTags()));
        job.setDescription(trim(form.getDescription()));
        job.setRequirements(trim(form.getRequirements()));
        job.setBenefits(blankToNull(form.getBenefits()));
        job.setDeadline(form.getDeadline());
        job.setQuantity(form.getQuantity() == null ? 1 : form.getQuantity());
    }

    /** Đóng tin chủ động — giữ dữ liệu ứng viên, ngừng nhận hồ sơ. */
    @Transactional
    @Deprecated
    public void close(Long jobId, Long companyId) {
        throw new BadRequestException("API đóng tin cũ không còn được phép; phải xác thực tài khoản nhà tuyển dụng.");
    }

    /**
     * Đóng tin chủ động: dừng tuyển dụng cho các hồ sơ đang chạy, huỷ offer chờ và lịch phỏng vấn hoạt động.
     * Deadline expiry dùng policy khác: chỉ chặn hồ sơ mới, không cắt pipeline hiện hữu.
     */
    @Transactional
    public void close(Long jobId, Long companyId, User actor) {
        if (actor != null) userService.assertCanManageCompany(actor);
        Job job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
        if (companyId == null || job.getCompany() == null || !companyId.equals(job.getCompany().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác tin này.");
        }
        // EXPIRED và REJECTED vẫn đóng được: hai trạng thái này chỉ chặn hồ sơ mới, pipeline cũ còn chạy
        // và nhà tuyển dụng phải có cách dừng nó.
        if (!job.getStatus().isOpen() && job.getStatus() != JobStatus.EXPIRED && job.getStatus() != JobStatus.REJECTED) {
            throw new BadRequestException("Chỉ đóng được tin đang chờ duyệt, đang hiển thị, hết hạn hoặc bị từ chối.");
        }
        JobStatus old = job.getStatus();
        JobStateMachine.transition(job, JobStatus.CLOSED);
        int closedApplications = applicationService.closeOpenPipelineForJob(job,
                "Tin tuyển dụng đã được đóng bởi nhà tuyển dụng. Quy trình tuyển dụng cho hồ sơ này kết thúc.", actor);
        auditLogService.record(actor, "CLOSE_JOB", "JOB", job.getId(), old.name(), JobStatus.CLOSED.name(),
                "Đã đóng " + closedApplications + " hồ sơ đang xử lý.");
    }

    @Transactional
    @Deprecated
    public boolean deleteJob(Long jobId, Long companyId) {
        throw new BadRequestException("API xoá tin cũ không còn được phép; phải xác thực tài khoản nhà tuyển dụng.");
    }

    @Transactional
    public boolean deleteJob(Long jobId, Long companyId, User actor) {
        if (actor != null) userService.assertCanManageCompany(actor);
        Job job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
        if (companyId == null || job.getCompany() == null || !companyId.equals(job.getCompany().getId())) {
            throw new BadRequestException("Bạn không có quyền thao tác tin này.");
        }
        if (applicationRepository.countByJobId(jobId) > 0) {
            JobStatus old = job.getStatus();
            JobStateMachine.transition(job, JobStatus.CLOSED);
            int closedApplications = applicationService.closeOpenPipelineForJob(job,
                    "Tin tuyển dụng đã được gỡ/đóng nên quy trình tuyển dụng cho hồ sơ này kết thúc.", actor);
            auditLogService.record(actor, "CLOSE_JOB_INSTEAD_OF_DELETE", "JOB", job.getId(),
                    old.name(), JobStatus.CLOSED.name(), "Đã xử lý " + closedApplications + " hồ sơ đang chạy.");
            return false;
        }
        savedJobRepository.deleteByJobId(jobId);
        jobRepository.delete(job);
        auditLogService.record(actor, "DELETE_JOB", "JOB", jobId, null, null, null);
        return true;
    }

    @Transactional
    public int expireOverdueJobs() {
        List<Long> overdueIds = jobRepository.findByStatusInAndDeadlineBefore(
                List.of(JobStatus.ACTIVE, JobStatus.PENDING_APPROVAL), LocalDate.now(clock))
                .stream().map(Job::getId).toList();
        int expired = 0;
        for (Long id : overdueIds) {
            // Khóa Job trước khi đổi trạng thái (cùng lock order với accept/close/reconcile) và kiểm tra lại:
            // nhà tuyển dụng có thể vừa gia hạn deadline hoặc đóng tin giữa lúc truy vấn và lúc khóa.
            Job job = jobRepository.findByIdForUpdate(id).orElse(null);
            if (job == null
                    || (job.getStatus() != JobStatus.ACTIVE && job.getStatus() != JobStatus.PENDING_APPROVAL)
                    || !job.isDeadlinePassedAt(LocalDate.now(clock))) {
                continue;
            }
            JobStatus old = job.getStatus();
            JobStateMachine.transition(job, JobStatus.EXPIRED);
            User recipient = userService.recruitmentNotificationRecipient(job.getCompany(), job.getCreatedBy());
            if (recipient != null) {
                notificationService.notify(recipient, NotificationType.JOB_MODERATION,
                        "Tin tuyển dụng đã hết hạn",
                        "Tin “" + job.getTitle() + "” đã chuyển sang Hết hạn vì quá deadline. Các hồ sơ đã nộp vẫn tiếp tục được xử lý.",
                        "/employer/jobs");
            }
            applicationService.notifyExpiredPipeline(job);
            auditLogService.record(null, "EXPIRE_JOB", "JOB", job.getId(), old.name(),
                    JobStatus.EXPIRED.name(), "Deadline " + job.getDeadline() + "; pipeline hiện hữu được giữ nguyên.");
            expired++;
        }
        return expired;
    }

    /* ================= Quản trị viên ================= */

    public List<Job> pendingJobs() {
        return jobRepository.findByStatusOrderByPostedAtAsc(JobStatus.PENDING_APPROVAL);
    }

    public Page<Job> pagePendingJobs(Pageable pageable) {
        return jobRepository.findByStatusOrderByPostedAtAsc(JobStatus.PENDING_APPROVAL, pageable);
    }

    public List<Job> activeJobsForAdmin() {
        return jobRepository.findByStatusOrderByPostedAtAsc(JobStatus.ACTIVE);
    }

    public Page<Job> pageActiveJobsForAdmin(Pageable pageable) {
        return jobRepository.findPublicActiveForAdmin(LocalDate.now(clock), pageable);
    }

    /** Read model nội bộ cho Admin; không áp dụng điều kiện public visibility. */
    public Job findForAdmin(Long jobId) {
        return jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
    }

    // noRollbackFor: khi tin quá hạn, trạng thái EXPIRED phải được commit dù vẫn báo lỗi cho admin.
    @Transactional(noRollbackFor = BadRequestException.class)
    public void approve(Long jobId) {
        approve(jobId, null);
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public void approve(Long jobId, User actor) {
        approve(jobId, actor, null);
    }

    @Transactional(noRollbackFor = BadRequestException.class)
    public void approve(Long jobId, User actor, Long expectedVersion) {
        Job job = pendingJob(jobId);
        assertExpectedVersion(job, expectedVersion);
        if (job.isDeadlinePassedAt(LocalDate.now(clock))) {
            JobStateMachine.transition(job, JobStatus.EXPIRED);
            auditLogService.record(actor, "EXPIRE_JOB", "JOB", job.getId(), JobStatus.PENDING_APPROVAL.name(),
                    JobStatus.EXPIRED.name(), "Quá hạn khi duyệt, deadline " + job.getDeadline());
            throw new BadRequestException("Không thể duyệt tin đã quá hạn nhận hồ sơ. Tin đã được đánh dấu Hết hạn.");
        }
        if (job.getCompany() == null || !job.getCompany().isVerified()) {
            throw new BadRequestException("Không thể duyệt tin khi tài khoản hoặc công ty chưa đủ điều kiện xác minh.");
        }
        User creator = job.getCreatedBy();
        if (!isUsableCreator(creator, job.getCompany())) {
            // Người đăng đã rời công ty / bị khóa / bị hạ quyền: không để tin kẹt ở PENDING_APPROVAL,
            // chuyển trách nhiệm cho OWNER/RECRUITER đang hoạt động rồi mới duyệt.
            User replacement = userService.recruitmentNotificationRecipient(job.getCompany(), creator);
            if (replacement == null || replacement.getId() == null
                    || (creator != null && replacement.getId().equals(creator.getId()))) {
                throw new BadRequestException("Không thể duyệt tin vì công ty chưa có Owner/Recruiter đang hoạt động để phụ trách tin này.");
            }
            job.setCreatedBy(replacement);
            auditLogService.record(actor, "REASSIGN_JOB_CREATOR", "JOB", job.getId(),
                    creator == null ? null : creator.getFullName(), replacement.getFullName(),
                    "Người đăng không còn đủ điều kiện khi duyệt tin");
        }
        JobStateMachine.transition(job, JobStatus.ACTIVE);
        job.setRejectionReason(null);
        User recipient = userService.recruitmentNotificationRecipient(job.getCompany(), job.getCreatedBy());
        if (recipient != null) {
            notificationService.notify(recipient, NotificationType.JOB_MODERATION,
                    "Tin tuyển dụng đã được duyệt", "Tin “" + job.getTitle() + "” đã được hiển thị công khai.",
                    "/employer/jobs");
        }
        auditLogService.record(actor, "APPROVE_JOB", "JOB", job.getId(), JobStatus.PENDING_APPROVAL.name(),
                JobStatus.ACTIVE.name(), null);
    }

    @Transactional
    public void reject(Long jobId, String reason) {
        reject(jobId, reason, null);
    }

    @Transactional
    public void reject(Long jobId, String reason, User actor) {
        reject(jobId, reason, actor, null);
    }

    @Transactional
    public void reject(Long jobId, String reason, User actor, Long expectedVersion) {
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException("reason", "Vui lòng nhập lý do yêu cầu chỉnh sửa.");
        }
        String finalReason = reason.trim();
        if (finalReason.length() > 1000) {
            throw new FieldValidationException("reason", "Lý do cần chỉnh sửa không được vượt quá 1000 ký tự.");
        }
        Job job = pendingJob(jobId);
        assertExpectedVersion(job, expectedVersion);
        JobStateMachine.transition(job, JobStatus.REJECTED);
        job.setRejectionReason(finalReason);
        // Từ chối duyệt chỉ chặn hồ sơ MỚI (tin không còn ACTIVE nên validateApplyBase từ chối ứng tuyển).
        // Một tin chỉ có đơn khi đã từng ACTIVE, tức đây là bản sửa nội dung bị từ chối; các ứng viên đã nộp
        // không có lỗi gì nên pipeline hiện hữu được giữ nguyên, giống chính sách khi tin hết hạn.
        // Muốn dừng hẳn pipeline, nhà tuyển dụng đóng tin (close) hoặc admin gỡ tin (forceClose).
        long existingApplications = applicationRepository.countByJobId(job.getId());
        User recipient = userService.recruitmentNotificationRecipient(job.getCompany(), job.getCreatedBy());
        if (recipient != null) {
            String note = existingApplications > 0
                    ? " Các hồ sơ đã nộp (" + existingApplications + ") vẫn được tiếp tục xử lý; tin sẽ không nhận hồ sơ mới cho tới khi được duyệt lại."
                    : "";
            notificationService.notify(recipient, NotificationType.JOB_MODERATION,
                    "Tin tuyển dụng cần chỉnh sửa", "Tin “" + job.getTitle() + "” cần được chỉnh sửa trước khi duyệt. Lý do: " + finalReason + "." + note,
                    "/employer/jobs");
        }
        auditLogService.record(actor, "REJECT_JOB", "JOB", job.getId(), JobStatus.PENDING_APPROVAL.name(),
                JobStatus.REJECTED.name(), finalReason + "; giữ nguyên " + existingApplications + " hồ sơ đã nộp.");
    }

    /** Gỡ một tin ACTIVE bởi admin khi phát hiện vi phạm sau khi đã duyệt. */
    @Transactional
    public void forceClose(Long jobId, String reason) {
        forceClose(jobId, reason, null);
    }

    @Transactional
    public void forceClose(Long jobId, String reason, User actor) {
        forceClose(jobId, reason, actor, null);
    }

    @Transactional
    public void forceClose(Long jobId, String reason, User actor, Long expectedVersion) {
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException("reason", "Vui lòng nhập lý do gỡ tin.");
        }
        String finalReason = reason.trim();
        if (finalReason.length() > 1000) {
            throw new FieldValidationException("reason", "Lý do gỡ tin không được vượt quá 1000 ký tự.");
        }
        Job job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
        if (expectedVersion == null || expectedVersion.longValue() != job.getVersion()) {
            throw new ConflictException("Tin tuyển dụng đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
        if (job.getStatus() != JobStatus.ACTIVE) {
            throw new BadRequestException("Chỉ có thể gỡ tin đang hiển thị công khai.");
        }
        JobStateMachine.transition(job, JobStatus.CLOSED);
        job.setRejectionReason(finalReason);
        int closedApplications = applicationService.closeOpenPipelineForJob(job,
                "Tin tuyển dụng đã bị quản trị viên gỡ. Lý do: " + finalReason, actor);
        User recipient = userService.recruitmentNotificationRecipient(job.getCompany(), job.getCreatedBy());
        if (recipient != null) {
            notificationService.notify(recipient, NotificationType.JOB_MODERATION,
                    "Tin tuyển dụng đã bị gỡ", "Tin “" + job.getTitle() + "” đã bị gỡ khỏi trang công khai. Lý do: " + finalReason,
                    "/employer/jobs");
        }
        auditLogService.record(actor, "FORCE_CLOSE_JOB", "JOB", job.getId(), JobStatus.ACTIVE.name(),
                JobStatus.CLOSED.name(), finalReason + "; đã xử lý " + closedApplications + " hồ sơ đang chạy.");
    }

    private boolean isUsableCreator(User creator, Company company) {
        return creator != null && creator.isEmployer() && creator.isEmailVerified()
                && creator.getStatus() == UserStatus.ACTIVE
                && creator.getCompany() != null && company != null
                && creator.getCompany().getId().equals(company.getId())
                && (creator.getEffectiveCompanyMemberRole() == CompanyMemberRole.OWNER
                    || creator.getEffectiveCompanyMemberRole() == CompanyMemberRole.RECRUITER);
    }

    private Job pendingJob(Long jobId) {
        // Khóa Job ngay từ đầu: reject() sẽ sửa Application/Offer của tin này nên phải theo lock order Job -> Offer.
        Job job = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin #" + jobId));
        if (job.getStatus() != JobStatus.PENDING_APPROVAL) {
            throw new BadRequestException("Tin #" + jobId + " không ở trạng thái chờ duyệt (hiện: "
                    + job.getStatus().getLabel() + ").");
        }
        return job;
    }

    private void assertExpectedVersion(Job job, Long expectedVersion) {
        if (expectedVersion == null || expectedVersion.longValue() != job.getVersion()) {
            throw new ConflictException("Tin tuyển dụng đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
        }
    }

    public long countActive() {
        return jobRepository.countByStatus(JobStatus.ACTIVE);
    }

    public long countPublicActive() {
        return jobRepository.countPublicActive(LocalDate.now(clock));
    }

    public long countByStatus(JobStatus status) {
        return jobRepository.countByStatus(status);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
