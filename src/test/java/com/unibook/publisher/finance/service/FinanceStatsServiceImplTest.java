package com.unibook.publisher.finance.service;

import com.unibook.publisher.common.enums.ContractStatus;
import com.unibook.publisher.finance.api.FinanceStatsDto;
import com.unibook.publisher.finance.entity.Contract;
import com.unibook.publisher.finance.repository.ContractRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceStatsServiceImplTest {

    @Mock
    private ContractRepository contractRepository;

    @InjectMocks
    private FinanceStatsServiceImpl service;

    @Test
    void getStats_returnsAggregatedContractMetrics() {
        var now = Instant.now();
        var confirmedContract = new Contract(
                UUID.randomUUID(), UUID.randomUUID(), "Book A", UUID.randomUUID(),
                new BigDecimal("12.00"), new BigDecimal("5000.00"),
                ContractStatus.ACTIVE, now, now
        );
        var unconfirmedContract = new Contract(
                UUID.randomUUID(), UUID.randomUUID(), "Book B", UUID.randomUUID(),
                new BigDecimal("10.00"), new BigDecimal("2000.00"),
                ContractStatus.DRAFT, null, now
        );

        when(contractRepository.count()).thenReturn(10L);
        when(contractRepository.countByStatus(ContractStatus.DRAFT)).thenReturn(3L);
        when(contractRepository.countByStatus(ContractStatus.ACTIVE)).thenReturn(6L);
        when(contractRepository.countByStatus(ContractStatus.TERMINATED)).thenReturn(1L);
        when(contractRepository.countByAuthorConfirmedAtIsNotNull()).thenReturn(7L);
        when(contractRepository.countByStatusAndAuthorConfirmedAtIsNull(ContractStatus.DRAFT)).thenReturn(2L);
        when(contractRepository.sumAdvancePayments()).thenReturn(new BigDecimal("15000.5"));
        when(contractRepository.sumAdvancePaymentsByStatus(ContractStatus.ACTIVE)).thenReturn(new BigDecimal("11000.0"));
        when(contractRepository.averageRoyaltyPercent()).thenReturn(new BigDecimal("12.345"));
        when(contractRepository.findTop5ByOrderByCreatedAtDesc()).thenReturn(List.of(confirmedContract, unconfirmedContract));

        FinanceStatsDto result = service.getStats();

        assertThat(result.totalContracts()).isEqualTo(10L);
        assertThat(result.draftContracts()).isEqualTo(3L);
        assertThat(result.activeContracts()).isEqualTo(6L);
        assertThat(result.terminatedContracts()).isEqualTo(1L);
        assertThat(result.confirmedContracts()).isEqualTo(7L);
        assertThat(result.awaitingConfirmationContracts()).isEqualTo(2L);
        assertThat(result.totalAdvancePayments()).isEqualByComparingTo("15000.50");
        assertThat(result.activeAdvancePayments()).isEqualByComparingTo("11000.00");
        assertThat(result.averageRoyaltyPercent()).isEqualByComparingTo("12.35");
        assertThat(result.recentContracts()).hasSize(2);
        assertThat(result.recentContracts().get(0).authorConfirmed()).isTrue();
        assertThat(result.recentContracts().get(1).authorConfirmed()).isFalse();
    }
}
