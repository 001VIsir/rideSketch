package org.ridesketch.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.ridesketch.common.BusinessException;
import org.ridesketch.domain.User;
import org.ridesketch.dto.AuthPayload;
import org.ridesketch.dto.LoginRequest;
import org.ridesketch.dto.RegisterRequest;
import org.ridesketch.infrastructure.mapper.UserMapper;
import org.ridesketch.security.JwtUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;

    @Transactional
    public User register(RegisterRequest req) {
        Long usernameCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getUsername, req.username()));
        if (usernameCount != null && usernameCount > 0) {
            throw new BusinessException("用户名已被占用");
        }
        Long emailCount = userMapper.selectCount(
                new LambdaQueryWrapper<User>().eq(User::getEmail, req.email()));
        if (emailCount != null && emailCount > 0) {
            throw new BusinessException("邮箱已被注册");
        }
        User user = new User();
        user.setUsername(req.username());
        user.setEmail(req.email());
        user.setPassword(passwordEncoder.encode(req.password()));
        user.setNickname(req.nickname() == null || req.nickname().isBlank() ? req.username() : req.nickname());
        user.setAvatar("");
        user.setCreatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    public AuthPayload login(LoginRequest req) {
        User user = userMapper.selectOne(new LambdaQueryWrapper<User>()
                .eq(User::getUsername, req.usernameOrEmail())
                .or()
                .eq(User::getEmail, req.usernameOrEmail()));
        if (user == null || !passwordEncoder.matches(req.password(), user.getPassword())) {
            throw new BusinessException("用户名或密码错误");
        }
        String token = jwtUtils.generate(user.getId(), user.getUsername());
        return new AuthPayload(token, user.getId(), user.getUsername(), user.getNickname());
    }

    public User me(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return user;
    }
}
