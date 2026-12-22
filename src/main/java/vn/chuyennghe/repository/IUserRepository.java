package vn.chuyennghe.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.CompanyMemberRole;
import vn.chuyennghe.model.entity.CompanyMembershipStatus;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface IUserRepository extends JpaRepository<User, Long> {

    @EntityGraph(attributePaths = "company")
    @Query("select u from User u where u.id = :id")
    Optional<User> findForAdminDetail(@Param("id") Long id);

    Optional<User> findByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForUpdate(@Param("id") Long id);
    boolean existsByEmail(String email);
    long countByStatus(UserStatus status);
    long countByRole(Role role);

    List<User> findByCompanyIdAndCompanyMembershipStatusOrderByCreatedAtAsc(Long companyId, CompanyMembershipStatus status);
    List<User> findByCompanyIdAndCompanyMembershipStatusAndEmailVerifiedTrueOrderByCreatedAtAsc(Long companyId, CompanyMembershipStatus status);

    List<User> findByCompanyIdOrderByCreatedAtAsc(Long companyId);

    Page<User> findByCompanyIdOrderByCreatedAtAsc(Long companyId, Pageable pageable);

    List<User> findByCompanyIdAndCompanyMembershipStatusInOrderByFullNameAsc(Long companyId, List<CompanyMembershipStatus> statuses);

    @Query("""
            select u from User u
            where u.company.id = :companyId
              and u.id <> :excludedUserId
              and u.role = vn.chuyennghe.model.entity.Role.EMPLOYER
              and u.status = vn.chuyennghe.model.entity.UserStatus.ACTIVE
              and u.emailVerified = true
              and u.companyMembershipStatus in :membershipStatuses
              and u.companyMemberRole in :roles
            order by case when u.companyMemberRole = vn.chuyennghe.model.entity.CompanyMemberRole.RECRUITER then 0 else 1 end, u.fullName asc
            """)
    List<User> findActiveCompanyStaffForReplacement(
            @Param("companyId") Long companyId,
            @Param("excludedUserId") Long excludedUserId,
            @Param("membershipStatuses") Collection<CompanyMembershipStatus> membershipStatuses,
            @Param("roles") Collection<CompanyMemberRole> roles);

    @Query("""
            select u from User u
            where u.company.id = :companyId
              and u.companyMembershipStatus in :membershipStatuses
              and u.status = :status
              and (u.companyMemberRole in :roles or u.companyMemberRole is null)
            order by u.fullName asc
            """)
    List<User> findActiveInterviewers(
            @Param("companyId") Long companyId,
            @Param("membershipStatuses") Collection<CompanyMembershipStatus> membershipStatuses,
            @Param("roles") Collection<CompanyMemberRole> roles,
            @Param("status") UserStatus status);

    boolean existsByCompanyIdAndCompanyMembershipStatus(Long companyId, CompanyMembershipStatus status);

    @Query("""
            select u from User u
            where (:q is null or :q = ''
                   or lower(u.fullName) like lower(concat('%', :q, '%'))
                   or lower(u.email) like lower(concat('%', :q, '%')))
              and (:role is null or u.role = :role)
              and (:status is null or u.status = :status)
            order by u.createdAt desc
            """)
    Page<User> searchAccounts(@Param("q") String q, @Param("role") Role role,
                              @Param("status") UserStatus status, Pageable pageable);
}
