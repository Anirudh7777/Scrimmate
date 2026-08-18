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
 * <p>The container is static, so it starts once and is shared by every test
 * class that extends this.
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

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.jwt.secret",
                () -> "test-only-secret-value-that-is-at-least-32-bytes-long");
        registry.add("app.seed-demo-data", () -> "false");
    }
}
