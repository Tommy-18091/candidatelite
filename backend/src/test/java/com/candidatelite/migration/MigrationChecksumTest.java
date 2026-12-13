package com.candidatelite.migration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import org.junit.jupiter.api.Test;

/**
 * Applied Flyway migrations are immutable: Flyway stores a checksum per migration and refuses to
 * start (or to register a tenant schema) when a file changed, even in a comment.
 *
 * <p>This test recomputes each migration's checksum exactly as Flyway does and compares it with the
 * pinned value, so an accidental edit fails the build instead of a deployment. A NEW migration must
 * be pinned here deliberately once it is final. Change the schema with a new V&lt;n&gt;__ file.
 */
class MigrationChecksumTest {

    /** The db/ folder on the classpath: target/classes under Maven, the application jar in Tomcat's automated_testcase. */
    private static Path migrationsRoot() throws IOException, URISyntaxException {
        URI uri = MigrationChecksumTest.class.getResource("/db/controlplane/V1__control_plane.sql").toURI();
        if ("jar".equals(uri.getScheme())) {
            try {
                FileSystems.newFileSystem(uri, Map.of());
            } catch (FileSystemAlreadyExistsException alreadyOpen) {
                // opened by an earlier run in this JVM
            }
        }
        return Path.of(uri).getParent().getParent();
    }

    /** path relative to db/ -> checksum recorded by Flyway (flyway_schema_history.checksum). */
    private static final Map<String, Integer> PINNED = Map.of(
            "controlplane/V1__control_plane.sql", 60306767,
            "tenant/V1__company_schema.sql", -429146959);

    @Test
    void appliedMigrationsAreUnchangedAndNewOnesArePinned() throws IOException, URISyntaxException {
        Path root = migrationsRoot();
        Map<String, Integer> actual = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : files.filter(p -> p.getFileName().toString().matches("V\\d+__.*\\.sql")).toList()) {
                actual.put(root.relativize(f).toString().replace('\\', '/'), flywayChecksum(f));
            }
        }
        for (Map.Entry<String, Integer> e : actual.entrySet()) {
            assertTrue(PINNED.containsKey(e.getKey()),
                    "New migration " + e.getKey() + " is not pinned. When it is final, add: \""
                            + e.getKey() + "\", " + e.getValue());
            assertEquals(PINNED.get(e.getKey()), e.getValue(),
                    e.getKey() + " was modified after being applied. Revert it and add a new migration instead.");
        }
        assertEquals(PINNED.keySet(), actual.keySet(), "A pinned migration file was deleted or renamed");
    }

    /** Same algorithm as Flyway's ChecksumCalculator: CRC32 over each line without line breaks, BOM removed. */
    static int flywayChecksum(Path file) throws IOException {
        CRC32 crc32 = new CRC32();
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line = reader.readLine();
            if (line != null && !line.isEmpty() && line.charAt(0) == '﻿') {
                line = line.substring(1);
            }
            while (line != null) {
                crc32.update(line.getBytes(StandardCharsets.UTF_8));
                line = reader.readLine();
            }
        }
        return (int) crc32.getValue();
    }
}
