package dev.helpdesk.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;

/**
 * Calls the real xAI API and costs a fraction of a cent. Never runs with the other tests:
 * {@code XAI_API_KEY=... ./mvnw test -Dtest=ProviderSmokeIT}
 */
class ProviderSmokeIT {

	record Answer(String capital, int letters) {
	}

	@ParameterizedTest
	@CsvSource({ "grok-4.3, none", "grok-4.7, low" })
	void responsesApiReturnsStructuredOutputAndCost(String model, String effort) {
		String key = System.getenv("XAI_API_KEY");
		assumeTrue(key != null && !key.isBlank(), "XAI_API_KEY is not set");

		var chat = OpenAiResponsesChatModel.builder()
				.options(OpenAiResponsesChatOptions.builder()
						.baseUrl("https://api.x.ai/v1")
						.apiKey(key)
						.model(model)
						.reasoningEffort(effort)
						.maxOutputTokens(500)
						.timeout(Duration.ofSeconds(30))
						.maxRetries(0)
						.build())
				.build();

		var result = ChatClient.create(chat).prompt()
				.user("Qual é a capital do Brasil e quantas letras tem o nome dela?")
				.call()
				.responseEntity(Answer.class, spec -> spec.useProviderStructuredOutput());

		assertThat(result.entity().capital()).containsIgnoringCase("Bras");
		var usage = result.response().getMetadata().getUsage();
		System.out.printf("%s: %s%n  tokens in/out: %d/%d%n  native usage: %s%n", model, result.entity(),
				usage.getPromptTokens(), usage.getCompletionTokens(), usage.getNativeUsage());
		assertThat(String.valueOf(usage.getNativeUsage())).contains("cost_in_usd_ticks");
	}
}
