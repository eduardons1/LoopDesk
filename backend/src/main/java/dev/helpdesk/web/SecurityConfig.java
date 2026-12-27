package dev.helpdesk.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

/** Session login for the single owner. Customers use a secret link and never log in. */
@Configuration
class SecurityConfig {

	// ponytail: no login throttling beyond BCrypt's cost; add a lockout if the demo gets attacked.
	@Bean
	SecurityFilterChain security(HttpSecurity http, JsonMapper json) throws Exception {
		return http
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/api/login", "/api/tickets", "/api/tickets/**").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/bench/configs", "/api/bench/comparisons",
								"/api/bench/comparisons/*").permitAll()
						.requestMatchers("/api/**").authenticated()
						// Everything else is the static interface.
						.anyRequest().permitAll())
				// Customer routes have no session to abuse.
				.csrf(csrf -> csrf.spa().ignoringRequestMatchers("/api/tickets", "/api/tickets/**"))
				.formLogin(login -> login
						.loginProcessingUrl("/api/login")
						.successHandler((req, res, auth) -> res.setStatus(HttpStatus.NO_CONTENT.value()))
						.failureHandler((req, res, ex) -> problem(res, json, HttpStatus.UNAUTHORIZED,
								"Usuário ou senha incorretos.")))
				.logout(logout -> logout
						.logoutUrl("/api/logout")
						.logoutSuccessHandler((req, res, auth) -> res.setStatus(HttpStatus.NO_CONTENT.value())))
				.exceptionHandling(errors -> errors
						.authenticationEntryPoint((req, res, ex) -> problem(res, json, HttpStatus.UNAUTHORIZED,
								"Entre para continuar."))
						.accessDeniedHandler((req, res, ex) -> problem(res, json, HttpStatus.FORBIDDEN,
								"Ação não permitida. Atualize a página e tente novamente.")))
				.build();
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	UserDetailsService owner(@Value("${helpdesk.owner.username}") String username,
			@Value("${helpdesk.owner.password-hash}") String passwordHash) {
		if (username.isBlank() || passwordHash.isBlank()) {
			// Without credentials nobody can log in, but customers still can open tickets.
			return new InMemoryUserDetailsManager();
		}
		// Docker Compose strips the quotes that .env needs around the hash; Spring does not.
		String hash = passwordHash.replace("'", "");
		return new InMemoryUserDetailsManager(User.withUsername(username).password(hash).roles("OWNER").build());
	}

	private static void problem(HttpServletResponse response, JsonMapper json, HttpStatus status, String detail)
			throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding("UTF-8");
		json.writeValue(response.getWriter(), ProblemDetail.forStatusAndDetail(status, detail));
	}
}
