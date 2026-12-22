package vn.chuyennghe.service;

import vn.chuyennghe.dto.request.JobRequest;
import vn.chuyennghe.model.entity.*;

import java.time.LocalDate;

/** Hàm dựng dữ liệu nhanh cho unit test. */
final class TestData {

    private TestData() {
    }

    static Company company(long id) {
        Company c = new Company();
        c.setId(id);
        c.setName("Công ty " + id);
        c.setVerified(true);
        return c;
    }

    static User user(long id, Role role) {
        User u = new User("u" + id + "@example.com", "hashed", "Người dùng " + id, role);
        u.setId(id);
        u.setEmailVerified(true);
        if (role == Role.EMPLOYER) u.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
        else u.setCompanyMembershipStatus(CompanyMembershipStatus.NONE);
        return u;
    }

    static User employer(long id, Company company, UserStatus status) {
        User u = user(id, Role.EMPLOYER);
        u.setCompany(company);
        u.setStatus(status);
        if (company != null && company.getOwner() == null && status == UserStatus.ACTIVE) {
            u.setCompanyMembershipStatus(CompanyMembershipStatus.OWNER);
            company.setOwner(u);
        }
        return u;
    }

    static Job job(long id, Company company, JobStatus status) {
        Job j = new Job();
        j.setId(id);
        j.setCompany(company);
        j.setStatus(status);
        j.setTitle("Lập trình viên");
        j.setIndustry("Công nghệ thông tin");
        j.setLocation("TP. Hồ Chí Minh");
        j.setDescription("Mô tả");
        j.setRequirements("Yêu cầu");
        j.setBenefits("Quyền lợi");
        j.setSalaryMin(10);
        j.setSalaryMax(20);
        j.setDeadline(LocalDate.now().plusDays(10));
        j.setQuantity(1);
        return j;
    }

    /** Form khớp hoàn toàn với {@link #job(long, Company, JobStatus)} — dùng để kiểm tra "không đổi gì". */
    static JobRequest formLike(Job j) {
        JobRequest f = new JobRequest();
        f.setId(j.getId());
        f.setTitle(j.getTitle());
        f.setIndustry(j.getIndustry());
        f.setLocation(j.getLocation());
        f.setEmploymentType(j.getEmploymentType());
        f.setLevel(j.getLevel());
        f.setSalaryMin(j.getSalaryMin());
        f.setSalaryMax(j.getSalaryMax());
        f.setNegotiable(j.isNegotiable());
        f.setDescription(j.getDescription());
        f.setRequirements(j.getRequirements());
        f.setBenefits(j.getBenefits());
        f.setDeadline(j.getDeadline());
        f.setQuantity(j.getQuantity());
        return f;
    }

    /** Hồ sơ có {@code filledFields}/6 mục được điền (mỗi mục ≈ 17%). */
    static CandidateProfile profile(User user, int filledFields) {
        CandidateProfile p = new CandidateProfile(user);
        if (filledFields > 0) p.setTitle("Frontend Dev");
        if (filledFields > 1) p.setPhone("0900000000");
        if (filledFields > 2) p.setSummary("Giới thiệu");
        if (filledFields > 3) p.setExperience("2 năm kinh nghiệm");
        if (filledFields > 4) p.setEducation("ĐH CNTT");
        if (filledFields > 5) p.setSkills("React, TS");
        return p;
    }
}
