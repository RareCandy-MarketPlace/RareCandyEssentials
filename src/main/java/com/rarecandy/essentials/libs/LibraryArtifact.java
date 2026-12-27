package com.rarecandy.essentials.libs;

public record LibraryArtifact(
        String group,
        String artifact,
        String version,
        String sha256,
        long expectedSizeBytes
) {
    public String coordinate() {
        return group + ":" + artifact + ":" + version;
    }

    public String fileName() {
        return artifact + "-" + version + ".jar";
    }

    public String mavenPath() {
        return group.replace('.', '/') + "/" + artifact + "/" + version + "/" + fileName();
    }
}
