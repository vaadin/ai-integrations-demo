package com.vaadin.demo.nordicsupply.ai.budget;

import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.TimeBasedRollingPolicy;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusListener;
import com.vaadin.flow.component.ai.common.AiAttachment;
import com.vaadin.flow.component.ai.orchestrator.ResponseListener.ResponseEvent;
import com.vaadin.flow.component.ai.provider.ResponseMetadata;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.helpers.NOPLogger;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Records how users use the public demo, so that the team can analyse it later without access to the running
 * application. Writes one JSON event per line to one file per day in the directory from the {@code app.usage.dir}
 * property. When the property is empty, nothing is written.
 * <p>
 * An event identifies the session only by the random id of its {@code Visit}. The client IP address is never
 * written. An attachment is written as its name and its size, never its content.
 */
@Component
public class UsageLog {

    public static final int DAYS_KEPT = 90;

    static final int KEPT_OF_A_REFUSED_PROMPT = 500;

    private static final Logger LOG = LoggerFactory.getLogger(UsageLog.class);

    private final Logger events;

    private final LoggerContext files;

    private final String model;

    public UsageLog(
            @Value("${app.usage.dir:}") String dir,
            @Value("${spring.ai.openai.chat.model}") String model,
            Environment environment) {
        this.model = model;
        if (dir == null || dir.isBlank()) {
            files = null;
            events = NOPLogger.NOP_LOGGER;
        } else {
            files = new LoggerContext();
            events = writingTo(Path.of(dir), files, environment);
        }
    }

    /**
     * Creates a logger in its own Logback context. This way no event reaches the application log, and the logging
     * configuration of the application does not change what is written here.
     */
    private static Logger writingTo(Path dir, LoggerContext context, Environment environment) {
        // Spring Boot and SLF4J set these two objects on the application's context, and this context needs them too.
        // StructuredLogEncoder reads the Spring environment, and Logback reads the context's MDC for every event.
        // Nothing here writes to the MDC.
        context.putObject(Environment.class.getName(), environment);
        context.setMDCAdapter(new LogbackMDCAdapter());
        // Logback reports an error only inside the context where it happened, so pass errors on to the application log.
        StatusListener failures = status -> {
            if (status.getLevel() == Status.ERROR) {
                LOG.warn("The usage log failed: {}", status.getMessage(), status.getThrowable());
            }
        };
        context.getStatusManager().add(failures);
        var appender = new RollingFileAppender<ILoggingEvent>();
        appender.setContext(context);
        appender.setName("usage");
        var days = new TimeBasedRollingPolicy<ILoggingEvent>();
        days.setContext(context);
        days.setParent(appender);
        days.setFileNamePattern(
                dir.toAbsolutePath().resolve("usage-%d{yyyy-MM-dd}.jsonl").toString());
        days.setMaxHistory(DAYS_KEPT);
        days.setCleanHistoryOnStart(true);
        days.start();
        var json = new StructuredLogEncoder();
        json.setContext(context);
        json.setFormat("logstash");
        json.start();
        appender.setRollingPolicy(days);
        appender.setEncoder(json);
        appender.start();
        if (!appender.isStarted()) {
            var error = context.getStatusManager().getCopyOfStatusList().stream()
                    .filter(status -> status.getLevel() == Status.ERROR)
                    .findFirst();
            context.stop();
            throw new IllegalStateException(
                    "The usage log cannot write to " + dir
                            + error.map(status -> ": " + status.getMessage()).orElse(""),
                    error.map(Status::getThrowable).orElse(null));
        }
        var logger = context.getLogger("usage");
        logger.addAppender(appender);
        return logger;
    }

    public void visitStarted(UUID visit) {
        event("visit", visit).log();
    }

    public void viewOpened(UUID visit, String view) {
        event("view", visit).addKeyValue("view", view).log();
    }

    void turnEnded(Request request, String outcome, ResponseEvent ended, Duration took) {
        var metadata = Optional.ofNullable(ended).flatMap(ResponseEvent::getMetadata);
        var tokens = metadata.map(ResponseMetadata::tokenUsage);
        var error = Optional.ofNullable(ended).flatMap(ResponseEvent::getError);
        about("turn", request, request.prompt())
                .addKeyValue("outcome", outcome)
                .addKeyValue(
                        "finish_reason",
                        metadata.map(ResponseMetadata::finishReason).orElse(null))
                .addKeyValue(
                        "input_tokens",
                        tokens.map(ResponseMetadata.TokenUsage::inputTokens).orElse(null))
                .addKeyValue(
                        "output_tokens",
                        tokens.map(ResponseMetadata.TokenUsage::outputTokens).orElse(null))
                .addKeyValue("duration_ms", took.toMillis())
                .addKeyValue("model", model)
                .addKeyValue(
                        "error_class", error.map(e -> e.getClass().getName()).orElse(null))
                .addKeyValue("error_message", error.map(Throwable::getMessage).orElse(null))
                .log();
    }

    void refused(Request request, String cap) {
        about("refusal", request, kept(request.prompt()))
                .addKeyValue("cap", cap)
                .log();
    }

    private LoggingEventBuilder about(String kind, Request request, String prompt) {
        return event(kind, request.caller().visit())
                .addKeyValue("feature", request.feature())
                .addKeyValue("prompt", prompt)
                .addKeyValue(
                        "attachments",
                        request.attachments().stream().map(UsageLog::named).toList());
    }

    private LoggingEventBuilder event(String kind, UUID visit) {
        return events.atInfo().addKeyValue("event", kind).addKeyValue("visit", visit);
    }

    private static Map<String, Object> named(AiAttachment attachment) {
        var named = new LinkedHashMap<String, Object>();
        named.put("name", attachment.name());
        named.put("bytes", attachment.data().length);
        return named;
    }

    private static String kept(String prompt) {
        if (prompt == null || prompt.codePointCount(0, prompt.length()) <= KEPT_OF_A_REFUSED_PROMPT) {
            return prompt;
        }
        return prompt.substring(0, prompt.offsetByCodePoints(0, KEPT_OF_A_REFUSED_PROMPT)) + "…";
    }

    @PreDestroy
    public void close() {
        if (files != null) {
            files.stop();
        }
    }
}
