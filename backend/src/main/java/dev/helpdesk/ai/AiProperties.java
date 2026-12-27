package dev.helpdesk.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Providers, models in fallback order, and spending limits. */
@Validated
@ConfigurationProperties("helpdesk.ai")
public record AiProperties(
		@NotNull @Positive BigDecimal monthlyCapUsd,
		@NotNull Duration callTimeout,
		@NotEmpty Map<String, @Valid Provider> providers,
		@NotEmpty List<@Valid Model> models) {

	/** The key may be blank: a provider without a key is skipped, and tests need none. */
	public record Provider(@NotBlank String baseUrl, String apiKey) {

		@Override
		public String toString() {
			return "Provider[baseUrl=" + baseUrl + ", apiKey=***]";
		}
	}

	/** Prices are in USD per million tokens, which equals micro-dollars per token. */
	public record Model(
			@NotBlank String provider,
			@NotBlank String model,
			@NotBlank String reasoningEffort,
			@NotNull @Positive BigDecimal inputPrice,
			@NotNull @Positive BigDecimal outputPrice) {
	}

	@AssertTrue(message = "every model must use a configured provider")
	boolean isEveryProviderKnown() {
		return models == null || providers == null
				|| models.stream().allMatch(m -> providers.containsKey(m.provider()));
	}
}
