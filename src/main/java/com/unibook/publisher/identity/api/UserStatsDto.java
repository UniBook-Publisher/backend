package com.unibook.publisher.identity.api;

public record UserStatsDto(
        long totalUsers,
        long authors,
        long editors,
        long chiefEditors,
        long designers,
        long accountants,
        long admins
) {
}
