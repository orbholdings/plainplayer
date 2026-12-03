# Publishing checklist

- PlainPlayer source is distributed under GPLv3. Include the corresponding source for distributed builds.
- Keep a new repository's first commit free of private source archives, signing keys, device backups, and local Gradle settings. Git history must not contain those files either.
- Keep signing credentials outside Git, use your own local debug key for development, and use a privately managed release key for public APKs. Past previews use a development certificate. Android only accepts an in-place upgrade if both packages have the same signer (or an applicable signing lineage).
- Retain TubeHaus upstream attribution and component notices. Provide matching source with any binary release. Before replacing 3.4.3, verify an in-place Android upgrade (without uninstalling), retained settings and playlists, picture-in-picture, screen-off audio, and navigation with an Android TV remote.
