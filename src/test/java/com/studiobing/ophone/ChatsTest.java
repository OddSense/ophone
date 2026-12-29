package com.studiobing.ophone;

import net.minecraft.text.Text;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatsTest {
    private static final List<String> NAMES = List.of("OddSense_", "Kai", "Kai_2", "Noor");

    @BeforeAll
    static void game() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }

    private static Chats.Said read(Text text) {
        return Chats.read(text, NAMES, "OddSense_");
    }

    @Test
    void theGamesOwn() {
        assertEquals(new Chats.Said(false, "Kai", "hey: you"), read(Text.translatable("commands.message.display.incoming", Text.literal("[VIP] Kai"), Text.literal("hey: you"))));
        assertEquals(new Chats.Said(true, "Noor", "hi"), read(Text.translatable("commands.message.display.outgoing", "Noor", "hi")));
        // The server's chat stays in the chat.
        assertNull(read(Text.translatable("chat.type.text", "Kai", "gg")));
        assertNull(read(Text.translatable("chat.type.text", "OddSense_", "gg")));
        assertNull(read(Text.translatable("multiplayer.player.joined", "Kai")));
        assertNull(read(Text.translatable("death.attack.mob", "Kai", "Zombie")));
    }

    /** What servers with their own commands send, which is only a line of text. */
    @Test
    void otherServers() {
        Object[][] lines = {
            {"[Kai -> me] hey there", false, "Kai", "hey there"}, {"[me -> Kai] hey", true, "Kai", "hey"},
            {"§7Kai §8» §7me§8: §fwhat's up?", false, "Kai", "what's up?"}, {"[Kai_2 → You] yo", false, "Kai_2", "yo"},
            {"From Noor: over here", false, "Noor", "over here"}, {"To [MVP] Noor: coming", true, "Noor", "coming"},
            {"Noor whispers: psst", false, "Noor", "psst"}, {"You whisper to Noor: yes", true, "Noor", "yes"},
            {"Kai -> OddSense_: name instead", false, "Kai", "name instead"},
        };
        for (Object[] line : lines) assertEquals(new Chats.Said((boolean) line[1], (String) line[2], (String) line[3]), read(Text.literal((String) line[0])), (String) line[0]);
        for (String other : new String[]{"<Kai> hello all", "[Owner] Kai » hello", "[Admin] OddSense_: hi", "Kai: me", "Game starts in 5 seconds", "Vote: map 3", "Kai joined the game", "From the ashes: nothing", "Server > restarting", "Kai", "", "Welcome to the server, OddSense_!"}) assertNull(read(Text.literal(other)), other);
    }
}
