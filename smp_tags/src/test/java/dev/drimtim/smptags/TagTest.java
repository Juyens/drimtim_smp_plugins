package dev.drimtim.smptags;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class TagTest {

    @Test
    void stateDependsOnWhatThePlayerHas() {
        assertEquals(TagState.BUYABLE, TagState.of(false, false, 100, 100));
        assertEquals(TagState.TOO_EXPENSIVE, TagState.of(false, false, 100, 99));
        assertEquals(TagState.OWNED, TagState.of(false, true, 100, 0));
        assertEquals(TagState.EQUIPPED, TagState.of(true, true, 100, 0));
    }

    @Test
    void tagEquippedByStaffCanBeTakenOff() {
        assertEquals(TagState.EQUIPPED, TagState.of(true, false, 100, 0));
    }

    @Test
    void ownedGoFirstAndTheRestByPrice() {
        Stream<Tag> tags = Stream.of(
                tag("expensive", 900, TagState.TOO_EXPENSIVE),
                tag("cheap", 10, TagState.BUYABLE),
                tag("owned", 500, TagState.OWNED),
                tag("also_cheap", 10, TagState.BUYABLE),
                tag("equipped", 700, TagState.EQUIPPED));

        assertEquals(
                List.of("equipped", "owned", "also_cheap", "cheap", "expensive"),
                tags.sorted(Tag.MENU_ORDER).map(Tag::id).toList());
    }

    @Test
    void moneyIsReadable() {
        assertEquals("15,000", TagsMenu.money(15000));
        assertEquals("1,234.5", TagsMenu.money(1234.5));
        assertEquals("0", TagsMenu.money(0));
    }

    private static Tag tag(String id, double price, TagState state) {
        return new Tag(id, id, price, state);
    }
}
