package dev.anti.config;

import java.util.List;

/** Результат проверки: скорректированные параметры и список замечаний. */
public record ValidationResult(BuildingSpec spec, List<Issue> issues) {
    public boolean hasErrors() {
        return issues.stream().anyMatch(i -> i.severity() == Issue.Severity.ERROR);
    }
}
