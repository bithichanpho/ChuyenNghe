package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import vn.chuyennghe.model.entity.Company;
import vn.chuyennghe.service.CompanyService;
import vn.chuyennghe.service.JobService;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Trang công ty công khai.
 */
@Controller
@RequiredArgsConstructor
public class CompanyController {

    private final CompanyService companyService;
    private final JobService jobService;

    @GetMapping("/companies")
    public String list(Model model) {
        var companies = companyService.all();
        Map<Long, Long> jobCounts = new LinkedHashMap<>();
        var groupedCounts = jobService.publicJobCountsByCompany();
        companies.forEach(company -> jobCounts.put(company.getId(), groupedCounts.getOrDefault(company.getId(), 0L)));
        model.addAttribute("companies", companies);
        model.addAttribute("jobCounts", jobCounts);
        return "companies/index";
    }

    @GetMapping("/companies/{id}")
    public String detail(@PathVariable Long id, Model model) {
        Company company = companyService.findPublicById(id);
        model.addAttribute("company", company);
        model.addAttribute("companyJobs", jobService.jobsOfCompany(id));
        model.addAttribute("openCount", jobService.countActiveJobsOfCompany(id));
        return "companies/detail";
    }
}
