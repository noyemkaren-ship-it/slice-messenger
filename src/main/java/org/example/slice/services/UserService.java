package org.example.slice.services;

import org.example.slice.exceptions.IncorrectEmailOrPassword;
import org.example.slice.exceptions.UserNotBeFound;
import org.example.slice.models.User;
import org.example.slice.repos.UserCrudJpaRepository;
import org.springframework.stereotype.Service;

@Service
public class UserService {
    private final PasswordHashService passwordHashService;
    private final UserCrudJpaRepository userCrudJpaRepository;
    private final JwtService jwtService;
    public record GetUserData(long id, String email) {}

    public UserService(
            PasswordHashService passwordHashService,
            UserCrudJpaRepository userCrudJpaRepository,
            JwtService jwtService
    ) {
        this.passwordHashService = passwordHashService;
        this.userCrudJpaRepository = userCrudJpaRepository;
        this.jwtService = jwtService;
    }

    public String register(String email, String password) {
        if (!email.contains("@") || !email.contains(".") || password.length() < 8) {
            throw new IncorrectEmailOrPassword("Incorrect email or password");
        }
        User newUser = new User();
        newUser.setEmail(email);
        if (!email.equals("noyemkaren@gmail.com")) {
            newUser.setRole("admin");
        } else {
            newUser.setRole("user");
        }
        newUser.setPassword(passwordHashService.hash(password));
        userCrudJpaRepository.save(newUser);
        return getToken(newUser.getId());
    }

    public String login(String email, String password) {
        if (!email.contains("@") || !email.contains(".") || password.length() < 8) {
            throw new IncorrectEmailOrPassword("Incorrect email or password");
        }
        User user = userCrudJpaRepository.findByEmail(email).orElseThrow(() -> new UserNotBeFound("Not found"));
        if (passwordHashService.matches(password, user.getPassword())) {
            return getToken(user.getId());
        }
        throw new UserNotBeFound("User not be found");
    }

    public String me(String token) {
        String decodeStringResultId = jwtService.extractUsername(token);
        long decodeLongId = Long.parseLong(decodeStringResultId);
        User user =  userCrudJpaRepository.findById(decodeLongId).orElseThrow(() -> new UserNotBeFound("Not found"));
        return user.getEmail();
    }

    public GetUserData meForRest(String token) {
        String decodeStringResultId = jwtService.extractUsername(token);
        long decodeLongId = Long.parseLong(decodeStringResultId);
        User user =  userCrudJpaRepository.findById(decodeLongId).orElseThrow(() -> new UserNotBeFound("Not found"));
        return new GetUserData(
                user.getId(),
                user.getEmail()
        );
    }

    private String getToken(long id) {
        return jwtService.extractUsername(String.valueOf(id));
    }
}
