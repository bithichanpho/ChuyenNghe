package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.ApplicationEvent;

/**
 * Truy vấn sự kiện (mốc) của đơn ứng tuyển.
 */
public interface IApplicationEventRepository extends JpaRepository<ApplicationEvent, Long> {
}
