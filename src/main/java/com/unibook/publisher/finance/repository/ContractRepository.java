package com.unibook.publisher.finance.repository;

import com.unibook.publisher.common.enums.ContractStatus;
import com.unibook.publisher.finance.entity.Contract;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ContractRepository extends JpaRepository<Contract, UUID> {
    Optional<Contract> findByManuscriptId(UUID manuscriptId);

    long countByStatus(ContractStatus status);

    long countByAuthorConfirmedAtIsNotNull();

    long countByStatusAndAuthorConfirmedAtIsNull(ContractStatus status);

    @Query("SELECT COALESCE(SUM(c.advancePayment), 0) FROM Contract c")
    BigDecimal sumAdvancePayments();

    @Query("SELECT COALESCE(SUM(c.advancePayment), 0) FROM Contract c WHERE c.status = :status")
    BigDecimal sumAdvancePaymentsByStatus(@Param("status") ContractStatus status);

    @Query("SELECT COALESCE(AVG(c.royaltyPercent), 0) FROM Contract c")
    BigDecimal averageRoyaltyPercent();

    List<Contract> findTop5ByOrderByCreatedAtDesc();
}
