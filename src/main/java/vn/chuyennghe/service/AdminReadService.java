package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.*;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Read model riêng cho khu vực quản trị; không thay đổi nghiệp vụ của các service hiện hữu. */
@Service
@RequiredArgsConstructor
public class AdminReadService {
    private final IUserRepository userRepository;
    private final ICompanyRepository companyRepository;
    private final ICandidateProfileRepository candidateProfileRepository;
    private final IApplicationRepository applicationRepository;
    private final IApplicationStatusHistoryRepository statusHistoryRepository;
    private final IInterviewRepository interviewRepository;
    private final ICandidateEvaluationRepository evaluationRepository;
    private final IJobRepository jobRepository;
    private final IAuditLogRepository auditLogRepository;
    private final UserService userService;

    @Transactional(readOnly = true)
    public AccountDetail account(Long id, Pageable applicationPageable, Pageable jobPageable,
                                 Pageable interviewPageable, Pageable evaluationPageable,
                                 Pageable activityPageable) {
        User account = userRepository.findForAdminDetail(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản #" + id));

        CandidateProfile profile = null;
        Page<Application> applications = Page.empty(applicationPageable);
        Page<Job> jobs = Page.empty(jobPageable);
        Page<Interview> interviews = Page.empty(interviewPageable);
        Page<CandidateEvaluation> evaluations = Page.empty(evaluationPageable);
        List<CandidateApplicationHistory> applicationHistories = List.of();

        if (account.isCandidate()) {
            profile = candidateProfileRepository.findByUserId(id).orElse(null);
            applications = applicationRepository.findByCandidateOrderByAppliedAtDesc(account, applicationPageable);
            applicationHistories = candidateHistories(applications.getContent());
        } else if (account.isEmployer()) {
            jobs = jobRepository.findByCreatedByIdOrderByPostedAtDesc(id, jobPageable);
            interviews = interviewRepository.findByInterviewerUserIdOrderByScheduledAtDesc(id, interviewPageable);
            evaluations = evaluationRepository.findByEvaluatorIdOrderByUpdatedAtDesc(id, evaluationPageable);
        }

        Page<AuditLog> audit = auditLogRepository.findAccountActivity(id, activityPageable);
        UserService.VerificationEligibility verification = userService.verificationEligibility(account);
        return new AccountDetail(account, profile, applications, applicationHistories, jobs, interviews, evaluations,
                audit, decorate(audit.getContent()), verification);
    }

    @Transactional(readOnly = true)
    public CompanyDetail company(Long id, Pageable memberPageable, Pageable jobPageable, Pageable activityPageable) {
        Company company = companyRepository.findForAdminDetail(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy công ty #" + id));
        Page<User> members = userRepository.findByCompanyIdOrderByCreatedAtAsc(id, memberPageable);
        Page<Job> jobs = jobRepository.findByCompanyIdOrderByPostedAtDesc(id, jobPageable);
        Page<AuditLog> audit = auditLogRepository.findCompanyActivity(id, activityPageable);
        return new CompanyDetail(company, members, jobs, audit, decorate(audit.getContent()));
    }

    @Transactional(readOnly = true)
    public CandidateProfile candidateProfileWithCv(Long accountId) {
        User account = userRepository.findForAdminDetail(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy tài khoản #" + accountId));
        if (!account.isCandidate()) {
            throw new ResourceNotFoundException("Tài khoản #" + accountId + " không phải ứng viên.");
        }
        CandidateProfile profile = candidateProfileRepository.findByUserId(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Ứng viên chưa có hồ sơ."));
        if (profile.getCvStoredPath() == null || profile.getCvStoredPath().isBlank()) {
            throw new ResourceNotFoundException("Ứng viên chưa tải CV.");
        }
        return profile;
    }

    @Transactional(readOnly = true)
    public List<AuditRow> decorateAudit(Page<AuditLog> page) {
        return decorate(page.getContent());
    }

    private List<CandidateApplicationHistory> candidateHistories(List<Application> applications) {
        if (applications.isEmpty()) return List.of();
        List<Long> ids = applications.stream().map(Application::getId).toList();
        Map<Long, List<ApplicationStatusHistory>> statuses = statusHistoryRepository
                .findForApplicationsNewestFirst(ids).stream()
                .collect(Collectors.groupingBy(h -> h.getApplication().getId()));
        Map<Long, List<Interview>> interviews = interviewRepository.findForApplicationsLatestFirst(ids).stream()
                .collect(Collectors.groupingBy(i -> i.getApplication().getId()));
        return applications.stream().map(application -> {
            List<AdminActivityItem> items = new ArrayList<>();
            items.add(new AdminActivityItem(application.getAppliedAt(), "APPLICATION", "Đã nộp đơn ứng tuyển",
                    "Trạng thái ban đầu: " + ApplicationStatus.SUBMITTED.getLabel(), null, null));
            for (ApplicationStatusHistory history : statuses.getOrDefault(application.getId(), List.of())) {
                if (history.getFromStatus() == null && history.getToStatus() == ApplicationStatus.SUBMITTED) continue;
                String transition = (history.getFromStatus() == null ? "Khởi tạo" : history.getFromStatus().getLabel())
                        + " → " + history.getToStatus().getLabel();
                User actor = history.getActor();
                items.add(new AdminActivityItem(history.getEventTime(), "APPLICATION", "Chuyển trạng thái hồ sơ",
                        history.getNote() == null || history.getNote().isBlank() ? transition : transition + " · " + history.getNote(),
                        actor == null ? null : actor.getFullName(), actor == null ? null : "/admin/accounts/" + actor.getId()));
            }
            for (Interview interview : interviews.getOrDefault(application.getId(), List.of())) {
                String schedule = interview.getDisplayTitle() + " · " + interview.getScheduledText();
                items.add(new AdminActivityItem(interview.getCreatedAt(), "INTERVIEW", "Đã lên lịch phỏng vấn",
                        schedule, interview.getInterviewerDisplayName(),
                        interview.getInterviewerUser() == null ? null : "/admin/accounts/" + interview.getInterviewerUser().getId()));
                if (interview.getCandidateRespondedAt() != null) {
                    String response = candidateResponseText(interview);
                    items.add(new AdminActivityItem(interview.getCandidateRespondedAt(), "INTERVIEW",
                            "Ứng viên phản hồi lịch phỏng vấn", response, application.getCandidate().getFullName(),
                            "/admin/accounts/" + application.getCandidate().getId()));
                }
                if (interview.getUpdatedAt() != null && interview.getCreatedAt() != null
                        && interview.getUpdatedAt().isAfter(interview.getCreatedAt())
                        && (interview.getCandidateRespondedAt() == null
                            || interview.getUpdatedAt().isAfter(interview.getCandidateRespondedAt()))) {
                    items.add(new AdminActivityItem(interview.getUpdatedAt(), "INTERVIEW", "Cập nhật phỏng vấn",
                            interview.getDisplayTitle() + " · " + interview.getStatus().getLabel(), null, null));
                }
            }
            Offer offer = application.getOffer();
            if (offer != null) {
                items.add(new AdminActivityItem(offer.getCreatedAt(), "OFFER", "Đã nhận đề nghị làm việc",
                        offer.getSalaryText() + " · hạn phản hồi " + offer.getExpiresAtText(), null, null));
                if (offer.getUpdatedAt() != null && offer.getCreatedAt() != null
                        && offer.getUpdatedAt().isAfter(offer.getCreatedAt())) {
                    items.add(new AdminActivityItem(offer.getUpdatedAt(), "OFFER", "Cập nhật đề nghị làm việc",
                            offer.getStatus().getLabel(), null, null));
                }
            }
            items.removeIf(item -> item.timestamp() == null);
            items.sort(Comparator.comparing(AdminActivityItem::timestamp).reversed());
            return new CandidateApplicationHistory(application, List.copyOf(items));
        }).toList();
    }

    private String candidateResponseText(Interview interview) {
        String note = interview.getCandidateResponseNote();
        if (interview.getCandidateResponseType() == CandidateInterviewResponse.CONFIRMED
                || (interview.getCandidateResponseType() == null && "Ứng viên đã xác nhận lịch.".equals(note))) {
            return "Đã xác nhận lịch phỏng vấn";
        }
        if (interview.getCandidateResponseType() == CandidateInterviewResponse.DECLINED) {
            return note == null || note.isBlank()
                    ? "Đã từ chối lịch phỏng vấn"
                    : "Đã từ chối lịch phỏng vấn · Lý do: " + note;
        }
        return note == null || note.isBlank()
                ? "Đã phản hồi lịch phỏng vấn · Dữ liệu cũ không lưu chi tiết phản hồi"
                : "Đã phản hồi lịch phỏng vấn · Nội dung: " + note;
    }

    private List<AuditRow> decorate(List<AuditLog> logs) {
        Map<String, Set<Long>> ids = logs.stream()
                .filter(l -> l.getEntityId() != null)
                .filter(l -> Set.of("USER", "JOB", "COMPANY").contains(l.getEntityType()))
                .collect(Collectors.groupingBy(AuditLog::getEntityType,
                        Collectors.mapping(AuditLog::getEntityId, Collectors.toSet())));
        Set<Long> users = existing(ids.get("USER"), userRepository::findAllById);
        Set<Long> jobs = existing(ids.get("JOB"), jobRepository::findAllById);
        Set<Long> companies = existing(ids.get("COMPANY"), companyRepository::findAllById);
        return logs.stream().map(log -> {
            String actorHref = log.getActor() == null ? null : "/admin/accounts/" + log.getActor().getId();
            String entityHref = switch (log.getEntityType()) {
                case "USER" -> users.contains(log.getEntityId()) ? "/admin/accounts/" + log.getEntityId() : null;
                case "JOB" -> jobs.contains(log.getEntityId()) ? "/admin/jobs/" + log.getEntityId() : null;
                case "COMPANY" -> companies.contains(log.getEntityId()) ? "/admin/companies/" + log.getEntityId() : null;
                default -> null;
            };
            return new AuditRow(log, actorHref, entityHref);
        }).toList();
    }

    private <T> Set<Long> existing(Set<Long> wanted, Function<Iterable<Long>, List<T>> loader) {
        if (wanted == null || wanted.isEmpty()) return Set.of();
        List<T> found = loader.apply(wanted);
        if (found.isEmpty()) return Set.of();
        Object first = found.getFirst();
        if (first instanceof User) return found.stream().map(v -> ((User) v).getId()).collect(Collectors.toSet());
        if (first instanceof Job) return found.stream().map(v -> ((Job) v).getId()).collect(Collectors.toSet());
        return found.stream().map(v -> ((Company) v).getId()).collect(Collectors.toSet());
    }

    public record AuditRow(AuditLog log, String actorHref, String entityHref) {}
    public record AdminActivityItem(java.time.LocalDateTime timestamp, String category, String title,
                                    String description, String actorName, String actorHref) {}
    public record CandidateApplicationHistory(Application application, List<AdminActivityItem> items) {}
    public record AccountDetail(User account, CandidateProfile profile, Page<Application> applications,
                                List<CandidateApplicationHistory> applicationHistories,
                                Page<Job> jobs, Page<Interview> interviews,
                                Page<CandidateEvaluation> evaluations, Page<AuditLog> audit,
                                List<AuditRow> auditRows, UserService.VerificationEligibility verification) {}
    public record CompanyDetail(Company company, Page<User> members, Page<Job> jobs,
                                Page<AuditLog> audit, List<AuditRow> auditRows) {}
}
