package com.sripaneeth.aidatabaseassistant.integration;

import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;
import com.sripaneeth.aidatabaseassistant.service.GeminiService;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Test classpath only. Both GeminiService overloads delegate to the two-argument method. */
@Component
@Primary
@Profile("test")
public class PacedGeminiTestService extends GeminiService {
    private static final Pattern DELAY = Pattern.compile("(?i)retry in (\\d+(?:\\.\\d+)?)s");
    private static final long GAP_MS = 5000;
    private static final int MAX_RETRIES = 2;
    private static boolean started;

    @Override
    public String generateResponse(String prompt, String stageName) {
        return invoke(() -> super.generateResponse(prompt, stageName));
    }

    // Serialize all calls in this test JVM, including retries. Never retry SQL or database setup.
    private static synchronized String invoke(Supplier<String> request) {
        long wait = started ? GAP_MS : 0;
        started = true;
        for (int retry = 0; ; retry++) {
            if (wait > 0) {
                try {
                    Thread.sleep(wait);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while waiting for Gemini", interrupted);
                }
            }
            try {
                return request.get();
            } catch (RuntimeException failure) {
                wait = retryDelayMillis(failure, retry);
                if (wait < 0) throw failure;
                System.err.printf("Transient Gemini response: retry %d/%d in %d ms%n", retry + 1, MAX_RETRIES, wait);
            }
        }
    }

    static long retryDelayMillis(Throwable failure, int retry) {
        if (retry >= MAX_RETRIES) return -1;
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ServerException && String.valueOf(cause.getMessage()).startsWith("503")) {
                return 10000L << retry;
            }
            if (!(cause instanceof ClientException)) continue;
            String message = String.valueOf(cause.getMessage());
            // Match the per-minute quota response emitted by google-genai 1.0.0.
            if (!message.startsWith("429") || !message.contains("per minute")) return -1;
            long backoff = 10000L << retry;
            Matcher match = DELAY.matcher(message);
            if (!match.find()) return backoff;
            double seconds = Double.parseDouble(match.group(1));
            if (seconds > 60) return -1;
            return Math.max(backoff, (long) Math.ceil(seconds * 1000) + 1000);
        }
        return -1;
    }
}
