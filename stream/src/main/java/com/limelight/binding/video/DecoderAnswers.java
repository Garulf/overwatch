package com.limelight.binding.video;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Remembers what each decoder answered, because asking creates a decoder. A null answer is asked for again. */
final class DecoderAnswers {
    private final Map<String, Boolean> answers = new ConcurrentHashMap<>();

    boolean ask(String decoderName, Function<String, Boolean> question) {
        return Boolean.TRUE.equals(answers.computeIfAbsent(decoderName, question));
    }
}
