package vn.chuyennghe.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import vn.chuyennghe.model.entity.User;
import vn.chuyennghe.model.entity.UserStatus;
import vn.chuyennghe.repository.IUserRepository;

import vn.chuyennghe.validation.ValidationPolicies;

/**
 * Cầu nối giữa tài khoản trong database và Spring Security.
 * <p>Đăng nhập bằng email; tài khoản bị "Tạm khoá" được đánh dấu {@code accountLocked}
 * nên không thể đăng nhập (và mọi phiên đang mở bị chặn bởi {@link vn.chuyennghe.security.AccountStatusFilter}).
 */
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final IUserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(ValidationPolicies.normalizeEmail(email))
                .orElseThrow(() -> new UsernameNotFoundException("Không tìm thấy tài khoản: " + email));
        return org.springframework.security.core.userdetails.User.builder()
                .username(user.getEmail())
                .password(user.getPassword())
                .roles(user.getRole().name())
                .accountLocked(user.getStatus() == UserStatus.LOCKED)
                .disabled(!user.isEmailVerified())
                .build();
    }
}
