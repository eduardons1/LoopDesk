package dev.helpdesk.support;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/** Plays back scripted replies and failures in order, and keeps the prompts it received. */
public class FakeChatModel implements ChatModel {

	private final Queue<Supplier<String>> script = new ConcurrentLinkedQueue<>();
	private final List<Prompt> prompts = Collections.synchronizedList(new ArrayList<>());

	public FakeChatModel replies(String text) {
		script.add(() -> text);
		return this;
	}

	public FakeChatModel fails(RuntimeException error) {
		script.add(() -> {
			throw error;
		});
		return this;
	}

	public List<Prompt> prompts() {
		return List.copyOf(prompts);
	}

	public void reset() {
		script.clear();
		prompts.clear();
	}

	@Override
	public ChatResponse call(Prompt prompt) {
		prompts.add(prompt);
		Supplier<String> next = script.poll();
		if (next == null) {
			throw new IllegalStateException("Unexpected model call: the script is empty");
		}
		return new ChatResponse(List.of(new Generation(new AssistantMessage(next.get()))));
	}
}
