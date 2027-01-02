package dev.drimtim.smppets.item;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The skin of a custom head. */
public final class HeadTexture {

    private static final String HOST = "http://textures.minecraft.net/texture/";
    private static final Pattern HASH = Pattern.compile("[0-9a-fA-F]{32,64}");
    private static final Pattern ADDRESS =
            Pattern.compile("https?://textures\\.minecraft\\.net/texture/([0-9a-fA-F]{32,64})");

    private HeadTexture() {
    }

    /**
     * Accepts what head sites hand out: the base64 value, the texture address or its hash.
     * Only Mojang's texture server is allowed, since clients ignore any other.
     */
    public static Optional<URL> parse(String value) {
        String text = value.trim();
        if (HASH.matcher(text).matches()) {
            return url(text);
        }
        Matcher address = ADDRESS.matcher(text);
        if (address.matches()) {
            return url(address.group(1));
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(text), StandardCharsets.UTF_8);
            Matcher inside = ADDRESS.matcher(decoded);
            return inside.find() ? url(inside.group(1)) : Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static Optional<URL> url(String hash) {
        try {
            return Optional.of(URI.create(HOST + hash).toURL());
        } catch (MalformedURLException e) {
            return Optional.empty();
        }
    }
}
