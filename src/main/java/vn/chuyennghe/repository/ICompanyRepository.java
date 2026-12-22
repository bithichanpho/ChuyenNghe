package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import vn.chuyennghe.model.entity.Company;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;

/**
 * Truy vấn công ty.
 */
public interface ICompanyRepository extends JpaRepository<Company, Long> {

    @EntityGraph(attributePaths = "owner")
    @Query("select c from Company c where c.id = :id")
    Optional<Company> findForAdminDetail(@Param("id") Long id);

    List<Company> findAllByVerifiedTrueOrderByNameAsc();

    List<Company> findAllByOrderByNameAsc();

    Optional<Company> findByIdAndVerifiedTrue(Long id);

    long countByVerifiedTrue();

    /** Tìm công ty theo tên (không phân biệt hoa/thường) — phục vụ chống trùng khi đăng ký / tham gia. */
    Optional<Company> findFirstByNameIgnoreCase(String name);

    Optional<Company> findByNormalizedName(String normalizedName);

    /** Kiểm tra một user đã là owner của công ty khác hay chưa. */
    boolean existsByOwner_Id(Long ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Company c where c.id = :id")
    Optional<Company> findByIdForUpdate(@Param("id") Long id);
}
