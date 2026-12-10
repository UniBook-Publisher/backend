package com.unibook.publisher.dashboard;

import com.unibook.publisher.finance.api.FinanceStatsDto;
import com.unibook.publisher.finance.api.FinanceStatsService;
import com.unibook.publisher.identity.api.UserStatsDto;
import com.unibook.publisher.identity.api.UserStatsService;
import com.unibook.publisher.production.api.ProductionStatsDto;
import com.unibook.publisher.production.api.ProductionStatsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDashboardControllerTest {

    @Mock
    private ProductionStatsService productionStatsService;
    @Mock
    private FinanceStatsService financeStatsService;
    @Mock
    private UserStatsService userStatsService;

    @InjectMocks
    private AdminDashboardController controller;

    @Test
    void getDashboard_aggregatesProductionFinanceAndUserStats() {
        var production = new ProductionStatsDto(
                10, 2, 1, 3, 1, 1, 2, 0,
                25, 60, 4, 15, List.of(), List.of()
        );
        var finance = new FinanceStatsDto(
                5, 2, 2, 1, 3, 2,
                new BigDecimal("5000.00"), new BigDecimal("3000.00"), new BigDecimal("10.00"),
                List.of()
        );
        var users = new UserStatsDto(15L, 8L, 3L, 1L, 1L, 1L, 1L);

        when(productionStatsService.getStats()).thenReturn(production);
        when(financeStatsService.getStats()).thenReturn(finance);
        when(userStatsService.getStats()).thenReturn(users);

        ResponseEntity<AdminDashboardResponse> response = controller.getDashboard();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().production()).isEqualTo(production);
        assertThat(response.getBody().finance()).isEqualTo(finance);
        assertThat(response.getBody().users()).isEqualTo(users);
    }
}
