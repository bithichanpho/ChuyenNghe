package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import vn.chuyennghe.model.entity.EmploymentType;
import vn.chuyennghe.model.entity.Job;
import vn.chuyennghe.model.entity.JobLevel;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.service.ApplicationService;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.SavedJobService;
import vn.chuyennghe.service.UserService;

/**
 * Trang việc làm công khai: danh sách + tìm kiếm & bộ lọc, trang chi tiết.
 */
@Controller
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;
    private final UserService userService;
    private final ApplicationService applicationService;
    private final SavedJobService savedJobService;

    @GetMapping("/jobs")
    public String list(@RequestParam(required = false) String q,
                       @RequestParam(required = false) String industry,
                       @RequestParam(required = false) String location,
                       @RequestParam(required = false) String type,
                       @RequestParam(required = false) String level,
                       @RequestParam(name = "salary", required = false, defaultValue = "any") String salary,
                       @RequestParam(name = "sort", required = false, defaultValue = "new") String sort,
                       @RequestParam(name = "date", required = false) String date,
                       @RequestParam(name = "page", required = false, defaultValue = "0") String page,
                       Model model) {
        String normalizedQ = q == null ? null : q.trim();
        String normalizedIndustry = industry == null ? null : industry.trim();
        String normalizedLocation = location == null ? null : location.trim();
        EmploymentType parsedType = parseEmploymentType(type);
        JobLevel parsedLevel = parseJobLevel(level);
        int rawPage = parsePage(page);
        int parsedPage = Math.max(rawPage, 0);
        String parsedSalary = parseSalaryBand(salary);
        String parsedSort = parseSort(sort);
        String parsedDate = parseDate(date);
        if (normalizedQ != null && normalizedQ.length() > 100) normalizedQ = normalizedQ.substring(0, 100);
        if (normalizedIndustry != null && normalizedIndustry.length() > 120) normalizedIndustry = normalizedIndustry.substring(0, 120);
        if (normalizedLocation != null && normalizedLocation.length() > 120) normalizedLocation = normalizedLocation.substring(0, 120);
        model.addAttribute("jobPage", jobService.search(normalizedQ, normalizedIndustry, normalizedLocation, parsedType, parsedLevel, parsedSalary, parsedSort, parsedDate, parsedPage));
        model.addAttribute("q", normalizedQ);
        model.addAttribute("fIndustry", normalizedIndustry);
        model.addAttribute("fLocation", normalizedLocation);
        model.addAttribute("fType", parsedType);
        model.addAttribute("fLevel", parsedLevel);
        if (q != null && q.trim().length() > 100) model.addAttribute("qFilterError", "Từ khoá tìm kiếm không được vượt quá 100 ký tự.");
        if (industry != null && industry.trim().length() > 120) model.addAttribute("industryFilterError", "Ngành nghề không hợp lệ hoặc quá dài.");
        if (location != null && location.trim().length() > 120) model.addAttribute("locationFilterError", "Địa điểm không hợp lệ hoặc quá dài.");
        if (type != null && !type.isBlank() && parsedType == null) model.addAttribute("typeFilterError", "Loại hình làm việc không hợp lệ.");
        if (level != null && !level.isBlank() && parsedLevel == null) model.addAttribute("levelFilterError", "Cấp bậc không hợp lệ.");
        if (salary != null && !salary.isBlank() && !salary.trim().equalsIgnoreCase(parsedSalary)) model.addAttribute("salaryFilterError", "Mức lương lọc không hợp lệ.");
        if (sort != null && !sort.isBlank() && !sort.trim().equalsIgnoreCase(parsedSort)) model.addAttribute("sortFilterError", "Cách sắp xếp không hợp lệ.");
        if (rawPage < 0) model.addAttribute("pageFilterError", "Trang không hợp lệ. Đã chuyển về trang đầu tiên.");
        model.addAttribute("fSalary", parsedSalary);
        model.addAttribute("fSort", parsedSort);
        model.addAttribute("fDate", parsedDate);
        if (date != null && !date.isBlank() && !date.trim().equalsIgnoreCase(parsedDate)) model.addAttribute("dateFilterError", "Bộ lọc ngày đăng không hợp lệ.");
        return "jobs/index";
    }

    private EmploymentType parseEmploymentType(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return EmploymentType.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); } catch (IllegalArgumentException ex) { return null; }
    }

    private JobLevel parseJobLevel(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return JobLevel.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT)); } catch (IllegalArgumentException ex) { return null; }
    }

    private String parseSalaryBand(String raw) {
        if (raw == null || raw.isBlank() || "any".equalsIgnoreCase(raw)) return "any";
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "lt10", "10-20", "gt20" -> raw.trim().toLowerCase(java.util.Locale.ROOT);
            default -> "any";
        };
    }

    private String parseSort(String raw) {
        if (raw == null || raw.isBlank()) return "new";
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "salary" -> "salary";
            case "relevance" -> "relevance";
            default -> "new";
        };
    }

    private String parseDate(String raw) {
        if (raw == null || raw.isBlank()) return "";
        return switch (raw.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "24h", "7d", "30d" -> raw.trim().toLowerCase(java.util.Locale.ROOT);
            default -> "";
        };
    }

    private int parsePage(String raw) {
        if (raw == null || raw.isBlank()) return 0;
        try {
            int value = Integer.parseInt(raw.trim());
            return value < 0 ? -1 : value;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    @GetMapping("/jobs/{id}")
    public String detail(@PathVariable Long id, Authentication auth, Model model, HttpServletRequest request) {
        Job job = jobService.openJob(id);
        countViewOncePerWindow(id, request);
        model.addAttribute("job", job);
        model.addAttribute("similarJobs", jobService.similarJobs(job));
        model.addAttribute("saved", false);
        model.addAttribute("applied", false);
        model.addAttribute("hasPreviousApplication", false);
        model.addAttribute("reapplyAvailable", false);

        if (auth != null && !(auth instanceof AnonymousAuthenticationToken)) {
            User user = userService.findByEmailOrNull(auth.getName());
            if (user != null && user.isCandidate()) {
                model.addAttribute("saved", savedJobService.isSaved(user.getId(), job.getId()));
                model.addAttribute("applied", applicationService.hasApplied(user.getId(), job.getId()));
                model.addAttribute("hasPreviousApplication", applicationService.hasPreviousApplication(user.getId(), job.getId()));
                model.addAttribute("reapplyAvailable", applicationService.canReapply(user.getId(), job.getId()));
            }
        }
        return "jobs/detail";
    }

    @SuppressWarnings("unchecked")
    private void countViewOncePerWindow(Long jobId, HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        Map<Long, Long> viewed = (Map<Long, Long>) session.getAttribute("JOB_VIEW_TIMES");
        if (viewed == null) { viewed = new HashMap<>(); session.setAttribute("JOB_VIEW_TIMES", viewed); }
        long now = Instant.now().getEpochSecond();
        viewed.entrySet().removeIf(e -> now - e.getValue() >= 30);
        Long last = viewed.get(jobId);
        if (last == null || now - last >= 30) {
            jobService.countView(jobId);
            viewed.put(jobId, now);
        }
        while (viewed.size() > 50) {
            Long oldest = viewed.entrySet().stream().min(Map.Entry.comparingByValue()).orElseThrow().getKey();
            viewed.remove(oldest);
        }
    }
}
