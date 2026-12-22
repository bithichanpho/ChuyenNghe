package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.ICandidateEvaluationRepository;
import vn.chuyennghe.repository.IInterviewRepository;

import java.time.LocalDateTime;
import java.time.Clock;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CandidateEvaluationService {
    private final ICandidateEvaluationRepository repository;
    private final IApplicationRepository applicationRepository;
    private final IInterviewRepository interviewRepository;
    private final UserService userService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public CandidateEvaluation findMineForRound(Long applicationId, Long interviewId, User evaluator) {
        Interview interview = requireInterviewForApplication(applicationId, interviewId, evaluator);
        return repository.findByInterviewIdAndEvaluatorId(interview.getId(), evaluator.getId()).orElse(null);
    }

    public List<Interview> roundsForEvaluation(Long applicationId, User evaluator) {
        userService.assertCanEvaluateCandidates(evaluator);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + applicationId));
        checkCompany(app, evaluator);
        List<Interview> rounds = interviewRepository.findByApplicationOrderByRoundNumberAscScheduledAtAsc(app);
        if (evaluator.isInterviewer()) {
            rounds = rounds.stream()
                    .filter(i -> i.getInterviewerUser() != null && evaluator.getId().equals(i.getInterviewerUser().getId()))
                    .toList();
        }
        return rounds;
    }

    public List<CandidateEvaluation> list(Long applicationId, User employer) {
        userService.assertCanEvaluateCandidates(employer);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + applicationId));
        checkCompany(app, employer);
        List<CandidateEvaluation> evaluations = employer.isInterviewer()
                ? repository.findByApplicationIdAndEvaluatorIdOrderByUpdatedAtDesc(applicationId, employer.getId())
                : repository.findByApplicationIdOrderByUpdatedAtDesc(applicationId);
        return evaluations.stream()
                .filter(e -> e.getInterview() != null)
                .toList();
    }

    public List<CandidateEvaluation> listByRound(Long applicationId, Long interviewId, User employer) {
        Interview interview = requireInterviewForApplication(applicationId, interviewId, employer);
        // Lọc ngay tại DB: INTERVIEWER không được tải hoặc nhìn thấy scorecard của evaluator khác.
        if (employer.isInterviewer()) {
            return repository.findByInterviewIdAndEvaluatorIdOrderByUpdatedAtDesc(interview.getId(), employer.getId());
        }
        // OWNER/RECRUITER cần toàn bộ scorecard của round để ra quyết định tuyển dụng.
        return repository.findByInterviewIdOrderByUpdatedAtDesc(interview.getId());
    }

    public double averageOverall(Long applicationId, User employer) {
        var all = list(applicationId, employer);
        return all.isEmpty() ? 0d : Math.round(all.stream().mapToDouble(CandidateEvaluation::getOverallScore).average().orElse(0d) * 100.0) / 100.0;
    }

    public double averageOverallForRound(Long applicationId, Long interviewId, User employer) {
        var all = listByRound(applicationId, interviewId, employer);
        return all.isEmpty() ? 0d : Math.round(all.stream().mapToDouble(CandidateEvaluation::getOverallScore).average().orElse(0d) * 100.0) / 100.0;
    }

    public Map<Long, EvaluationSummary> summariesForApplications(Collection<Long> applicationIds, User employer) {
        userService.assertCanEvaluateCandidates(employer);
        if (applicationIds == null || applicationIds.isEmpty()) return Map.of();
        var evaluations = (employer.isInterviewer()
                ? repository.findForApplicationsByEvaluator(applicationIds, employer.getId())
                : repository.findForApplications(applicationIds)).stream()
                .filter(e -> e.getInterview() != null)
                .toList();
        Map<Long, List<CandidateEvaluation>> grouped = evaluations.stream()
                .collect(Collectors.groupingBy(e -> e.getApplication().getId()));
        Map<Long, EvaluationSummary> result = new HashMap<>();
        grouped.forEach((id, applicationEvaluations) -> {
            double average = applicationEvaluations.stream().mapToDouble(CandidateEvaluation::getOverallScore).average().orElse(0d);
            result.put(id, new EvaluationSummary(applicationEvaluations.size(), Math.round(average * 100.0) / 100.0));
        });
        return result;
    }

    public record EvaluationSummary(int count, double averageScore) {}

    @Transactional
    public CandidateEvaluation save(Long applicationId, User evaluator, vn.chuyennghe.dto.request.CandidateEvaluationRequest form) {
        userService.assertCanEvaluateCandidates(evaluator);
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + applicationId));
        checkCompany(app, evaluator);
        if (form.getInterviewId() == null) {
            throw new BadRequestException("Scorecard phải gắn với một vòng phỏng vấn cụ thể.");
        }
        Interview interview = requireInterviewForApplication(applicationId, form.getInterviewId(), evaluator);
        if (app.getStatus() != ApplicationStatus.INTERVIEW) {
            throw new BadRequestException("Scorecard chỉ được tạo hoặc cập nhật khi đơn đang ở bước Phỏng vấn.");
        }
        if (interview.getStatus() != InterviewStatus.COMPLETED) {
            throw new BadRequestException("Chỉ được lưu scorecard sau khi vòng phỏng vấn đã hoàn thành.");
        }
        if (form.getRecommendation() == null) {
            throw new BadRequestException("Vui lòng chọn đề xuất Hire hoặc No hire.");
        }
        if (evaluator.isInterviewer() && (interview.getInterviewerUser() == null
                || !evaluator.getId().equals(interview.getInterviewerUser().getId()))) {
            throw new BadRequestException("Interviewer chỉ được gửi scorecard cho vòng được phân công cho mình.");
        }

        CandidateEvaluation e = repository.findByInterviewIdAndEvaluatorIdForUpdate(interview.getId(), evaluator.getId())
                .orElseGet(CandidateEvaluation::new);
        if (e.getId() == null) {
            if (form.getVersion() != null) {
                throw new vn.chuyennghe.common.exception.ConflictException(
                        "Scorecard đã được tạo ở phiên khác. Vui lòng tải lại trang.");
            }
        } else {
            if (form.getVersion() == null || form.getVersion().longValue() != e.getVersion()) {
                throw new vn.chuyennghe.common.exception.ConflictException(
                        "Scorecard đã được thay đổi ở phiên khác. Vui lòng tải lại trang.");
            }
        }
        e.setApplication(app);
        e.setInterview(interview);
        e.setEvaluator(evaluator);
        e.setSkillScore(score(form.getSkillScore()));
        e.setExperienceScore(score(form.getExperienceScore()));
        e.setTechnicalScore(score(form.getTechnicalScore()));
        e.setInterviewScore(score(form.getInterviewScore()));
        e.setCultureFitScore(score(form.getCultureFitScore()));
        e.setRecommendation(form.getRecommendation());
        String comments = form.getComments() == null ? null : form.getComments().trim();
        e.setComments(comments == null || comments.isBlank() ? null : comments);
        if (e.getCreatedAt() == null) e.setCreatedAt(LocalDateTime.now(clock));
        e.setUpdatedAt(LocalDateTime.now(clock));
        CandidateEvaluation saved;
        try {
            saved = repository.saveAndFlush(e);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new vn.chuyennghe.common.exception.ConflictException(
                    "Scorecard đã được lưu ở một phiên khác. Vui lòng tải lại trang.");
        }
        auditLogService.record(evaluator, "SAVE_CANDIDATE_SCORECARD", "INTERVIEW", interview.getId(), null, null,
                interview.getDisplayTitle() + " · Overall " + saved.getOverallScore() + "/10");
        return saved;
    }

    private Interview requireInterviewForApplication(Long applicationId, Long interviewId, User actor) {
        userService.assertCanEvaluateCandidates(actor);
        if (interviewId == null) throw new BadRequestException("Vui lòng chọn vòng phỏng vấn.");
        Application app = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + applicationId));
        checkCompany(app, actor);
        Interview interview = interviewRepository.findById(interviewId)
                .orElseThrow(() -> new BadRequestException("Không tìm thấy vòng phỏng vấn #" + interviewId));
        if (interview.getApplication() == null || !applicationId.equals(interview.getApplication().getId())) {
            throw new BadRequestException("Vòng phỏng vấn không thuộc đơn ứng tuyển này.");
        }
        if (actor.isInterviewer() && (interview.getInterviewerUser() == null
                || !actor.getId().equals(interview.getInterviewerUser().getId()))) {
            throw new BadRequestException("Interviewer chỉ được xem vòng được phân công cho mình.");
        }
        return interview;
    }

    private BigDecimal score(BigDecimal v) {
        if (v == null) {
            throw new BadRequestException("Vui lòng nhập đầy đủ điểm đánh giá.");
        }
        if (v.compareTo(BigDecimal.ZERO) < 0 || v.compareTo(BigDecimal.TEN) > 0) {
            throw new BadRequestException("Điểm đánh giá phải nằm trong khoảng 0–10.");
        }
        if (v.scale() > 2) {
            throw new BadRequestException("Mỗi điểm chỉ được có tối đa 2 chữ số thập phân.");
        }
        return v.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    private void checkCompany(Application app, User employer) {
        if (app.getJob() == null || app.getJob().getCompany() == null || employer.getCompany() == null || !app.getJob().getCompany().getId().equals(employer.getCompany().getId())) {
            throw new BadRequestException("Bạn không có quyền đánh giá ứng viên này.");
        }
    }
}
