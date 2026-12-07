package com.example.project_charity.service;

import com.example.project_charity.model.User;
import com.example.project_charity.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService userService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setPoints(100);
    }

    @Test
    void addPointsIncreasesBalance() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        User result = userService.addPoints(1L, 25);

        assertThat(result.getPoints()).isEqualTo(125);
    }

    @Test
    void addZeroPointsThrows() {
        assertThatThrownBy(() -> userService.addPoints(1L, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");

        verifyNoInteractions(userRepository);
    }

    @Test
    void addNegativePointsThrows() {
        assertThatThrownBy(() -> userService.addPoints(1L, -5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Amount must be positive");

        verifyNoInteractions(userRepository);
    }

    @Test
    void addPointsToUnknownUserThrows() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.addPoints(99L, 10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("User not found: 99");
    }
}
