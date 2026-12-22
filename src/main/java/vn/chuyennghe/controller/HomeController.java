package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import vn.chuyennghe.common.legal.LegalConsentVersions;
import vn.chuyennghe.service.CompanyService;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.StoryService;

/**
 * Trang chủ công khai.
 */
@Controller
@RequiredArgsConstructor
public class HomeController {

    private final JobService jobService;
    private final StoryService storyService;
    private final CompanyService companyService;

    @GetMapping("/")
    public String home(Model model) {
        model.addAttribute("latestJobs", jobService.latestJobs());
        model.addAttribute("featuredJobs", jobService.featuredJobs());
        model.addAttribute("stories", storyService.forHome());
        model.addAttribute("companies", companyService.all().stream().limit(4).toList());
        model.addAttribute("activeJobCount", jobService.countPublicActive());
        model.addAttribute("companyCount", companyService.count());
        return "index";
    }

    @GetMapping("/terms")
    public String terms(Model model) {
        model.addAttribute("legalVersion", LegalConsentVersions.TERMS);
        return "legal/terms";
    }

    @GetMapping("/privacy")
    public String privacy(Model model) {
        model.addAttribute("legalVersion", LegalConsentVersions.PRIVACY);
        return "legal/privacy";
    }
}
