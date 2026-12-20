package io.saarthi.brain;

/** In-process inference boundary. A generated string is never an executable tool call. */
public interface LanguageModel extends AutoCloseable {
    record Request(String system, String prompt, int maxTokens, String grammar, boolean chat) {
        public Request {
            if (system == null || prompt == null || grammar == null || prompt.isBlank()
                    || system.length() + prompt.length() > 18000 || maxTokens < 1 || maxTokens > 512
                    || grammar.length() > 8192) throw new IllegalArgumentException("Invalid model request");
        }
    }
    String generate(Request request);
    @Override default void close() {}
}
