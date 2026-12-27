package dev.helpdesk.support;

import static org.assertj.core.api.Assertions.assertThat;

import dev.helpdesk.ai.AiProperties;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** The application starts without keys, and PgVectorStore works with the table created by Flyway. */
class InfrastructureTest extends IntegrationTest {

	@Autowired
	VectorStore store;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	AiProperties ai;

	@Test
	void modelsKeepTheFallbackOrder() {
		assertThat(ai.models()).extracting(AiProperties.Model::model).containsExactly("grok-4.3", "grok-4.7");
	}

	@Test
	@Transactional
	void chunksAreFoundByVectorAndByPortugueseText() {
		String password = "00000000-0000-0000-0000-000000000001";
		String calendar = "00000000-0000-0000-0000-000000000002";
		store.add(List.of(
				new Document(password, "Clique em esqueci minha senha", Map.of("articleId", "a", "position", 0)),
				new Document(calendar, "Bloqueie horários na agenda", Map.of("articleId", "b", "position", 0))));

		assertThat(store.similaritySearch(SearchRequest.builder().query("esqueci a senha").topK(1).build()))
				.extracting(Document::getId).containsExactly(password);
		assertThat(jdbc.sql("""
				SELECT id::text FROM kb_chunk
				WHERE content_tsv @@ websearch_to_tsquery('portuguese_unaccent', 'horario da agenda')""")
				.query(String.class).list()).containsExactly(calendar);
	}
}
