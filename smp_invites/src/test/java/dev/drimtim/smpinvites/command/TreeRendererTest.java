package dev.drimtim.smpinvites.command;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.drimtim.smpinvites.TestConfig;
import dev.drimtim.smpinvites.config.Messages;
import dev.drimtim.smpinvites.invite.Member;
import dev.drimtim.smpinvites.tree.InviteTree;
import java.time.Instant;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class TreeRendererTest {

    private static final List<Member> MEMBERS = List.of(
            joined("Staff", null),
            joined("Juyens", "staff"),
            joined("Juan", "juyens"),
            joined("Pedro", "juan"),
            joined("Marco", "pedro"),
            Member.pending("Diego", "juan", Instant.EPOCH),
            joined("Ana", "juyens"),
            joined("Sofia", "ana"),
            joined("Luis", "juyens"));

    @Test
    void drawsTheTree() {
        assertEquals("""
                [✧] Tree of Juyens: 7 invited [↑ Staff]
                ├ Juan
                │ ├ Pedro [+1]
                │ └ Diego (pending)
                ├ Ana
                │ └ Sofia
                └ Luis""", render(15, 1));
    }

    @Test
    void splitsLongTreesIntoPages() {
        assertEquals("""
                [✧] Tree of Juyens: 7 invited [↑ Staff]
                └ Luis
                [« Previous] Page 2 of 2""", render(5, 2));
    }

    private static String render(int pageSize, int page) {
        YamlConfiguration messages = TestConfig.bundled("messages.yml");
        InviteTree tree = InviteTree.of(MEMBERS, "juyens", 2, 3).orElseThrow();
        return PlainTextComponentSerializer.plainText().serialize(
                new TreeRenderer(TestConfig.settings("tree.page-size", pageSize), Messages.from(messages, messages))
                        .render(tree, page));
    }

    private static Member joined(String name, String inviterKey) {
        return new Member(name, inviterKey, Instant.EPOCH, Instant.EPOCH, 0, 0);
    }
}
