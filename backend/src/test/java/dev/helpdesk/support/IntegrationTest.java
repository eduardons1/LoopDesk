package dev.helpdesk.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/** Real PostgreSQL, RabbitMQ and Redis, with simulated models: no key, no Ollama and no cost. */
@SpringBootTest
@Import({ FakeChatModel.class, FakeEmbeddingModel.class })
public abstract class IntegrationTest {

	@ServiceConnection
	static final PostgreSQLContainer DB = new PostgreSQLContainer(
			DockerImageName.parse("pgvector/pgvector:1.0.0-pg18").asCompatibleSubstituteFor("postgres"));

	@ServiceConnection
	static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName.parse("rabbitmq:4.3-management"));

	@ServiceConnection(name = "redis")
	static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:8"))
			.withExposedPorts(6379);

	// Started once and shared by every test class; Testcontainers removes them when the JVM ends.
	static {
		org.testcontainers.lifecycle.Startables.deepStart(DB, RABBIT, REDIS).join();
	}
}
