package lirihiwa.dev.config;

import lirihiwa.dev.user.AppUser;
import lirihiwa.dev.user.AppUserRepository;
import lirihiwa.dev.user.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Создаёт учётные записи при первом запуске. Уже существующие не изменяет.
 */
@Component
public class UserInitializer implements CommandLineRunner {

    private final AppUserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;
    private final String secretaryPassword;
    private final String employeePassword;

    public UserInitializer(AppUserRepository repository,
                           PasswordEncoder passwordEncoder,
                           @Value("${app.security.admin-password}") String adminPassword,
                           @Value("${app.security.secretary-password}") String secretaryPassword,
                           @Value("${app.security.employee-password}") String employeePassword) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.adminPassword = adminPassword;
        this.secretaryPassword = secretaryPassword;
        this.employeePassword = employeePassword;
    }

    @Override
    public void run(String... args) {
        create("admin", adminPassword, Role.ADMIN);
        create("secretary", secretaryPassword, Role.SECRETARY);
        create("employee", employeePassword, Role.EMPLOYEE);
    }

    private void create(String username, String password, Role role) {
        if (repository.findByUsername(username).isEmpty()) {
            repository.save(new AppUser(username, passwordEncoder.encode(password), role));
        }
    }
}
