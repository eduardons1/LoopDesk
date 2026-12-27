package dev.helpdesk.support;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.context.annotation.Primary;

/** Bag of words: texts that share words get similar vectors. */
@Primary
public class FakeEmbeddingModel implements EmbeddingModel {

	private static final int DIMENSIONS = 1024;

	@Override
	public EmbeddingResponse call(EmbeddingRequest request) {
		List<Embedding> result = new ArrayList<>();
		for (String text : request.getInstructions()) {
			result.add(new Embedding(vector(text), result.size()));
		}
		return new EmbeddingResponse(result);
	}

	@Override
	public float[] embed(Document document) {
		return vector(document.getText());
	}

	private static float[] vector(String text) {
		float[] vector = new float[DIMENSIONS];
		for (String word : text.toLowerCase().split("\\W+")) {
			vector[Math.floorMod(word.hashCode(), DIMENSIONS)] += 1;
		}
		return vector;
	}
}
