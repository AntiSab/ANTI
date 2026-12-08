package dev.anti.build;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Единый стиль сообщений игроку: степень замечания, числа, подсказки и кликабельные команды.
 * Строки держим короткими — в чате их не перечитывают, а над хотбаром видят долю секунды.
 * Степени замечаний те же, что у проверки параметров (`SpecValidator`): `[исправлено]`,
 * `[внимание]`, `[ошибка]` — префиксы сохранены, к ним добавился цвет.
 */
public final class Chat {
    /** Разделитель разрядов: обычный пробел рвёт число по переносу строки, неразрывный — нет. */
    private static final char GROUP = '\u00A0';

    private Chat() {
    }

    /** Успех: галочка и что именно вышло. */
    public static MutableComponent done(String text) {
        return Component.empty().append(mark("✔ ", ChatFormatting.GREEN)).append(text);
    }

    /** Значения поправил мод (`ADJUSTED`). */
    public static MutableComponent adjusted(String text) {
        return Component.empty().append(mark("[исправлено] ", ChatFormatting.AQUA)).append(text);
    }

    /** Замечание, работа продолжается (`WARNING`). */
    public static MutableComponent warn(String text) {
        return Component.empty().append(mark("[внимание] ", ChatFormatting.YELLOW)).append(text);
    }

    /** Работа не сделана (`ERROR`). */
    public static MutableComponent error(String text) {
        return Component.empty().append(mark("[ошибка] ", ChatFormatting.RED)).append(text);
    }

    /** Пояснение или следующий шаг: темнее основного текста. */
    public static MutableComponent hint(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    /** Отмена или отложенное действие: не успех и не ошибка. */
    public static MutableComponent mid(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }

    /** Число с разделением разрядов: 145 230 снимается с одного взгляда. */
    public static MutableComponent num(long value) {
        return Component.literal(group(value)).withStyle(ChatFormatting.AQUA);
    }

    /** Имя собственное: палитра, тип здания, движок. */
    public static MutableComponent name(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GOLD);
    }

    /** Команда, которую можно выполнить нажатием. */
    public static MutableComponent cmd(String command) {
        return cmd(command, command);
    }

    /** Команда по клику; подписать её можно короче, чем она сама. */
    public static MutableComponent cmd(String command, String label) {
        return Component.literal(label)
                .withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW).withUnderlined(true)
                        .withClickEvent(new ClickEvent.RunCommand(command))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.literal("Нажмите, чтобы выполнить " + command))));
    }

    /** Команда с плейсхолдером: нажатие подставляет её в строку ввода, но не выполняет. */
    public static MutableComponent type(String command, String label) {
        return Component.literal(label)
                .withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW).withUnderlined(true)
                        .withClickEvent(new ClickEvent.SuggestCommand(command))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.literal("Нажмите, чтобы подставить в строку ввода: " + command))));
    }

    public static MutableComponent type(String command) {
        return type(command, command);
    }

    private static MutableComponent mark(String text, ChatFormatting color) {
        return Component.literal(text).withStyle(color);
    }

    static String group(long value) {
        String digits = Long.toString(value);
        StringBuilder out = new StringBuilder(digits.length() + digits.length() / 3);
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0 && (digits.length() - i) % 3 == 0) {
                out.append(GROUP);
            }
            out.append(digits.charAt(i));
        }
        return out.toString();
    }
}
