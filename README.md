# Local-file attachment storage for Gerrit

`AttachmentStorage` plugin for [Gerrit change attachments](https://issues.gerritcodereview.com/issues/590940687). Gerrit checks change visibility and validates uploads; this plugin stores bytes in a configured private directory under `<directory>/<project>/<change-number>/<git-blob-sha1>`. The backend accepts non-image files as well. Gerrit accepts only images by default, but sites can allow additional types with `attachments.allowedType`; non-images are downloaded as attachments from Gerrit. Writes use a temporary file followed by an atomic rename, so readers do not see partial files.

Gerrit enforces the 20-attachment-per-change quota in a shared Git ref and deletes unreferenced uploads after 30 days. Use a Gerrit WAR containing the [`AttachmentStorage` API in CL 660383 PS8](https://gerrit-review.googlesource.com/c/gerrit/+/660383/8).

## Build and install

Requires Java 21+, Maven, and a built Gerrit checkout at CL 660383 PS8 or newer. The build script extracts the Gerrit API JARs from that checkout's WAR into ignored `.build-libs/`.

```sh
./build.sh /path/to/gerrit-checkout
cp target/attachment-local-file-0.1.0-SNAPSHOT.jar /path/to/site/plugins/attachment-local-file.jar
```

Create a directory owned by Gerrit's service account, outside the site's Git repositories and any web-served directory. For example, on a server with a `gerrit` user and group:

```sh
sudo install -d -o gerrit -g gerrit -m 0700 /var/lib/gerrit/attachments
```

Set `etc/gerrit.config` and restart Gerrit:

```ini
[attachments]
  enabled = true
[plugin "attachment-local-file"]
  directory = /var/lib/gerrit/attachments
```

The directory must exist and be writable at startup. Back it up alongside the Gerrit Git repositories: neither the attachment bytes nor the plugin directory are part of Git. For multiple writable Gerrit nodes, mount the **same directory** on every node at the configured path, on a filesystem that supports atomic rename; the quota also requires shared atomic Git ref updates. Separate local disks will not work, because an attachment uploaded on one node would be missing on the others.

Enable only one `AttachmentStorage` plugin at a time. If the site already has images in Git or another backend, migrate their bytes before switching or existing image URLs will break. Keep the directory private: Gerrit, not a file server, controls download access.

Apache-2.0 licensed. No release binaries are published.
