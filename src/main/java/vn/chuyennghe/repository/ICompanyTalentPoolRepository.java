package vn.chuyennghe.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import vn.chuyennghe.model.entity.CompanyTalentPoolEntry;

import java.util.Optional;
import java.util.Collection;
import java.util.List;

public interface ICompanyTalentPoolRepository extends JpaRepository<CompanyTalentPoolEntry, Long> {
    Optional<CompanyTalentPoolEntry> findByCompanyIdAndCandidateId(Long companyId, Long candidateId);
    long countByCompanyId(Long companyId);

    List<CompanyTalentPoolEntry> findByCompanyIdAndCandidateIdIn(Long companyId, Collection<Long> candidateIds);
}
