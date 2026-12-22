package dev.drimtim.smpinvites.tree;

import java.util.List;

/** One page of a longer list. Out of range page numbers fall back to the nearest page. */
public record Page<T>(List<T> items, int number, int count) {

    public static <T> Page<T> of(List<T> all, int requested, int size) {
        int count = Math.max(1, Math.ceilDiv(all.size(), size));
        int number = Math.clamp(requested, 1, count);
        int from = (number - 1) * size;
        return new Page<>(List.copyOf(all.subList(from, Math.min(from + size, all.size()))), number, count);
    }

    public boolean hasPrevious() {
        return number > 1;
    }

    public boolean hasNext() {
        return number < count;
    }
}
