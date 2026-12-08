package com.unibook.publisher.identity.api;

import com.unibook.publisher.common.enums.UserRole;

import java.util.*;

public interface UserLookupService {
    Optional<UserSummary> findById(UUID id);

    Map<UUID, UserSummary> findAllByIds(Collection<UUID> ids);
    
    List<UserSummary> findAllByRole(UserRole role);
}
