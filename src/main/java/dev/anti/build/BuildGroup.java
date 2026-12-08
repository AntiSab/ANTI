package dev.anti.build;

import java.util.Optional;

/**
 * Постройки, отправленные одним кварталом (голограммы квартала уходят на сервер десятками команд сразу): у одной
 * группы один отчёт вместо сообщения на каждую часть. Приходит командой как {@code group=<id>/<parts>}:
 * id — номер квартала у клиента, parts — сколько всего частей в квартале.
 */
public record BuildGroup(int id, int parts) {
    /** Больше этого числа частей группа не принимается: битое значение не должно держать счётчик. */
    private static final int MAX_PARTS = 4096;

    /** Разбор значения {@code group=<id>/<parts>}; пусто, битое или вне квартала — не группа. */
    public static Optional<BuildGroup> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        int slash = text.indexOf('/');
        if (slash <= 0 || slash == text.length() - 1) {
            return Optional.empty();
        }
        try {
            int id = Integer.parseInt(text.substring(0, slash).trim());
            int parts = Integer.parseInt(text.substring(slash + 1).trim());
            if (id <= 0 || parts < 1 || parts > MAX_PARTS) {
                return Optional.empty();
            }
            return Optional.of(new BuildGroup(id, parts));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Как это пишется в команде. */
    public String text() {
        return id + "/" + parts;
    }

    /**
     * Счётчик частей одной группы: сколько построено, сколько сорвалось (ошибка или отмена) и сколько блоков
     * легло. По нему печатается одна строка прогресса и один итог на квартал.
     */
    public static final class Progress {
        private final BuildGroup group;
        /** Пока группу видят впервые: по этому флагу печатают одну строку начала. */
        private boolean fresh = true;
        private int built;
        private int spoiled;
        private long blocks;

        Progress(BuildGroup group) {
            this.group = group;
        }

        public BuildGroup group() {
            return group;
        }

        public int built() {
            return built;
        }

        public int spoiled() {
            return spoiled;
        }

        public long blocks() {
            return blocks;
        }

        /** Первый ли это сигнал об этой группе: истина ровно один раз, на первой части. */
        public boolean opened() {
            if (!fresh) {
                return false;
            }
            fresh = false;
            return true;
        }

        /** Номер части, которая строится сейчас (с единицы); дальше последней не уходит. */
        public int running() {
            return Math.min(built + spoiled + 1, group.parts());
        }

        /** Часть достроена: {@code placed} — сколько блоков она реально поставила. */
        public void built(long placed) {
            built++;
            blocks += placed;
        }

        /** Часть сорвалась: не построена совсем или построена не целиком (отмена). */
        public void markSpoiled() {
            spoiled++;
        }

        /** Всем частям выставлен итог: группу можно закрывать и печатать результат квартала. */
        public boolean complete() {
            return built + spoiled >= group.parts();
        }
    }
}
