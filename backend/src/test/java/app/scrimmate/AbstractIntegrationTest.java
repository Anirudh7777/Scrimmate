package app.scrimmate;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for integration tests.
 *
 * <p>Runs against a real PostGIS container rather than H2. That is not
 * pedantry: every interesting query in this codebase uses {@code ST_DWithin},
 * {@code similarity()} or {@code SELECT ... FOR UPDATE}, none of which an
 * in-memory database implements faithfully. Testing against H2 here would
 * verify nothing that matters.
 *
 * <p>Where the database comes from:
 * <ul>
 *   <li>If {@code SPRING_DATASOURCE_URL} is set (CI does this and provides a
 *       {@code postgis/postgis} service container), the tests use that
 *       database directly. No Docker-in-Docker, no dependency on the runner's
 *       Docker API version.</li>
 *   <li>Otherwise a PostGIS Testcontainer is started once and shared by every
 *       test class that extends this, so {@code mvn verify} works on a laptop
 *       with nothing but Docker installed.</li>
 * </ul>
 */
@SpringBootTest
@Testcontainers
public abstract class AbstractIntegrationTest {

    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("postgis/postgis:16-3.4")
                    .asCompatibleSubstituteFor("postgres"))
                    .withDatabaseName("scrimmate_test")
                    .withUsername("scrimmate")
                    .withPassword("scrimmate")
                    .withReuse(true);

    private static final boolean EXTERNAL_DB =
            System.getenv("SPRING_DATASOURCE_URL") != null;

    static {
        if (!EXTERNAL_DB) {
            POSTGRES.start();
        }
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        if (!EXTERNAL_DB) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        }
        // With an external DB, Spring reads SPRING_DATASOURCE_* from the
        // environment via application.yml, so nothing to override here.
        registry.add("app.jwt.secret",
                () -> "test-only-secret-value-that-is-at-least-32-bytes-long");
        registry.add("app.seed-demo-data", () -> "false");
    }
}
