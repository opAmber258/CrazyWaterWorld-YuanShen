package com.opamb.barotrauma.client;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

final class LocalReferenceGame {
    private LocalReferenceGame() {}

    static Path findInstallation(String requiredEntry) {
        String configured = System.getProperty("barotrauma.referenceGame", System.getenv("BAROTRAUMA_REFERENCE_GAME"));
        try {
            List<Path> installations = configured == null ? List.of(
                    Path.of("D:/Steam/steamapps/common/Barotrauma"),
                    Path.of("C:/Program Files (x86)/Steam/steamapps/common/Barotrauma"))
                    : List.of(Path.of(configured));
            return installations.stream().filter(path -> Files.exists(path.resolve(requiredEntry)))
                    .findFirst().orElse(null);
        } catch (InvalidPathException error) {
            return null;
        }
    }
}
