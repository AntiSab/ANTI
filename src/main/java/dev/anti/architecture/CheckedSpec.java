package dev.anti.architecture;

import dev.anti.config.BuildingSpec;
import dev.anti.config.Issue;
import dev.anti.config.SpecValidator;
import dev.anti.config.ValidationResult;

/**
 * Проверка параметров на входе в генератор. Генератор не исправляет параметры сам: если валидатор
 * исправил что-то существенное (ADJUSTED) или нашёл ошибку, строить нельзя. Тихая нормализация
 * несущественных полей (свес плоской крыши, радиус прямого угла) допустима: используется нормализованная копия.
 */
final class CheckedSpec {
    private CheckedSpec() {}

    static BuildingSpec require(BuildingSpec spec) {
        ValidationResult check = SpecValidator.validate(spec, 100_000);
        boolean adjusted = check.issues().stream().anyMatch(i -> i.severity() == Issue.Severity.ADJUSTED);
        if (check.hasErrors() || adjusted) {
            throw new IllegalArgumentException("Параметры не прошли проверку: " + check.issues());
        }
        return check.spec();
    }
}
