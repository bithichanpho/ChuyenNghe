package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.chuyennghe.model.entity.CandidateProfile;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.ICandidateProfileRepository;
import vn.chuyennghe.dto.request.ProfileRequest;
import vn.chuyennghe.common.exception.FieldValidationException;
import vn.chuyennghe.validation.ValidationPolicies;

import java.time.LocalDateTime;
import java.time.Clock;

/**
 * Nghiệp vụ hồ sơ / CV ứng viên.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CandidateProfileService {

    private final ICandidateProfileRepository profileRepository;
    private final FileStorageService fileStorageService;
    private final AuditLogService auditLogService;
    private final Clock clock;

    /**
     * Lấy hồ sơ của ứng viên; nếu chưa có (dữ liệu cũ) thì tạo mới.
     */
    @Transactional
    public CandidateProfile getOrCreate(User user) {
        return profileRepository.findByUser(user)
                .orElseGet(() -> profileRepository.save(new CandidateProfile(user)));
    }

    @Transactional
    public CandidateProfile updateFromForm(User user, ProfileRequest form) {
        CandidateProfile profile = getOrCreate(user);
        profile.setTitle(trim(form.getTitle()));
        String phone = ValidationPolicies.normalizePhone(form.getPhone());
        if (!ValidationPolicies.isValidOptionalPhone(phone)) {
            throw new FieldValidationException("phone", "Số điện thoại chưa đúng định dạng.");
        }
        profile.setPhone(phone);
        profile.setSummary(trim(form.getSummary()));
        profile.setExperience(trim(form.getExperience()));
        profile.setExperienceYears(form.getExperienceYears());
        profile.setEducation(trim(form.getEducation()));
        profile.setSkills(trim(form.getSkills()));
        profile.setUpdatedAt(LocalDateTime.now(clock));
        profile.setOnboardingCompleted(true);
        return profile;
    }



    @Transactional
    public void skipOnboarding(User user) {
        CandidateProfile profile = getOrCreate(user);
        profile.setOnboardingCompleted(true);
        profile.setUpdatedAt(LocalDateTime.now(clock));
    }

    public java.util.List<String> missingRequiredFields(User user) {
        CandidateProfile p = getOrCreate(user);
        java.util.List<String> missing = new java.util.ArrayList<>();
        if (blank(p.getTitle())) missing.add("Chức danh / vị trí mong muốn");
        if (blank(p.getPhone())) missing.add("Số điện thoại");
        if (blank(p.getSummary())) missing.add("Giới thiệu bản thân");
        if (blank(p.getExperience())) missing.add("Kinh nghiệm làm việc");
        if (blank(p.getEducation())) missing.add("Học vấn");
        if (blank(p.getSkills())) missing.add("Kỹ năng");
        return missing;
    }

    private boolean blank(String s) {
        return s == null || s.isBlank();
    }

    @Transactional
    public CandidateProfile uploadCv(User user, MultipartFile file) {
        CandidateProfile profile = getOrCreate(user);
        String oldPath = profile.getCvStoredPath();
        FileStorageService.StoredFile stored = fileStorageService.storeCandidateCv(file);
        profile.setCvOriginalName(stored.originalName());
        profile.setCvStoredPath(stored.storedPath());
        LocalDateTime now = LocalDateTime.now(clock);
        profile.setCvUploadedAt(now);
        profile.setUpdatedAt(now);
        auditLogService.record(user, "UPLOAD_CV", "CANDIDATE_PROFILE", profile.getId(), null,
                stored.originalName(), "Tải CV PDF");
        if (oldPath != null && !oldPath.isBlank() && !oldPath.equals(stored.storedPath())) {
            fileStorageService.deleteAfterCommit(oldPath);
        }
        return profile;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
