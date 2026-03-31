package org.system.controller;

import org.system.model.LogEntry;
import org.system.model.User;
import org.system.repository.LogBookRepository;
import org.system.repository.UserRepository;
import com.warrenstrange.googleauth.GoogleAuthenticator;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import org.system.security.JwtUtil;

@RestController
@RequestMapping("/api")
public class AuthController {

    @Autowired private UserRepository userRepository;
    @Autowired private LogBookRepository logBookRepository;
    @Autowired private JwtUtil jwtUtil;

    private final GoogleAuthenticator gAuth = new GoogleAuthenticator();

    /* ============================================================
       1. REJESTRACJA
       ============================================================ */
    @PostMapping("/register")
    public ResponseEntity<String> register(@RequestBody User user) {
        if (userRepository.findByUsername(user.getUsername()) != null)
            return ResponseEntity.badRequest().body("Login zajęty.");

        user.setAuthProvider("LOCAL");
        userRepository.save(user);
        logBookRepository.save(new LogEntry(user.getUsername(), "REGISTER_SUCCESS"));

        return ResponseEntity.ok("Zarejestrowano.");
    }

    /* ============================================================
       2. LOGOWANIE – KROK 1 (hasło)
       ============================================================ */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody User loginData) {

        User dbUser = userRepository.findByUsername(loginData.getUsername());

        if (dbUser != null && dbUser.getPassword().equals(loginData.getPassword())) {

            // Użytkownik ma 2FA → wymagamy kodu TOTP
            if (dbUser.getTotpSecret() != null && !dbUser.getTotpSecret().isEmpty()) {
                logBookRepository.save(new LogEntry(dbUser.getUsername(), "LOGIN_STEP1_SUCCESS"));
                return ResponseEntity.ok(Map.of("status", "2FA_REQUIRED"));
            }

            // Użytkownik nie ma 2FA → przejście do setup
            return ResponseEntity.ok(Map.of(
                    "status", "2FA_SETUP_REQUIRED",
                    "username", dbUser.getUsername()
            ));
        }

        return ResponseEntity.status(401).body("Błędne dane logowania.");
    }

    /* ============================================================
       3. WERYFIKACJA TOTP (KROK 2)
       ============================================================ */
    @PostMapping("/verify-totp")
    public ResponseEntity<?> verifyTotp(@RequestBody Map<String, String> payload) {

        String username = payload.get("username");
        String codeStr = payload.get("code");

        if (username == null || codeStr == null)
            return ResponseEntity.badRequest().body("Missing username or code");

        int code;
        try {
            code = Integer.parseInt(codeStr.trim());
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest().body("Code must be numeric");
        }

        User user = userRepository.findByUsername(username);
        if (user == null)
            return ResponseEntity.status(404).body("User not found");

        String rawSecret = user.getTotpSecret();
        if (rawSecret == null || rawSecret.isBlank())
            return ResponseEntity.status(400).body("2FA not configured");

        // Normalizacja sekretu (bez zmian znaków – tylko trim)
        String secret = rawSecret.trim();

        // DEBUG – co generuje serwer
        int serverTotp = gAuth.getTotpPassword(secret);

        // tolerancja czasu 30 sek.
        boolean authResult = gAuth.authorize(secret, code, 1);

        boolean manualCompare = (serverTotp == code);

        System.out.println("=========================================");
        System.out.println("[TOTP DEBUG] User: " + username);
        System.out.println("[TOTP DEBUG] Secret: " + secret);
        System.out.println("[TOTP DEBUG] Server TOTP: " + serverTotp);
        System.out.println("[TOTP DEBUG] User typed: " + code);
        System.out.println("[TOTP DEBUG] authorize(secret, code, 1) -> " + authResult);
        System.out.println("[TOTP DEBUG] manualCompare -> " + manualCompare);
        System.out.println("=========================================");

        if (authResult || manualCompare) {
            String token = jwtUtil.generateToken(username);
            logBookRepository.save(new LogEntry(username, "LOGIN_2FA_SUCCESS"));

            return ResponseEntity.ok(Map.of(
                    "status", "SUCCESS",
                    "token", token
            ));
        }

        logBookRepository.save(new LogEntry(username, "LOGIN_2FA_FAIL"));
        return ResponseEntity.status(401).body("Invalid code");
    }

    /* ============================================================
       4. TWORZENIE SEKRETU + QR (setup 2FA)
       ============================================================ */
    @PostMapping("/setup-2fa")
    public ResponseEntity<?> setup2fa(@RequestBody Map<String, String> payload) {

        String username = payload.get("username");
        User user = userRepository.findByUsername(username);

        GoogleAuthenticatorKey key = gAuth.createCredentials();
        String secret = key.getKey();

        user.setTotpSecret(secret);
        userRepository.save(user);

        String qrUrl = String.format(
                "otpauth://totp/SystemWymiany:%s?secret=%s&issuer=AzureSystem",
                username, secret
        );

        return ResponseEntity.ok(Map.of("qrCodeUrl", qrUrl));
    }

    /* ============================================================
       5. LOGBOOK – Dla admina // do zrobienia bo nie działa !!!!
       ============================================================ */
    @GetMapping("/logs")
    public java.util.List<LogEntry> getLogs() {
        return logBookRepository.findAll(
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC,
                        "timestamp"
                )
        );
    }
}
