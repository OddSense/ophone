package com.studiobing.ophone;

import net.minecraft.network.message.MessageType;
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

    /** Somebody said "you hello" in the chat, and every phone took it for a private message. */
    @Test
    void theChatStaysTheChat() {
        for (String said : new String[]{"you hello", "you", "me too", "OddSense_ come here", "you: stop", "me -> Noor hi", "whispers to you: hi", "Noor whispers to you: hi", "[Noor -> me] hi", "[me -> Noor] hi", "From Noor: hi", "To Noor: hi", "You whisper to Noor: hi"}) {
            assertNull(read(Text.translatable("chat.type.text", "Kai", said)), said);
            // The ways servers write their chat, and what others say with /me and /say.
            for (String look : new String[]{"<%s> %s", "%s > %s", "%s » %s", "%s: %s", "%s -> %s", "%s ➤ %s", "[VIP] %s > %s", "[VIP] %s » %s", "[VIP] <%s> %s", "[%s] %s", "* %s %s", "[World] [VIP] %s → %s"}) {
                String line = String.format(look, "Kai", said);
                assertNull(read(Text.literal(line)), line);
            }
        }
        assertNull(read(Text.translatable("chat.type.announcement", "Kai", "-> me] hi")));
        assertNull(read(Text.translatable("chat.type.emote", "Kai", "whispers to you: hi")));
    }

    /** Calls, AirDrop and the like go through /msg, also on servers that write it in a way a line of the chat could have. */
    @Test
    void phonesStillReachEachOther() {
        String signal = "[oPhone] Call ended";
        for (String look : new String[]{"[Kai -> me] ", "Kai -> me: ", "Kai » me: ", "[VIP] Kai > you: ", "Kai whispers: ", "Kai whispers to you: ", "From Kai: "}) {
            assertEquals(new Chats.Said(false, "Kai", signal), read(Text.literal(look + signal)), look);
        }
        for (String look : new String[]{"[me -> Kai] ", "me -> Kai: ", "me » [VIP] Kai: ", "You whisper to Kai: ", "To Kai: "}) assertEquals(new Chats.Said(true, "Kai", signal), read(Text.literal(look + signal)), look);
    }

    /** Signed messages come with what they are. */
    @Test
    void onlyMsg() {
        var kinds = net.minecraft.registry.BuiltinRegistries.createWrapperLookup().getOrThrow(net.minecraft.registry.RegistryKeys.MESSAGE_TYPE);
        kinds.streamEntries().forEach(kind -> assertEquals(kind.matchesKey(MessageType.MSG_COMMAND_INCOMING) || kind.matchesKey(MessageType.MSG_COMMAND_OUTGOING),
            Chats.whispered(new MessageType.Parameters(kind, Text.literal("Kai"), java.util.Optional.empty())), kind.getIdAsString()));
        assertEquals(7, kinds.streamEntries().count());
    }

    /** What servers with their own commands send, which is only a line of text. */
    @Test
    void otherServers() {
        Object[][] lines = {
            {"[Kai -> me] hey there", false, "Kai", "hey there"}, {"[me -> Kai] hey", true, "Kai", "hey"},
            {"§8[§7Kai §8» §7me§8]§8: §fwhat's up?", false, "Kai", "what's up?"}, {"[Kai_2 → You] yo", false, "Kai_2", "yo"},
            {"[[VIP] Kai -> me] ranks", false, "Kai", "ranks"}, {"[me -> [VIP] Kai] too", true, "Kai", "too"},
            {"From Noor: over here", false, "Noor", "over here"}, {"To [MVP] Noor: coming", true, "Noor", "coming"},
            {"Noor whispers to you: psst", false, "Noor", "psst"}, {"You whisper to Noor: yes", true, "Noor", "yes"},
            {"[Kai -> OddSense_] name instead", false, "Kai", "name instead"},
        };
        for (Object[] line : lines) assertEquals(new Chats.Said((boolean) line[1], (String) line[2], (String) line[3]), read(Text.literal((String) line[0])), (String) line[0]);
        for (String other : new String[]{"<Kai> hello all", "[Owner] Kai » hello", "[Admin] OddSense_: hi", "Kai: me", "Game starts in 5 seconds", "Vote: map 3", "Kai joined the game", "From the ashes: nothing", "Server > restarting", "Kai", "", "Welcome to the server, OddSense_!"}) assertNull(read(Text.literal(other)), other);
    }
}
