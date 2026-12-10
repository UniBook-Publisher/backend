package com.unibook.publisher.dashboard;

import com.unibook.publisher.finance.api.FinanceStatsDto;
import com.unibook.publisher.finance.api.FinanceStatsService;
import com.unibook.publisher.identity.api.UserStatsDto;
import com.unibook.publisher.identity.api.UserStatsService;
import com.unibook.publisher.production.api.ProductionStatsDto;
import com.unibook.publisher.production.api.ProductionStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Administration", description = "Administrative operations: staff accounts, user removal, and dashboard")
public class AdminDashboardController {
    private final ProductionStatsService productionStatsService;
    private final FinanceStatsService financeStatsService;
    private final UserStatsService userStatsService;

    public AdminDashboardController(
            ProductionStatsService productionStatsService,
            FinanceStatsService financeStatsService,
            UserStatsService userStatsService
    ) {
        this.productionStatsService = productionStatsService;
        this.financeStatsService = financeStatsService;
        this.userStatsService = userStatsService;
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Get aggregated admin dashboard statistics", description = "Asynchronously aggregates production, finance, and user statistics. Administrator only")
    @ApiResponse(responseCode = "200", description = "Dashboard statistics retrieved")
    @ApiResponse(responseCode = "403", description = "Only an administrator can view the dashboard", content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    public ResponseEntity<AdminDashboardResponse> getDashboard() {
        CompletableFuture<ProductionStatsDto> productionFuture = CompletableFuture
                .supplyAsync(productionStatsService::getStats)
                .orTimeout(5, TimeUnit.SECONDS);
        CompletableFuture<FinanceStatsDto> financeFuture = CompletableFuture
                .supplyAsync(financeStatsService::getStats)
                .orTimeout(5, TimeUnit.SECONDS);
        CompletableFuture<UserStatsDto> usersFuture = CompletableFuture
                .supplyAsync(userStatsService::getStats)
                .orTimeout(5, TimeUnit.SECONDS);
        CompletableFuture.allOf(productionFuture, financeFuture, usersFuture).join();
        return ResponseEntity.ok(new AdminDashboardResponse(
                productionFuture.join(),
                financeFuture.join(),
                usersFuture.join()
        ));
    }
}
