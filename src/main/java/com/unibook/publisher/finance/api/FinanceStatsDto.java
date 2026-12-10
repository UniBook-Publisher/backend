package com.unibook.publisher.finance.api;

import com.unibook.publisher.common.enums.ContractStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FinanceStatsDto(
        long totalContracts,
        long draftContracts,
        long activeContracts,
        long terminatedContracts,
        long confirmedContracts,
        long awaitingConfirmationContracts,
        BigDecimal totalAdvancePayments,
        BigDecimal activeAdvancePayments,
        BigDecimal averageRoyaltyPercent,
        List<RecentContractItem> recentContracts
) {
    public record RecentContractItem(
            UUID contractId,
            UUID manuscriptId,
            String title,
            ContractStatus status,
            BigDecimal royaltyPercent,
            BigDecimal advancePayment,
            boolean authorConfirmed,
            Instant createdAt
    ) {
    }
}
