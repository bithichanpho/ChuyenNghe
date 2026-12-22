package vn.chuyennghe.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.chuyennghe.model.entity.Role;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.repository.IUserRepository;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserDetailsServiceImplTest {

    @Mock IUserRepository userRepository;
    @InjectMocks UserDetailsServiceImpl service;

    @Test
    void unverifiedUserCannotAuthenticate() {
        User user = new User("new@example.com", "hashed", "New User", Role.CANDIDATE);
        user.setEmailVerified(false);
        when(userRepository.findByEmail("new@example.com")).thenReturn(Optional.of(user));

        var details = service.loadUserByUsername("new@example.com");

        assertFalse(details.isEnabled());
    }

    @Test
    void verifiedUserCanAuthenticateWhenNotLocked() {
        User user = new User("verified@example.com", "hashed", "Verified User", Role.CANDIDATE);
        user.setEmailVerified(true);
        when(userRepository.findByEmail("verified@example.com")).thenReturn(Optional.of(user));

        var details = service.loadUserByUsername("verified@example.com");

        assertTrue(details.isEnabled());
        assertTrue(details.isAccountNonLocked());
    }
}
