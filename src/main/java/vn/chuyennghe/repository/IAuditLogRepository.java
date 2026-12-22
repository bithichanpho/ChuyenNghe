package vn.chuyennghe.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import vn.chuyennghe.model.entity.AuditLog;

import java.util.List;

public interface IAuditLogRepository extends JpaRepository<AuditLog, Long> {
    @EntityGraph(attributePaths = "actor")
    List<AuditLog> findTop100ByOrderByCreatedAtDesc();
    @EntityGraph(attributePaths = "actor")
    Page<AuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    @Query("""
        select l from AuditLog l
        where l.actor.id = :accountId
           or (l.entityType = 'USER' and l.entityId = :accountId)
        order by l.createdAt desc, l.id desc
        """)
    Page<AuditLog> findAccountActivity(@Param("accountId") Long accountId, Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    @Query("""
        select l from AuditLog l
        where (l.entityType = 'COMPANY' and l.entityId = :companyId)
           or (l.entityType = 'JOB' and l.entityId in
                (select j.id from Job j where j.company.id = :companyId))
           or (l.entityType = 'APPLICATION' and l.entityId in
                (select a.id from Application a where a.job.company.id = :companyId))
           or (l.entityType = 'INTERVIEW' and l.entityId in
                (select i.id from Interview i where i.application.job.company.id = :companyId))
           or (l.entityType = 'OFFER' and l.entityId in
                (select o.id from Offer o where o.application.job.company.id = :companyId))
           or l.companyContextId = :companyId
        order by l.createdAt desc, l.id desc
        """)
    Page<AuditLog> findCompanyActivity(@Param("companyId") Long companyId, Pageable pageable);
}
