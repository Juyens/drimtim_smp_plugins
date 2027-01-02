package dev.drimtim.smptags;

import java.util.List;

/** One page of a longer list. Pages are numbered from 1. */
record Page<T>(List<T> items, int number, int total) {

    /** Goes to the closest page that exists, since tags can be removed while a menu is open. */
    static <T> Page<T> of(List<T> all, int size, int requested) {
        int total = Math.max(1, Math.ceilDiv(all.size(), size));
        int number = Math.clamp(requested, 1, total);
        int start = (number - 1) * size;
        return new Page<>(List.copyOf(all.subList(start, Math.min(start + size, all.size()))), number, total);
    }

    boolean hasPrevious() {
        return number > 1;
    }

    boolean hasNext() {
        return number < total;
    }
}
