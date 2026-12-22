package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.chuyennghe.common.exception.ResourceNotFoundException;
import vn.chuyennghe.model.entity.Story;
import vn.chuyennghe.repository.IStoryRepository;

import java.util.List;

/**
 * Nghiệp vụ bài viết chuyên mục "Chuyện nghề".
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StoryService {

    private final IStoryRepository storyRepository;

    public List<Story> all() {
        return storyRepository.findAllByOrderByPublishedAtDesc();
    }

    public Story findById(Long id) {
        return storyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy bài viết #" + id));
    }

    public static final int HOME_STORY_COUNT = 4;

    public List<Story> forHome() {
        return storyRepository.findAllByOrderByPublishedAtDesc().stream()
                .limit(HOME_STORY_COUNT).toList();
    }
}