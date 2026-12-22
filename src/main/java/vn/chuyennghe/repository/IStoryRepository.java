package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.Story;

import java.util.List;

public interface IStoryRepository extends JpaRepository<Story, Long> {

    List<Story> findAllByOrderByPublishedAtDesc();

    boolean existsByTitle(String title);

    List<Story> findTop2ByFeaturedFalseOrderByPublishedAtDesc();

    List<Story> findTop2ByOrderByPublishedAtDesc();
}