package edu.ehr.config;

import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class BootstrapConfiguration {
    @Bean
    CommandLineRunner bootstrapAdmin(UserAccountRepository users, PasswordEncoder encoder,
                                    @Value("${ehr.bootstrap.admin-email:}") String email,
                                    @Value("${ehr.bootstrap.admin-password:}") String password) {
        return args -> {
            if (email.isBlank() && password.isBlank()) {
                return;
            }
            if (email.isBlank() || password.length() < 16) {
                throw new IllegalStateException(
                        "Set both EHR_BOOTSTRAP_ADMIN_EMAIL and a 16+ character EHR_BOOTSTRAP_ADMIN_PASSWORD");
            }
            String normalizedEmail = email.trim().toLowerCase(java.util.Locale.ROOT);
            if (!users.existsByEmailIgnoreCase(normalizedEmail)) {
                UserAccount admin = new UserAccount(normalizedEmail, encoder.encode(password),
                        "System administrator", Role.ADMIN);
                admin.setVerified(true);
                users.save(admin);
            }
        };
    }
}
