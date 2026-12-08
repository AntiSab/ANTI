package dev.anti.config;

/** Сообщение валидатора для пользователя. */
public record Issue(Severity severity, String message) {
    public enum Severity { ADJUSTED, WARNING, ERROR }
}
