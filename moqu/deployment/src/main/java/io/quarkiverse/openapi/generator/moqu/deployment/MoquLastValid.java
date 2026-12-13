package io.quarkiverse.openapi.generator.moqu.deployment;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import io.quarkiverse.openapi.generator.items.MoquBuildItem;
import io.quarkiverse.openapi.moqu.Moqu;
import io.quarkiverse.openapi.moqu.MoquParseException;

/**
 * Remembers the last spec that parsed, per config key, so a spec broken during dev mode keeps being mocked.
 */
public final class MoquLastValid {

    private final Map<String, Moqu> lastValid = new ConcurrentHashMap<>();

    public MoquBuildItem resolve(MoquSpec spec, Supplier<Moqu> parse) {
        try {
            Moqu moqu = parse.get();
            lastValid.put(spec.configKey(), moqu);
            return new MoquBuildItem(spec, moqu, null);
        } catch (MoquParseException e) {
            return new MoquBuildItem(spec, lastValid.get(spec.configKey()), e);
        }
    }
}
