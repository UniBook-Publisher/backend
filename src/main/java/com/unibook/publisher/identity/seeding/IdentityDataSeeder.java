package com.unibook.publisher.identity.seeding;

import com.unibook.publisher.common.enums.UserRole;
import com.unibook.publisher.common.logging.AppLogger;
import com.unibook.publisher.common.seeding.SeedConstants;
import com.unibook.publisher.identity.repository.UserRepository;
import com.unibook.publisher.storage.FileStorageService;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;

@Component
@Profile("!postgres & !test")   // Запускаємо якщо не тести або не працюємо з postgreSQL
@Order(1)                       // Виконується першим, оскільки інші об'єкти посилаються на id клієнтів
public class IdentityDataSeeder implements ApplicationRunner {

    // Оскільки User має @GeneratedValue(strategy = GenerationType.UUID),
    // Hibernate забороняє встановлювати кастомний id через persist() або save()
    // (вважає ентіті detached і кидає EntityExistsException).
    // Тому для початкового наповнення з фіксованими UUID використовуємо прямий JdbcTemplate.

    private final AppLogger logger;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final FileStorageService fileStorageService;

    public IdentityDataSeeder(
            AppLogger logger,
            UserRepository userRepository,
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            FileStorageService fileStorageService
    ) {
        this.logger = logger;
        this.userRepository = userRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.fileStorageService = fileStorageService;
    }

    @Override
    @Transactional
    public void run(@NonNull ApplicationArguments args) {
        if (userRepository.count() > 0) {
            logger.info("Users already exist in DB. Skipping identity seeding.");
            return;
        }

        logger.info("Seeding identity data...");

        String defaultPassword = passwordEncoder.encode(SeedConstants.DEFAULT_PASSWORD);
        logger.info("Example of password hash: {}", defaultPassword);

        String uaLocale = "uk-UA";
        String enLocale = "en-US";

        createUser(
                SeedConstants.ADMIN_ID,
                "admin@unibook-demo.local",
                defaultPassword,
                UserRole.ADMIN,
                "Модератор",
                "Системний адміністратор платформи UniBook",
                "admin.png",
                uaLocale
        );

        createUser(
                SeedConstants.CHIEF_EDITOR_ID,
                "chief.editor@unibook-demo.local",
                defaultPassword,
                UserRole.CHIEF_EDITOR,
                "Головний редактор",
                "Головний редактор видавництва, модерація нових рукописів",
                "chief-editor.png",
                uaLocale
        );

        createUser(
                SeedConstants.EDITOR_ID,
                "editor@unibook-demo.local",
                defaultPassword,
                UserRole.EDITOR,
                "Редактор",
                "Провідна літературна редакторка художньої прози",
                "editor.png",
                uaLocale
        );

        createUser(
                SeedConstants.DESIGNER_ID,
                "designer@unibook-demo.local",
                defaultPassword,
                UserRole.DESIGNER,
                "Дизайнер",
                "Книжковий ілюстратор та концепт-художник обкладинок",
                "designer.png",
                uaLocale
        );

        createUser(
                SeedConstants.AUTHOR_1_ID,
                "author1@unibook-demo.local",
                defaultPassword,
                UserRole.AUTHOR,
                "Перший автор на платформі",
                "Письменник наукової фантастики та космічних пригод",
                "author1.png",
                uaLocale
        );

        createUser(
                SeedConstants.AUTHOR_2_ID,
                "author2@unibook-demo.local",
                defaultPassword,
                UserRole.AUTHOR,
                "Second author on the platform",
                "An author of urban and dark fantasy",
                "author2.png",
                enLocale
        );

        createUser(
                SeedConstants.ACCOUNTANT_ID,
                "accountant@unibook-demo.local",
                defaultPassword,
                UserRole.ACCOUNTANT,
                "Бухгалтер",
                "",
                "accountant.png",
                uaLocale
        );

        logger.info("Identity seeding complete.");
    }

    private void createUser(UUID id, String email, String pass, UserRole role,
                            String name, String bio, String avatarFile, String locale) {
        jdbcTemplate.update(
                "INSERT INTO users (id, email, hashed_password, role) VALUES (?, ?, ?, ?)",
                id, email, pass, role.name()
        );

        String avatarKey = uploadAvatar(id, avatarFile);

        UUID profileId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO user_profiles (id, user_id, display_name, bio, avatar_key, preferred_locale) VALUES (?, ?, ?, ?, ?, ?)",
                profileId, id, name, bio, avatarKey, locale
        );
    }

    private String uploadAvatar(UUID userId, String avatarFile) {
        ClassPathResource resource = new ClassPathResource("seed/avatars/" + avatarFile);
        try (InputStream stream = resource.getInputStream()) {
            return fileStorageService.put("avatars/" + userId + "/" + avatarFile, stream, resource.contentLength(), "image/png");
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося прочитати демо-файл " + resource.getPath(), e);
        }
    }
}
