package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.common.exception.CapacityExceededException;
import vn.chuyennghe.common.exception.CapacityWarningConfirmationRequiredException;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.dto.OfferCapacityInfo;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.IOfferRepository;
import vn.chuyennghe.repository.IInterviewRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.IJobRepository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Clock;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class OfferService {
    /** Nhắc ứng viên một lần khi offer còn tối đa chừng này giờ là hết hạn. */
    public static final int REMINDER_HOURS_BEFORE = 24;

    private final IOfferRepository offerRepository;
    private final IInterviewRepository interviewRepository;
    private final ICandidateEvaluationRepository evaluationRepository;
    private final IApplicationRepository applicationRepository;
    private final IJobRepository jobRepository;
    private final ApplicationService applicationService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final UserService userService;
    private final Clock clock;

    public Offer findByApplicationId(Long applicationId) { return offerRepository.findByApplicationId(applicationId).orElse(null); }
    public Offer findForEmployer(Long offerId, User employer) { userService.assertCanManageCompany(employer); Offer offer=offerRepository.findById(offerId).orElseThrow(()->new ResourceNotFoundException("Không tìm thấy đề nghị #"+offerId)); validateCompany(offer.getApplication(), employer.getCompany().getId()); return offer; }
    public Offer findForCandidate(Long offerId, User candidate) { Offer offer=offerRepository.findById(offerId).orElseThrow(()->new ResourceNotFoundException("Không tìm thấy đề nghị #"+offerId)); if(candidate==null||!candidate.isCandidate()||offer.getApplication().getCandidate()==null||!candidate.getId().equals(offer.getApplication().getCandidate().getId()))throw new BadRequestException("Bạn không có quyền thao tác đề nghị này."); return offer; }

    /** Snapshot headcount để hiển thị warning trên form; submit thật vẫn phải re-check dưới Job lock. */
    public OfferCapacityInfo getCapacityInfo(Long applicationId) {
        Long jobId = applicationRepository.findJobIdByApplicationId(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + applicationId));
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tin tuyển dụng #" + jobId));
        long acceptedCount = applicationRepository.countByJobIdAndStatus(jobId, ApplicationStatus.ACCEPTED);
        long pendingOfferCount = offerRepository.countByJobIdAndStatus(jobId, OfferStatus.PENDING);
        long availableSlots = job.getQuantity() > 0 ? Math.max(job.getQuantity() - acceptedCount, 0) : Long.MAX_VALUE;
        boolean blocked = job.getQuantity() > 0 && acceptedCount >= job.getQuantity();
        boolean warningForNewOffer = !blocked && job.getQuantity() > 0
                && acceptedCount + pendingOfferCount + 1 > job.getQuantity();
        return new OfferCapacityInfo(job.getQuantity(), acceptedCount, pendingOfferCount, availableSlots, warningForNewOffer, blocked);
    }

    @Transactional(noRollbackFor = CapacityExceededException.class)
    public Offer createAndAdvance(Long applicationId, Long companyId, Integer salary, LocalDate startDate, LocalDateTime expiresAt, String benefits, String contractType, String note, User actor) {
        return createAndAdvance(applicationId, companyId, salary, startDate, expiresAt, benefits, contractType, note, actor, false);
    }

    /**
     * Tạo offer với policy multiple-pending-offer:
     * - acceptedCount >= quantity: BLOCK.
     * - acceptedCount + pendingOfferCount + 1 > quantity: WARNING, chỉ tiếp tục khi recruiter xác nhận.
     * - nếu không vượt quota dự kiến: gửi bình thường.
     */
    @Transactional(noRollbackFor = CapacityExceededException.class)
    public Offer createAndAdvance(Long applicationId, Long companyId, Integer salary, LocalDate startDate, LocalDateTime expiresAt, String benefits, String contractType, String note, User actor, boolean confirmCapacityWarning) {
        userService.assertCanManageCompany(actor);
        if (!actor.getCompany().getId().equals(companyId)) throw new BadRequestException("Bạn không có quyền thao tác đề nghị này.");
        Long jobId = applicationRepository.findJobIdByApplicationId(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn #" + applicationId));
        Job lockedJob = jobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Tin tuyển dụng của đơn không còn tồn tại."));
        Application app=applicationRepository.findById(applicationId).orElseThrow(()->new ResourceNotFoundException("Không tìm thấy đơn #"+applicationId));
        validateCompany(app,companyId);
        long acceptedCount = applicationRepository.countByJobIdAndStatus(lockedJob.getId(), ApplicationStatus.ACCEPTED);
        if (lockedJob.getQuantity() > 0 && acceptedCount >= lockedJob.getQuantity()) {
            if (lockedJob.getStatus() == JobStatus.ACTIVE || lockedJob.getStatus() == JobStatus.PENDING_APPROVAL) {
                JobStatus oldStatus = lockedJob.getStatus();
                JobStateMachine.transition(lockedJob, JobStatus.CLOSED);
                auditLogService.record(actor, "AUTO_CLOSE_JOB_HEADCOUNT", "JOB", lockedJob.getId(),
                        oldStatus.name(), JobStatus.CLOSED.name(),
                        "Đã đủ " + lockedJob.getQuantity() + " người được nhận.");
            }
            applicationService.closeApplicationForHeadcount(app, lockedJob, actor);
            throw new CapacityExceededException("Tin đã đủ số lượng cần tuyển nên không thể gửi offer cho hồ sơ này.");
        }

        long pendingOfferCount = offerRepository.countByJobIdAndStatus(lockedJob.getId(), OfferStatus.PENDING);
        boolean wouldExceedCapacity = lockedJob.getQuantity() > 0
                && acceptedCount + pendingOfferCount + 1 > lockedJob.getQuantity();
        if (wouldExceedCapacity && !confirmCapacityWarning) {
            long availableSlots = Math.max(lockedJob.getQuantity() - acceptedCount, 0);
            throw new CapacityWarningConfirmationRequiredException(
                    "Cảnh báo: tin đang cần " + lockedJob.getQuantity() + " người, đã có " + acceptedCount
                            + " người nhận offer và " + pendingOfferCount + " offer đang chờ phản hồi. "
                            + "Offer mới sẽ làm số offer đang xử lý vượt " + availableSlots
                            + " vị trí còn trống. Hãy xác nhận để tiếp tục gửi offer.");
        }
        if (lockedJob.getStatus() == JobStatus.CLOSED) {
            throw new BadRequestException("Tin tuyển dụng đã bị đóng/gỡ nên không thể tiếp tục tạo offer cho hồ sơ này.");
        }
        // EXPIRED chỉ chặn ứng viên mới; PENDING_APPROVAL/REJECTED có thể là do bản sửa nội dung của tin đang có
        // pipeline chưa được duyệt. Hồ sơ đang ở pipeline vẫn được đi tiếp sang Offer trong các trạng thái này.
        if(app.getStatus()!=ApplicationStatus.INTERVIEW)throw new BadRequestException("Chỉ có thể gửi offer sau khi ứng viên đã ở bước Phỏng vấn.");
        Interview latestInterview = interviewRepository.findTopByApplicationOrderByRoundNumberDescScheduledAtDesc(app).orElse(null);
        if (latestInterview == null) {
            throw new BadRequestException("Chưa có vòng phỏng vấn nào cho ứng viên. Hãy hoàn thành ít nhất một vòng trước khi gửi offer.");
        }
        if (latestInterview.getStatus() != InterviewStatus.COMPLETED) {
            throw new BadRequestException("Chỉ có thể gửi offer sau khi vòng phỏng vấn gần nhất đã hoàn thành.");
        }
        long totalEvaluations = evaluationRepository.countByInterviewId(latestInterview.getId());
        if (totalEvaluations == 0) {
            throw new BadRequestException("Chưa có scorecard cho vòng phỏng vấn gần nhất. Hãy hoàn tất ít nhất một đánh giá trước khi gửi offer.");
        }
        long hireCount = evaluationRepository.countByInterviewIdAndRecommendation(
                latestInterview.getId(), EvaluationRecommendation.HIRE);
        long noHireCount = evaluationRepository.countByInterviewIdAndRecommendation(
                latestInterview.getId(), EvaluationRecommendation.NO_HIRE);

        // Quyết định offer phải là kết quả đa số, không cho một phiếu HIRE lẻ
        // át nhiều phiếu NO_HIRE. Trường hợp hoà cũng không được gửi offer.
        if (hireCount <= noHireCount) {
            throw new BadRequestException(
                    "Chưa đủ đồng thuận để gửi offer: cần HIRE chiếm đa số trong các scorecard của vòng phỏng vấn gần nhất "
                            + "(HIRE " + hireCount + " / NO_HIRE " + noHireCount + ").");
        }

        // Người được phân công trực tiếp cho round phải tự ghi nhận HIRE. Điều này
        // ngăn recruiter/owner tự tạo một phiếu HIRE để vượt qua đánh giá NO_HIRE của interviewer.
        if (latestInterview.getInterviewerUser() != null
                && evaluationRepository.countByInterviewIdAndEvaluatorIdAndRecommendation(
                latestInterview.getId(), latestInterview.getInterviewerUser().getId(), EvaluationRecommendation.HIRE) == 0) {
            throw new BadRequestException(
                    "Interviewer được phân công cho vòng phỏng vấn gần nhất chưa đề xuất Hire nên chưa thể gửi offer.");
        }
        validate(salary,startDate,expiresAt);
        if (wouldExceedCapacity && confirmCapacityWarning) {
            auditLogService.record(actor, "CONFIRM_OFFER_CAPACITY_WARNING", "JOB", lockedJob.getId(),
                    null, null,
                    "Đã xác nhận gửi offer vượt số offer đang xử lý so với " + lockedJob.getQuantity()
                            + " vị trí; accepted=" + acceptedCount + ", pending=" + pendingOfferCount + ".");
        }
        Offer offer=offerRepository.findByApplication(app).orElseGet(Offer::new);
        LocalDateTime now = LocalDateTime.now(clock);
        offer.setApplication(app); offer.setSalary(salary); offer.setStartDate(startDate); offer.setExpiresAt(expiresAt); offer.setBenefits(blankToNull(benefits)); offer.setContractType(blankToNull(contractType)); offer.setNote(blankToNull(note)); offer.setStatus(OfferStatus.PENDING); offer.setReminderSentAt(null); if (offer.getCreatedAt() == null) offer.setCreatedAt(now); offer.setUpdatedAt(now);
        offer=offerRepository.save(offer);
        applicationService.markOfferSent(applicationId,actor);
        notificationService.offer(app,"Bạn có đề nghị làm việc mới với mức "+offer.getSalaryText());
        auditLogService.record(actor,"CREATE_OFFER","OFFER",offer.getId(),ApplicationStatus.INTERVIEW.name(),ApplicationStatus.OFFER.name(),offer.getSalaryText());
        return offer;
    }

    /** true nếu xử lý thành công; false nếu offer đã hết hạn và đơn đã được đóng. */
    @Transactional
    public boolean accept(Long offerId, User candidate) {
        Offer requested = findForCandidate(offerId, candidate);
        if (requested.getStatus() != OfferStatus.PENDING) {
            throw new BadRequestException("Đề nghị này không còn ở trạng thái chờ ứng viên phản hồi.");
        }
        // ApplicationService nhận trách nhiệm khóa Job trước rồi mới khóa Offer.
        // Nhờ đó mọi đường ACCEPT cùng một vacancy dùng chung một lock order.
        return applicationService.acceptOffer(requested.getApplication().getId(), candidate, offerId);
    }

    @Transactional
    public boolean decline(Long offerId, User candidate) {
        // Canonical concurrency path lives in ApplicationService: Job -> Offer.
        return applicationService.declineOffer(offerId, candidate);
    }

    /**
     * Không chạy trong một transaction lớn: mỗi offer được xử lý trong transaction riêng của
     * {@link ApplicationService#expireOverdueOffer(Long)} với lock order chuẩn Job -> Offer.
     * Trước đây vòng lặp sửa Offer trước rồi mới xin khóa Job nên có thể khóa chéo với accept().
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int expireOverdueOffers() {
        int count = 0;
        for (Offer offer : offerRepository.findByStatusAndExpiresAtLessThanEqual(OfferStatus.PENDING, LocalDateTime.now(clock))) {
            try {
                if (applicationService.expireOverdueOffer(offer.getId())) count++;
            } catch (RuntimeException ex) {
                log.warn("Không thể hết hạn offer #{}: {}", offer.getId(), ex.getMessage());
            }
        }
        return count;
    }

    /**
     * Nhắc các offer sắp hết hạn. Giống {@link #expireOverdueOffers()}: không chạy trong transaction lớn,
     * mỗi offer xử lý trong transaction riêng ở {@link ApplicationService#remindOfferNearExpiry(Long, int)}.
     *
     * @return số offer đã được nhắc.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int sendOfferReminders() {
        LocalDateTime now = LocalDateTime.now(clock);
        int count = 0;
        for (Long offerId : offerRepository.findIdsNeedingReminder(OfferStatus.PENDING, now, now.plusHours(REMINDER_HOURS_BEFORE))) {
            try {
                if (applicationService.remindOfferNearExpiry(offerId, REMINDER_HOURS_BEFORE)) count++;
            } catch (RuntimeException ex) {
                log.warn("Không thể nhắc hạn offer #{}: {}", offerId, ex.getMessage());
            }
        }
        return count;
    }

    private void validate(Integer salary, LocalDate startDate, LocalDateTime expiresAt){
        if(salary==null||salary<1||salary>10000)throw new FieldValidationException("salary", "Mức lương phải từ 1 đến 10.000 triệu/tháng.");
        if(startDate==null||startDate.isBefore(LocalDate.now(clock).plusDays(1)))throw new FieldValidationException("startDate", "Ngày bắt đầu phải từ ngày mai trở đi.");
        if(expiresAt==null||!expiresAt.isAfter(LocalDateTime.now(clock)))throw new BadRequestException("Thời hạn offer phải ở tương lai.");
        if(expiresAt.isAfter(startDate.atStartOfDay()))throw new BadRequestException("Hạn phản hồi offer không được muộn hơn 00:00 ngày bắt đầu làm việc.");
    }
    private void validateCompany(Application app,Long cid){if(app==null||app.getJob()==null||app.getJob().getCompany()==null||cid==null||!cid.equals(app.getJob().getCompany().getId()))throw new BadRequestException("Bạn không có quyền thao tác đề nghị này.");}
    private String blankToNull(String value){return value==null||value.isBlank()?null:value.trim();}
}
