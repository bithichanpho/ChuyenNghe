package vn.chuyennghe.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import vn.chuyennghe.service.JobService;
import vn.chuyennghe.service.StoryService;

/**
 * Chuyên mục "Cẩm nang & chuyện nghề" (nội dung editorial).
 */
@Controller
@RequiredArgsConstructor
public class HandbookController {

    private final StoryService storyService;
    private final JobService jobService;

    @GetMapping("/handbook")
    public String list(Model model) {
        model.addAttribute("stories", storyService.all());
        return "handbook/index";
    }

    @GetMapping("/handbook/{id}")
    public String article(@PathVariable Long id, Model model) {
        model.addAttribute("story", storyService.findById(id));
        model.addAttribute("relatedJobs", jobService.featuredJobs());
        return "handbook/article";
    }
}
