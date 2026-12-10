package com.unibook.publisher.identity.service;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.identity.api.UserStatsDto;
import com.unibook.publisher.identity.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserStatsServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserStatsServiceImpl service;

    @Test
    void getStats_returnsTotalAndPerRoleCounts() {
        when(userRepository.count()).thenReturn(15L);
        when(userRepository.countByRole(UserRole.AUTHOR)).thenReturn(8L);
        when(userRepository.countByRole(UserRole.EDITOR)).thenReturn(3L);
        when(userRepository.countByRole(UserRole.CHIEF_EDITOR)).thenReturn(1L);
        when(userRepository.countByRole(UserRole.DESIGNER)).thenReturn(1L);
        when(userRepository.countByRole(UserRole.ACCOUNTANT)).thenReturn(1L);
        when(userRepository.countByRole(UserRole.ADMIN)).thenReturn(1L);

        UserStatsDto result = service.getStats();

        assertThat(result).isEqualTo(new UserStatsDto(15L, 8L, 3L, 1L, 1L, 1L, 1L));
    }
}
