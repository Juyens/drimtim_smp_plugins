package dev.drimtim.smppets.model;

import org.jspecify.annotations.Nullable;

/** What a pet looks like: a model and, if it has several, one of its textures. */
public record Look(String model, @Nullable String texture, double scale) {
}
