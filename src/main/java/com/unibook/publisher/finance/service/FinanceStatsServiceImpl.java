package com.unibook.publisher.finance.service;

import com.unibook.publisher.common.enums.ContractStatus;
import com.unibook.publisher.finance.api.FinanceStatsDto;
import com.unibook.publisher.finance.api.FinanceStatsService;
import com.unibook.publisher.finance.repository.ContractRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.RoundingMode;

@Service
public class FinanceStatsServiceImpl implements FinanceStatsService {
    private final ContractRepository contractRepository;

    public FinanceStatsServiceImpl(ContractRepository contractRepository) {
        this.contractRepository = contractRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public FinanceStatsDto getStats() {
        var recentContracts = contractRepository.findTop5ByOrderByCreatedAtDesc().stream()
                .map(c -> new FinanceStatsDto.RecentContractItem(
                        c.getId(),
                        c.getManuscriptId(),
                        c.getTitle(),
                        c.getStatus(),
                        c.getRoyaltyPercent(),
                        c.getAdvancePayment(),
                        c.getAuthorConfirmedAt() != null,
                        c.getCreatedAt()
                ))
                .toList();

        return new FinanceStatsDto(
                contractRepository.count(),
                contractRepository.countByStatus(ContractStatus.DRAFT),
                contractRepository.countByStatus(ContractStatus.ACTIVE),
                contractRepository.countByStatus(ContractStatus.TERMINATED),
                contractRepository.countByAuthorConfirmedAtIsNotNull(),
                contractRepository.countByStatusAndAuthorConfirmedAtIsNull(ContractStatus.DRAFT),
                contractRepository.sumAdvancePayments().setScale(2, RoundingMode.HALF_UP),
                contractRepository.sumAdvancePaymentsByStatus(ContractStatus.ACTIVE).setScale(2, RoundingMode.HALF_UP),
                contractRepository.averageRoyaltyPercent().setScale(2, RoundingMode.HALF_UP),
                recentContracts
        );
    }
}
