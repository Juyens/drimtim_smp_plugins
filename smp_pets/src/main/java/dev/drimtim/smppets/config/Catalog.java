package dev.drimtim.smppets.config;

import dev.drimtim.smppets.fragment.FragmentType;
import dev.drimtim.smppets.pet.PetType;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Every fragment and pet there is, in the order menus show them. */
public record Catalog(Map<String, FragmentType> fragments, Map<String, PetType> pets) {

    public static final Catalog EMPTY = new Catalog(Map.of(), Map.of());

    public Catalog {
        fragments = Collections.unmodifiableMap(new LinkedHashMap<>(fragments));
        pets = Collections.unmodifiableMap(new LinkedHashMap<>(pets));
    }
}
