package org.system.config;

import org.system.model.LogEntry;
import org.system.model.User;
import org.system.repository.LogBookRepository;
import org.system.repository.UserRepository;
import org.system.security.JwtAuthFilter;
import org.system.security.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private JwtAuthFilter jwtAuthFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           UserRepository userRepo,
                                           LogBookRepository logRepo) throws Exception {

        http
                .csrf(c -> c.disable())

                // określamy, co jest publiczne, a co wymaga tokenu
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/login.html",
                                "/register.html",
                                "/style.css",
                                "/script.js",
                                "/api/login",
                                "/api/register",
                                "/api/verify-totp",
                                "/api/setup-2fa",
                                "/oauth2/**"
                        ).permitAll()
                        .requestMatchers(
                                "/api/files/**",
                                "/api/logs"
                        ).authenticated()       // te endpointy wymagają JWT
                        .anyRequest().permitAll()
                )

                .oauth2Login(oauth -> oauth
                        .loginPage("/login.html")
                        .successHandler(googleSuccessHandler(userRepo, logRepo))
                );

        // Rejestrujemy filtr JWT PRZED UsernamePasswordAuthenticationFilter
        http.addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private AuthenticationSuccessHandler googleSuccessHandler(UserRepository userRepo,
                                                              LogBookRepository logRepo) {

        return (request, response, authentication) -> {

            OAuth2User googleUser = (OAuth2User) authentication.getPrincipal();
            String email = googleUser.getAttribute("email");

            User user = userRepo.findByUsername(email);

            if (user == null) {
                user = new User();
                user.setUsername(email);
                user.setPassword("GOOGLE_AUTH");
                user.setAuthProvider("GOOGLE");

                userRepo.save(user);
                logRepo.save(new LogEntry(email, "REGISTER_GOOGLE"));
            }

            logRepo.save(new LogEntry(email, "LOGIN_GOOGLE_SUCCESS"));

            // GENEROWANIE TOKENU JWT PO LOGOWANIU GOOGLE
            String token = jwtUtil.generateToken(email);

            response.addHeader("Set-Cookie",
                    "jwt=" + token + "; Path=/; SameSite=Lax");

            // WYMUSZENIE 2FA
            String encodedEmail = URLEncoder.encode(email, StandardCharsets.UTF_8);

            if (user.getTotpSecret() == null || user.getTotpSecret().isEmpty()) {
                response.sendRedirect("/setup-2fa.html?user=" + encodedEmail);
            } else {
                response.sendRedirect("/dashboard.html?user=" + encodedEmail);
            }
        };
    }
}
