package dev.anti.registry;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SuggestionProviders;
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
            assertDoesNotThrow(() -> ArgumentTypeInfos.unpack(argument.getType()), node.getName());
            if (argument.getCustomSuggestions() != null) {
                assertDoesNotThrow(() -> SuggestionProviders.getName(argument.getCustomSuggestions()), node.getName());
            }
        }
        node.getChildren().forEach(AntiCommandsCompatibilityTest::verify);
    }
}
