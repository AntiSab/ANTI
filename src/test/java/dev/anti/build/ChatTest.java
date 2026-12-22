package dev.anti.build;

import net.minecraft.network.chat.ClickEvent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Отчёт мода в чате: знак и цвет несут смысл, числа читаются с первого взгляда, а по команде в отчёте
 * можно кликнуть. Текст сообщения — то, что читает игрок, поэтому проверяется целиком.
 */
class ChatTest {

    @org.junit.jupiter.api.BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void numbersAreGroupedWithNonBreakingSpace() {
        assertEquals("0", Chat.group(0));
        assertEquals("999", Chat.group(999));
        assertEquals("1\u00A0000", Chat.group(1000));
        assertEquals("5\u00A0678", Chat.group(5678));
        assertEquals("145\u00A0230", Chat.group(145230));
        assertEquals("✔ Построено: 145\u00A0230 блоков",
                Chat.done("Построено: ").append(Chat.num(145230)).append(Chat.hint(" блоков")).getString());
    }

    @Test
    void buildReportReadsAsOneLine() {
        var report = Chat.done("Строительство завершено: ").append(Chat.num(234))
                .append(Chat.hint(" блоков · движок axiom"))
                .append(Chat.hint(" · ")).append(Chat.cmd("/anti undo", "отменить"));
        assertEquals("✔ Строительство завершено: 234 блоков · движок axiom · отменить", report.getString());
    }

    /** Готовая команда выполняется по клику одним нажатием. */
    @Test
    void finishedCommandRunsOnOneClick() {
        var undo = Chat.cmd("/anti undo", "отменить");
        assertEquals("отменить", undo.getString());
        ClickEvent click = undo.getStyle().getClickEvent();
        assertNotNull(click, "подсказка «отменить» обязана нажиматься");
        assertEquals("/anti undo", assertInstanceOf(ClickEvent.RunCommand.class, click).command());
    }

    /** Команда с плейсхолдером не должна выполняться по клику: игрок получит синтаксическую ошибку. */
    @Test
    void placeholderCommandIsFilledIntoTheChatLine() {
        var repaint = Chat.type("/anti repaint <id>", "перекрасить");
        assertEquals("перекрасить", repaint.getString());
        ClickEvent click = repaint.getStyle().getClickEvent();
        assertNotNull(click);
        assertEquals("/anti repaint <id>", assertInstanceOf(ClickEvent.SuggestCommand.class, click).command());
    }

    @Test
    void marksCarryTheMeaning() {
        assertEquals("[внимание] крыша не влезла", Chat.warn("крыша не влезла").getString());
        assertEquals("[ошибка] чанк выгружен", Chat.error("чанк выгружен").getString());
        assertEquals("[исправлено] высота этажа 4", Chat.adjusted("высота этажа 4").getString());
        assertEquals("✔ Готово", Chat.done("Готово").getString());
        assertEquals("Отменено", Chat.mid("Отменено").getString());
        // пояснение и команда в одной строке: ровно один пробел между ними
        assertEquals("Отменить: /anti undo", Chat.hint("Отменить: ").append(Chat.cmd("/anti undo")).getString());
    }
}
