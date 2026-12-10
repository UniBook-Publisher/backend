package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.identity.api.UserStatsDto;
import com.unibook.publisher.identity.api.UserStatsService;
import com.unibook.publisher.identity.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserStatsServiceImpl implements UserStatsService {
    private final UserRepository userRepository;

    public UserStatsServiceImpl(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserStatsDto getStats() {
        return new UserStatsDto(
                userRepository.count(),
                userRepository.countByRole(UserRole.AUTHOR),
                userRepository.countByRole(UserRole.EDITOR),
                userRepository.countByRole(UserRole.CHIEF_EDITOR),
                userRepository.countByRole(UserRole.DESIGNER),
                userRepository.countByRole(UserRole.ACCOUNTANT),
                userRepository.countByRole(UserRole.ADMIN)
        );
    }
}
