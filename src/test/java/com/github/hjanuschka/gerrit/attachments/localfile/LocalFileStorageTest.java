// Copyright (C) 2026 Helmut Januschka
// SPDX-License-Identifier: Apache-2.0

package com.github.hjanuschka.gerrit.attachments.localfile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gerrit.entities.Change;
import com.google.gerrit.entities.Project;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LocalFileStorageTest {
  @Rule public TemporaryFolder temporaryFolder = new TemporaryFolder();

  @Test
  public void writeReadAndDelete() throws Exception {
    Path directory = temporaryFolder.newFolder("attachments").toPath();
    var storage = new LocalFileStorage(directory);
    var project = Project.nameKey("team/reviews");
    var change = Change.id(123);
    String id = "a".repeat(40);
    byte[] data = "%PDF-1.7\n".getBytes(UTF_8);

    storage.write(project, change, id, data, "application/pdf");
    storage.write(project, change, id, data, "application/pdf");
    assertArrayEquals(data, storage.read(project, change, id, data.length));
    assertThrows(
        ResourceNotFoundException.class, () -> storage.read(project, change, id, data.length - 1));
    assertTrue(Files.exists(directory.resolve("team/reviews/123/" + id)));

    storage.delete(project, change, id);
    storage.delete(project, change, id);
    assertThrows(ResourceNotFoundException.class, () -> storage.read(project, change, id, 3));
  }

  @Test
  public void isolatesProjectsAndRemovesInterruptedWrites() throws Exception {
    Path directory = temporaryFolder.newFolder("attachments").toPath();
    var storage = new LocalFileStorage(directory);
    String id = "b".repeat(40);
    var change = Change.id(123);
    var project = Project.nameKey("team/reviews");
    storage.write(project, change, id, new byte[] {1}, "image/png");
    assertThrows(
        ResourceNotFoundException.class,
        () -> storage.read(Project.nameKey("another-project"), change, id, 3));
    assertThrows(
        ResourceNotFoundException.class, () -> storage.read(project, Change.id(124), id, 3));

    Path unfinished =
        Files.createTempFile(directory.resolve("team/reviews/123"), "." + id + "-", ".tmp");
    storage.delete(project, change, id);
    assertFalse(Files.exists(unfinished));
  }

  @Test
  public void rejectsPathsOutsideDirectoryAndSymlinks() throws Exception {
    Path directory = temporaryFolder.newFolder("attachments").toPath();
    var storage = new LocalFileStorage(directory);
    var change = Change.id(123);
    String id = "c".repeat(40);
    assertThrows(IllegalArgumentException.class, () -> new LocalFileStorage(Path.of("relative")));
    assertThrows(
        IOException.class,
        () ->
            storage.write(Project.nameKey("../outside"), change, id, new byte[] {1}, "image/png"));
    assertThrows(
        IOException.class,
        () ->
            storage.write(
                Project.nameKey("team"), change, "../escape", new byte[] {1}, "image/png"));

    Path folder = directory.resolve("team/123");
    Files.createDirectories(folder);
    Files.createSymbolicLink(folder.resolve(id), temporaryFolder.newFile("outside").toPath());
    assertThrows(IOException.class, () -> storage.read(Project.nameKey("team"), change, id, 3));
    storage.delete(Project.nameKey("team"), change, id);
    assertFalse(Files.exists(folder.resolve(id)));

    Path outside = temporaryFolder.newFolder("elsewhere").toPath();
    Files.createSymbolicLink(directory.resolve("linked-project"), outside);
    assertThrows(
        IOException.class,
        () ->
            storage.write(
                Project.nameKey("linked-project"), change, id, new byte[] {1}, "image/png"));
    assertThrows(
        IOException.class, () -> storage.read(Project.nameKey("linked-project"), change, id, 3));
    assertThrows(
        IOException.class, () -> storage.delete(Project.nameKey("linked-project"), change, id));
    assertFalse(Files.exists(outside.resolve("123")));
  }
}
