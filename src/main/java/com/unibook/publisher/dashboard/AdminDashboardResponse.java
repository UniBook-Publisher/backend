package com.unibook.publisher.dashboard;

import com.unibook.publisher.finance.api.FinanceStatsDto;
import com.unibook.publisher.identity.api.UserStatsDto;
import com.unibook.publisher.production.api.ProductionStatsDto;

public record AdminDashboardResponse(
        ProductionStatsDto production,
        FinanceStatsDto finance,
        UserStatsDto users
) {
}
