package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.model.entity.*;
import vn.chuyennghe.repository.IApplicationRepository;
import vn.chuyennghe.repository.ICompanyTalentPoolRepository;

import java.time.LocalDateTime;
import java.time.Clock;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CandidatePoolService {
    private final ICompanyTalentPoolRepository repository;
    private final IApplicationRepository applicationRepository;
    private final UserService userService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public boolean isInPool(User employer, Long candidateId) {
        userService.assertCanViewCandidates(employer);
        return repository.findByCompanyIdAndCandidateId(employer.getCompany().getId(), candidateId).isPresent();
    }

    public java.util.Set<Long> membersForCandidates(User employer, java.util.Collection<Long> candidateIds) {
        userService.assertCanViewCandidates(employer);
        if (candidateIds == null || candidateIds.isEmpty()) return java.util.Set.of();
        return repository.findByCompanyIdAndCandidateIdIn(employer.getCompany().getId(), candidateIds).stream()
                .map(e -> e.getCandidate().getId())
                .collect(java.util.stream.Collectors.toSet());
    }

    @Transactional
    public boolean toggle(User employer, Long applicationId) {
        userService.assertCanManageCompany(employer);
        Application app = applicationRepository.findById(applicationId).orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + applicationId));
        checkCompany(app, employer);
        Long companyId = employer.getCompany().getId();
        Long candidateId = app.getCandidate().getId();
        var existing = repository.findByCompanyIdAndCandidateId(companyId, candidateId);
        if (existing.isPresent()) {
            repository.delete(existing.get());
            auditLogService.record(employer, "REMOVE_TALENT_POOL", "APPLICATION", applicationId, "IN_POOL", "REMOVED", null);
            return false;
        }
        CompanyTalentPoolEntry entry = new CompanyTalentPoolEntry();
        LocalDateTime now = LocalDateTime.now(clock);
        entry.setCompany(employer.getCompany()); entry.setCandidate(app.getCandidate()); entry.setCreatedAt(now); entry.setUpdatedAt(now);
        repository.save(entry);
        auditLogService.record(employer, "ADD_TALENT_POOL", "APPLICATION", applicationId, "REMOVED", "IN_POOL", null);
        return true;
    }

    @Transactional
    public void toggleShortlist(User employer, Long applicationId) {
        Application app = companyApp(employer, applicationId);
        app.setShortlisted(!app.isShortlisted());
        app.setUpdatedAt(LocalDateTime.now(clock));
        auditLogService.record(employer, "TOGGLE_SHORTLIST", "APPLICATION", applicationId, null, String.valueOf(app.isShortlisted()), null);
    }

    @Transactional
    public void toggleFavorite(User employer, Long applicationId) {
        Application app = companyApp(employer, applicationId);
        app.setFavorite(!app.isFavorite());
        app.setUpdatedAt(LocalDateTime.now(clock));
        auditLogService.record(employer, "TOGGLE_CANDIDATE_FAVORITE", "APPLICATION", applicationId, null, String.valueOf(app.isFavorite()), null);
    }

    private Application companyApp(User employer, Long id) {
        userService.assertCanManageCompany(employer);
        Application app = applicationRepository.findById(id).orElseThrow(() -> new BadRequestException("Không tìm thấy đơn #" + id));
        checkCompany(app, employer);
        return app;
    }
    private void checkCompany(Application app, User employer) {
        if (app.getCandidate() == null || app.getJob() == null || app.getJob().getCompany() == null || employer.getCompany() == null || !app.getJob().getCompany().getId().equals(employer.getCompany().getId())) {
            throw new BadRequestException("Bạn không có quyền quản lý ứng viên này.");
        }
    }
}
