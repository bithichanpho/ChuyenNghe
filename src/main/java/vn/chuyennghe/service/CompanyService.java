package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.BadRequestException;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.common.exception.ConflictException;
import vn.chuyennghe.common.exception.FieldValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.model.entity.CompanyMembershipStatus;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.ICompanyRepository;
import vn.chuyennghe.repository.IUserRepository;
import vn.chuyennghe.validation.ValidationPolicies;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.text.Normalizer;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CompanyService {

    private final ICompanyRepository companyRepository;
    private final IUserRepository userRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public List<Company> all() { return companyRepository.findAllByVerifiedTrueOrderByNameAsc(); }
    public List<Company> allForEmployer() { return companyRepository.findAllByOrderByNameAsc(); }
    public Company findPublicById(Long id) {
        return companyRepository.findByIdAndVerifiedTrue(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy công ty công khai #" + id));
    }
    public Company findById(Long id) {
        return companyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy công ty #" + id));
    }
    public long count() { return companyRepository.countByVerifiedTrue(); }
    public Optional<Company> findByName(String name) {
        if (name == null || name.isBlank()) return Optional.empty();
        return companyRepository.findByNormalizedName(normalizeName(name));
    }

    @Transactional
    public Company claimOrCreate(String name, String sector) {
        Optional<Company> existing = findByName(name);
        if (existing.isPresent()) {
            throw new BadRequestException("Công ty «" + existing.get().getName() + "» đã tồn tại. Hãy gửi yêu cầu tham gia để chủ công ty phê duyệt.");
        }
        Company company = new Company();
        company.setName(name.trim());
        company.setNormalizedName(normalizeName(name));
        company.setMark(initials(name));
        company.setSector(blankToNull(sector));
        company.setLocation("Việt Nam");
        company.setCreatedAt(LocalDateTime.now(clock));
        try {
            return companyRepository.saveAndFlush(company);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Tên công ty đã tồn tại trên hệ thống.");
        }
    }

    @Transactional
    public Company createForEmployer(User owner, String name, String sector, String sizeLabel,
                                     String location, String foundedYear, String about) {
        if (owner == null || !owner.isEmployer()) throw new BadRequestException("Chỉ nhà tuyển dụng mới được tạo công ty.");
        User lockedOwner = owner.getId() == null ? owner : userRepository.findByIdForUpdate(owner.getId())
                .orElseThrow(() -> new BadRequestException("Không tìm thấy tài khoản nhà tuyển dụng."));
        if (lockedOwner.getCompany() != null) throw new BadRequestException("Tài khoản đã gắn với một công ty hiện tại.");
        if (lockedOwner.getId() != null && companyRepository.existsByOwner_Id(lockedOwner.getId())) {
            throw new BadRequestException("Tài khoản này đã là chủ của một công ty.");
        }
        if (name == null || name.isBlank()) throw new FieldValidationException("name", "Vui lòng nhập tên công ty.");
        String trimmed = name.trim();
        if (trimmed.length() > 150) throw new FieldValidationException("name", "Tên công ty quá dài.");
        findByName(trimmed).ifPresent(existing -> { throw new FieldValidationException("name", "Công ty «" + existing.getName() + "» đã có trên hệ thống. Hãy gửi yêu cầu tham gia."); });
        Company company = new Company();
        company.setName(trimmed);
        company.setNormalizedName(normalizeName(trimmed));
        company.setMark(initials(trimmed));
        company.setSector(blankToNull(sector));
        company.setSizeLabel(blankToNull(sizeLabel));
        company.setLocation(blankToNull(location));
        company.setFoundedYear(validateFoundedYear(foundedYear));
        company.setAbout(blankToNull(about));
        company.setOwner(lockedOwner);
        company.setCreatedAt(LocalDateTime.now(clock));
        Company saved;
        try {
            saved = companyRepository.saveAndFlush(company);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Tên công ty đã tồn tại hoặc tài khoản đã là chủ của một công ty khác.");
        }
        auditLogService.record(lockedOwner, "CREATE_COMPANY", "COMPANY", saved.getId(), null, saved.getName(), "Tạo công ty mới và trở thành chủ công ty");
        return saved;
    }

    @Transactional
    public void updateForEmployer(User employer, String sector, String sizeLabel, String location,
                                  String foundedYear, String about, String valuesText,
                                  String gallery1, String gallery2, Long expectedVersion) {
        requireOwner(employer);
        // employer.getCompany() là entity detached (open-in-view=false) nên sửa trực tiếp sẽ không được lưu.
        Company company = findById(employer.getCompany().getId());
        if (expectedVersion == null || expectedVersion.longValue() != company.getVersion()) {
            throw new ConflictException("Hồ sơ công ty đã được cập nhật ở phiên khác. Vui lòng tải lại trang.");
        }
        company.setSector(blankToNull(sector));
        company.setSizeLabel(blankToNull(sizeLabel));
        company.setLocation(blankToNull(location));
        company.setFoundedYear(validateFoundedYear(foundedYear));
        company.setAbout(blankToNull(about));
        company.setValuesText(blankToNull(valuesText));
        company.setGallery1(validateGalleryFilename(gallery1, "gallery1"));
        company.setGallery2(validateGalleryFilename(gallery2, "gallery2"));
        auditLogService.record(employer, "UPDATE_COMPANY", "COMPANY", company.getId(), null, company.getName(), "Cập nhật hồ sơ công ty");
    }

    public void requireOwner(User user) {
        if (user == null || !user.isEmployer() || user.getCompany() == null || user.getCompany().getOwner() == null
                || !user.getCompany().getOwner().getId().equals(user.getId())
                || user.getCompanyMembershipStatus() != CompanyMembershipStatus.OWNER
                || user.getEffectiveCompanyMemberRole() != vn.chuyennghe.model.entity.CompanyMemberRole.OWNER
                || user.getStatus() != vn.chuyennghe.model.entity.UserStatus.ACTIVE
                || !user.isEmailVerified()
                || !user.getCompany().isVerified()) {
            throw new BadRequestException("Chỉ chủ công ty đã xác minh mới được quản lý hồ sơ và thành viên công ty.");
        }
    }

    private String initials(String name) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return ("" + parts[0].charAt(0) + parts[parts.length - 1].charAt(0)).toUpperCase(Locale.ROOT);
    }
    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    private String validateGalleryFilename(String value, String field) {
        String normalized = blankToNull(value);
        if (normalized == null) return null;
        if (!ValidationPolicies.isValidOptionalImageFilename(normalized)) {
            throw new FieldValidationException(field, "Tên ảnh phải là filename jpg, jpeg, png hoặc webp hợp lệ và không chứa đường dẫn.");
        }
        return normalized;
    }

    public String validateFoundedYear(String value) {
        String year = blankToNull(value);
        if (year == null) return null;
        if (!year.matches("\\d{4}")) throw new FieldValidationException("foundedYear", "Năm thành lập phải gồm 4 chữ số.");
        int parsed = Integer.parseInt(year);
        int currentYear = LocalDate.now(clock).getYear();
        if (parsed < 1000 || parsed > currentYear) {
            throw new FieldValidationException("foundedYear", "Năm thành lập phải từ 1000 đến " + currentYear + ".");
        }
        return year;
    }

    public static String normalizeName(String name) {
        if (name == null) return "";
        return Normalizer.normalize(name.trim(), Normalizer.Form.NFKC)
                .replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
