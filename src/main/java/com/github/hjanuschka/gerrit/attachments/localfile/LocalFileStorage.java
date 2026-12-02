// Copyright (C) 2026 Helmut Januschka
// SPDX-License-Identifier: Apache-2.0

package com.github.hjanuschka.gerrit.attachments.localfile;

import com.google.gerrit.entities.Change;
import com.google.gerrit.entities.Project;
import com.google.gerrit.extensions.restapi.ResourceNotFoundException;
import com.google.gerrit.server.change.AttachmentStorage;
import com.google.gerrit.server.config.PluginConfigFactory;
import com.google.inject.Inject;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

public class LocalFileStorage implements AttachmentStorage {
  private final Path directory;

  @Inject
  public LocalFileStorage(PluginConfigFactory configFactory) throws IOException {
    this(configuredDirectory(configFactory));
  }

  LocalFileStorage(Path directory) throws IOException {
    if (!directory.isAbsolute()) {
      throw new IllegalArgumentException("plugin.attachment-local-file.directory must be absolute");
    }
    this.directory = directory.toRealPath();
    if (!Files.isDirectory(this.directory) || !Files.isWritable(this.directory)) {
      throw new IOException("Attachment directory is not writable: " + directory);
    }
  }

  private static Path configuredDirectory(PluginConfigFactory configFactory) {
    String value =
        configFactory.getFromGerritConfig("attachment-local-file").getString("directory");
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("plugin.attachment-local-file.directory is required");
    }
    return Path.of(value);
  }

  private Path file(Project.NameKey project, Change.Id changeId, String id) throws IOException {
    if (!id.matches("[0-9a-f]{40}")) {
      throw new IOException("Invalid attachment ID");
    }
    Path result =
        directory
            .resolve(project.get())
            .resolve(Integer.toString(changeId.get()))
            .resolve(id)
            .normalize();
    if (!result.startsWith(directory)) {
      throw new IOException("Invalid project path");
    }
    return result;
  }

  private void checkDirectories(Path parent) throws IOException {
    Path current = directory;
    for (Path component : directory.relativize(parent)) {
      current = current.resolve(component);
      if (Files.isSymbolicLink(current)) {
        throw new IOException("Attachment directory contains a symbolic link");
      }
    }
  }

  @Override
  public void write(
      Project.NameKey project, Change.Id changeId, String id, byte[] bytes, String contentType)
      throws IOException {
    Path target = file(project, changeId, id);
    checkDirectories(target.getParent());
    Files.createDirectories(target.getParent());
    checkDirectories(target.getParent());
    Path temporary = Files.createTempFile(target.getParent(), "." + id + "-", ".tmp");
    try {
      Files.write(temporary, bytes);
      Files.move(
          temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  @Override
  public byte[] read(Project.NameKey project, Change.Id changeId, String id, int maxSize)
      throws IOException, ResourceNotFoundException {
    Path target = file(project, changeId, id);
    checkDirectories(target.getParent());
    try (var input =
        Files.newInputStream(target, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
      byte[] bytes = input.readNBytes(maxSize + 1);
      if (bytes.length > maxSize) {
        throw new ResourceNotFoundException("Attachment not found");
      }
      return bytes;
    } catch (NoSuchFileException e) {
      throw new ResourceNotFoundException("Attachment not found");
    }
  }

  @Override
  public void delete(Project.NameKey project, Change.Id changeId, String id) throws IOException {
    Path target = file(project, changeId, id);
    Path parent = target.getParent();
    checkDirectories(parent);
    Files.deleteIfExists(target);
    if (Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
      try (DirectoryStream<Path> temporaryFiles =
          Files.newDirectoryStream(parent, "." + id + "-*.tmp")) {
        for (Path temporary : temporaryFiles) {
          Files.deleteIfExists(temporary);
        }
      }
    }
  }
}
