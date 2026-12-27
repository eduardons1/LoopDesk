package dev.helpdesk.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(SecurityConfigTest.Routes.class)
@Import({ SecurityConfig.class, SecurityConfigTest.Routes.class })
class SecurityConfigTest {

	@Autowired
	MockMvc mvc;

	/** Quoted on purpose: that is how Spring reads the hash from .env. */
	@DynamicPropertySource
	static void owner(DynamicPropertyRegistry registry) {
		String hash = "'" + new BCryptPasswordEncoder(4).encode("secret") + "'";
		registry.add("helpdesk.owner.username", () -> "owner");
		registry.add("helpdesk.owner.password-hash", () -> hash);
	}

	@ParameterizedTest
	@ValueSource(strings = { "/api/support/tickets", "/api/bench/reviews/next", "/api/anything-new" })
	void ownerRoutesRequireLogin(String path) throws Exception {
		mvc.perform(get(path))
				.andExpect(status().isUnauthorized())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.status").value(401));
	}

	/** These have no controller here, so passing security means 404. */
	@ParameterizedTest
	@ValueSource(strings = { "/", "/api/tickets/token", "/api/bench/configs", "/api/bench/comparisons",
			"/api/bench/comparisons/1" })
	void publicRoutesDoNotRequireLogin(String path) throws Exception {
		mvc.perform(get(path)).andExpect(status().isNotFound());
	}

	@Test
	void benchWritesRequireLogin() throws Exception {
		mvc.perform(post("/api/bench/configs").with(csrf())).andExpect(status().isUnauthorized());
	}

	@Test
	void loginOpensSessionAndLogoutEndsIt() throws Exception {
		MockHttpSession session = login();
		mvc.perform(get("/api/support/tickets").session(session)).andExpect(status().isOk());

		mvc.perform(post("/api/logout").session(session).with(csrf())).andExpect(status().isNoContent());
		assertThat(session.isInvalid()).isTrue();
	}

	@Test
	void wrongPasswordIsRejected() throws Exception {
		mvc.perform(post("/api/login").param("username", "owner").param("password", "wrong").with(csrf()))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.detail").value("Usuário ou senha incorretos."));
	}

	@Test
	void ownerWritesRequireCsrfToken() throws Exception {
		mvc.perform(post("/api/support/tickets").session(login()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"text\":\"oi\"}")).andExpect(status().isForbidden());
	}

	@Test
	void interfaceReceivesCsrfCookie() throws Exception {
		mvc.perform(get("/")).andExpect(cookie().exists("XSRF-TOKEN"));
	}

	@Test
	void customersOpenTicketsWithoutCsrfToken() throws Exception {
		mvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"oi\"}"))
				.andExpect(status().isOk());
	}

	@Test
	void invalidFieldsAreListed() throws Exception {
		mvc.perform(post("/api/tickets").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
				.andExpect(jsonPath("$.errors.text").value("Escreva algo."));
	}

	@Test
	void unexpectedErrorsHideDetails() throws Exception {
		mvc.perform(get("/api/tickets/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.detail").value("Ocorreu um erro inesperado. Tente novamente em instantes."));
	}

	/** Sends the token as the interface does: cookie repeated in a header. */
	private RequestPostProcessor csrf() throws Exception {
		Cookie token = mvc.perform(get("/")).andReturn().getResponse().getCookie("XSRF-TOKEN");
		return request -> {
			request.setCookies(token);
			request.addHeader("X-XSRF-TOKEN", token.getValue());
			return request;
		};
	}

	private MockHttpSession login() throws Exception {
		return (MockHttpSession) mvc
				.perform(post("/api/login").param("username", "owner").param("password", "secret").with(csrf()))
				.andExpect(status().isNoContent())
				.andReturn().getRequest().getSession(false);
	}

	/** Stand-ins until the real controllers exist. */
	@RestController
	static class Routes {

		record Input(@NotBlank(message = "Escreva algo.") String text) {
		}

		@GetMapping("/api/support/tickets")
		void queue() {
		}

		@PostMapping({ "/api/tickets", "/api/support/tickets" })
		void create(@Valid @RequestBody Input input) {
		}

		@GetMapping("/api/tickets/boom")
		void boom() {
			throw new IllegalStateException("internal detail");
		}
	}
}
