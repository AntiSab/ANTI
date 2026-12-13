package dev.anti.registry;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AntiCommandsCompatibilityTest {
    @Test
    void commandTreeUsesSerializableMinecraftArgumentsAndSuggestions() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        assertDoesNotThrow(() -> AntiCommands.register(dispatcher));
        CommandNode<CommandSourceStack> anti = dispatcher.getRoot().getChild("anti");
        assertNotNull(anti);
        verify(anti);
    }

    private static void verify(CommandNode<CommandSourceStack> node) {
        if (node instanceof ArgumentCommandNode<CommandSourceStack, ?> argument) {
            assertDoesNotThrow(() -> SerializableArgument.unwrapOrThrow(argument.getType()), node.getName());
            if (argument.getCustomSuggestions() != null) {
                assertDoesNotThrow(() -> CustomSuggestion.unwrapOrThrow(argument.getCustomSuggestions()).serializable(), node.getName());
            }
        }
        node.getChildren().forEach(AntiCommandsCompatibilityTest::verify);
    }
}
